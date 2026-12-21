# Flujo completo: una persona inicia sesión con Google

Este documento recorre **en el código** todo lo que pasa desde que alguien toca "Continuar con Google"
hasta que ve su panel de donante. No explica qué cambió en una entrega: explica el flujo entero.

> Rutas: los archivos del front están en el repo `dds_grupo_1_frontend` (se indican como `front/...`);
> los del back, en este repo (`DonaTrack/...`).

---

## 1. La idea en una frase

DonaTrack **no habla con Google**. Habla con **Keycloak**, y Keycloak habla con Google.
El front (Node/Express) es un cliente OpenID Connect de Keycloak; los microservicios Java solo validan
el token JWT que emite Keycloak.

```
Navegador ──► Front (Express, :3000) ──► Keycloak (:8084) ──► Google
                    │                         ▲
                    │  access token (JWT)     │ valida firma con las claves públicas (JWKS)
                    ▼                         │
           Servicio de Donaciones (Spring, :8080)
```

## 2. Los actores

| Actor | Qué hace en este flujo | Dónde está |
|---|---|---|
| **Navegador** | Solo sigue redirecciones y envía la cookie `donatrack.sid`. **Nunca ve los tokens.** | — |
| **Front (Express)** | Cliente OIDC. Arma la URL de login, recibe el `code`, lo canjea por tokens, los guarda en la sesión del servidor y llama a las APIs con `Authorization: Bearer`. | `front/routes/auth.js`, `front/src/services/auth-service.js` |
| **Keycloak** | Proveedor de identidad (IdP) de DonaTrack. Hace de *broker* hacia Google, crea el usuario la primera vez, le asigna el rol `DONANTE` y firma los tokens. | `servicio-autenticacion/keycloak/donatrack-realm.json` |
| **Google** | Autentica a la persona (usuario + contraseña de Google) y le devuelve a Keycloak su identidad y email. | externo |
| **Servicio de Donaciones** | *Resource server*: valida el JWT, mira el rol y el `sub`, y devuelve/crea el **Donante** de dominio asociado a esa cuenta. | `servicio-donaciones/.../config/SecurityConfig.java`, `controller/DonantesController.java`, `service/DonantesService.java` |

Dos conceptos que conviene separar en la defensa:

- **Cuenta** (identidad): vive en Keycloak. Se identifica por el `sub` (un UUID).
- **Donante** (dominio): vive en la base de Donaciones. Tiene un campo `keycloakUserId` que apunta al `sub`.

El login con Google crea/usa la **cuenta**. Que exista el **donante** es otro paso.

---

## 3. Diagrama de secuencia

```mermaid
sequenceDiagram
    autonumber
    actor U as Navegador
    participant F as Front (Express)
    participant K as Keycloak
    participant G as Google
    participant D as Donaciones (Spring)

    U->>F: GET /login
    F-->>U: login.hbs con botón "Continuar con Google"
    U->>F: GET /auth/start?provider=google
    F->>F: genera PKCE verifier/challenge, state, nonce<br/>y los guarda en req.session.oidcLogin
    F-->>U: 302 a Keycloak /auth?...&kc_idp_hint=google
    U->>K: GET /realms/donatrack/protocol/openid-connect/auth
    K-->>U: 302 a Google (por kc_idp_hint, salta el form de Keycloak)
    U->>G: login con cuenta de Google + consentimiento
    G-->>U: 302 a Keycloak /broker/google/endpoint?code=...
    U->>K: GET /broker/google/endpoint
    K->>G: canjea el code de Google por tokens de Google
    Note over K: 1er ingreso: "first broker login"<br/>crea el usuario, mapper le da rol DONANTE,<br/>trustEmail → email_verified = true
    K-->>U: 302 a http://localhost:3000/auth/callback?code=...&state=...
    U->>F: GET /auth/callback?code&state
    F->>K: POST /token (code + code_verifier)
    K-->>F: access_token, id_token, refresh_token
    F->>F: valida state/nonce, lee claims → user {id: sub, email, nombre, role}<br/>regenera la sesión y guarda tokens
    F->>D: GET /api/donantes/por-identidad/{sub}<br/>Authorization: Bearer access_token
    D->>D: valida JWT (firma, issuer, exp), rol DONANTE, sub == {sub}
    alt ya es donante (o se vincula por email)
        D-->>F: 200 DonanteDTO
        F->>F: session.user.donanteId = id
        F-->>U: 302 /donante
    else no existe donante
        D-->>F: 404
        F->>F: session.user.perfilPendiente = true
        F-->>U: 302 /completar-perfil
        U->>F: POST /completar-perfil (datos del donante)
        F->>D: POST /api/donantes/por-identidad (Bearer)
        D->>D: crea Donante con keycloakUserId = sub y email del token
        D-->>F: 201 DonanteDTO
        F-->>U: 302 /donante
    end
```

---

## 4. Paso a paso en el código

### Paso 0 — Configuración (qué tiene que estar prendido)

**Keycloak** (`servicio-autenticacion/keycloak/donatrack-realm.json`), que se importa al levantar el
contenedor (`start-dev --import-realm`):

- `identityProviders` → un IdP con `alias: "google"`, `providerId: "google"`, `clientId`/`clientSecret`
  tomados de las variables `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET`, y `enabled: ${GOOGLE_LOGIN_ENABLED}`.
  - `trustEmail: true` → Keycloak confía en el email que informa Google y lo marca **verificado**
    (claim `email_verified = true`). Importante para el paso 6.
  - `firstBrokerLoginFlowAlias: "first broker login"` → el flujo que corre Keycloak la primera vez que
    alguien entra por Google (crea el usuario local).
- `identityProviderMappers` → `rol-donante`, tipo `oidc-hardcoded-role-idp-mapper`, `role: DONANTE`:
  **todo el que entra por Google recibe el rol de realm `DONANTE`**.
- Cliente `donatrack-frontend`: `publicClient: true` (no tiene secreto), PKCE `S256` obligatorio,
  `redirectUris = ${FRONTEND_URL}/auth/callback`, y un *protocol mapper* que pone los roles de realm en
  un claim plano **`roles`** del access token y del id token.

En Google Cloud Console la URL de redirección autorizada es la de Keycloak, no la del front:
`http://localhost:8084/realms/donatrack/broker/google/endpoint`.

**Front** (`front/src/config.js`):

```js
export const KEYCLOAK_ISSUER = env.KEYCLOAK_ISSUER || "http://localhost:8084/realms/donatrack";
export const KEYCLOAK_CLIENT_ID = env.KEYCLOAK_CLIENT_ID || "donatrack-frontend";
export const KEYCLOAK_REDIRECT_URI = env.KEYCLOAK_REDIRECT_URI || "http://localhost:3000/auth/callback";
export const SOCIAL_LOGIN_PROVIDERS = Object.freeze(leerProveedoresSociales(env.SOCIAL_LOGIN_PROVIDERS));
```

Con `SOCIAL_LOGIN_PROVIDERS=google` en el `.env` del front aparece el botón.

**Donaciones** (`application.properties` + `docker-compose.yml`):

```
spring.security.oauth2.resourceserver.jwt.issuer-uri = http://localhost:8084/realms/donatrack
spring.security.oauth2.resourceserver.jwt.jwk-set-uri = http://keycloak:8080/realms/donatrack/protocol/openid-connect/certs
```

Con eso Spring sabe de quién aceptar tokens (`iss`) y de dónde bajar las claves públicas para verificar la firma.

---

### Paso 1 — La pantalla de login

`front/routes/auth.js`

```js
const SOCIAL_PROVIDERS = SOCIAL_LOGIN_PROVIDERS.map((alias) => ({ alias, name: SOCIAL_PROVIDER_NAMES[alias] }));
router.get("/login", (req, res) => renderLogin(req, res));   // renderLogin pasa socialProviders a la vista
```

`front/views/login.hbs`

```hbs
{{#each socialProviders}}
  <a class="button button-outline" href="/auth/start?provider={{alias}}">Continuar con {{name}}</a>
{{/each}}
```

Es un **link común**: el navegador hace `GET /auth/start?provider=google`. No hay JavaScript ni SDK de Google en el front.

---

### Paso 2 — El front arma la URL de autorización (Authorization Code + PKCE)

`front/routes/auth.js`

```js
router.get("/auth/start", async (req, res) => {
  return res.redirect(await authService.startLogin(req, { provider: req.query.provider }));
});
```

`front/src/services/auth-service.js` → `startLogin`

```js
const config = await oidcConfiguration();                 // discovery: lee /.well-known/openid-configuration
const codeVerifier = oidc.randomPKCECodeVerifier();       // secreto aleatorio, queda en el servidor
const codeChallenge = await oidc.calculatePKCECodeChallenge(codeVerifier); // SHA-256 del verifier
const state = oidc.randomState();                         // anti-CSRF del callback
const nonce = oidc.randomNonce();                         // anti-replay del id_token
req.session.oidcLogin = { codeVerifier, state, nonce };

const idpHint = socialProviderHint(provider);             // "google" solo si está en SOCIAL_LOGIN_PROVIDERS
return oidc.buildAuthorizationUrl(config, {
  redirect_uri: KEYCLOAK_REDIRECT_URI,
  scope: "openid profile email",
  code_challenge: codeChallenge,
  code_challenge_method: "S256",
  state, nonce,
  ...(idpHint ? { kc_idp_hint: idpHint } : {}),
}).href;
```

Qué hay que saber explicar:

- **`oidcConfiguration()`** usa la librería `openid-client` y hace *discovery*: le pide a Keycloak sus
  endpoints (authorize, token, logout, jwks). Se cachea en una promesa; si Keycloak está caído no se cachea el error.
- **PKCE**: el front manda a Keycloak solo el *challenge* (hash). Al canjear el code manda el *verifier*.
  Si alguien roba el `code` en la redirección no le sirve, porque no tiene el verifier (que está en la sesión del servidor).
- **`state`** se compara al volver: si no coincide, el callback no lo inició este navegador.
- **`nonce`** viaja dentro del `id_token` y se compara: evita reutilizar un id_token viejo.
- **`kc_idp_hint=google`** es un parámetro de Keycloak que dice "no muestres tu formulario, mandalo directo a Google".
  Sin ese parámetro (`/auth/start` a secas) se ve el formulario de Keycloak (usuario/contraseña local).

La respuesta es un **302** a `http://localhost:8084/realms/donatrack/protocol/openid-connect/auth?...`.

---

### Paso 3 — Keycloak ↔ Google (esto no es código nuestro, es configuración)

1. Keycloak recibe el pedido, ve `kc_idp_hint=google` y redirige a Google (`accounts.google.com`) con **su propio**
   `client_id` de Google.
2. La persona se loguea en Google y acepta compartir perfil y email.
3. Google redirige a `http://localhost:8084/realms/donatrack/broker/google/endpoint?code=...`.
4. Keycloak canjea ese code con Google (usando `GOOGLE_CLIENT_SECRET`) y obtiene la identidad de Google.
5. **Primera vez** que esa cuenta de Google entra → flujo *first broker login*:
   - crea un **usuario en el realm `donatrack`** (con un `sub` nuevo, un UUID de Keycloak, distinto del id de Google),
     con email, nombre y apellido que vinieron de Google;
   - el mapper `rol-donante` le asigna el rol **`DONANTE`**;
   - como `trustEmail: true`, el email queda verificado.
   Las veces siguientes, Keycloak encuentra el vínculo Google ↔ usuario y lo reutiliza.
6. Keycloak abre su propia sesión SSO (cookie en `localhost:8084`) y redirige al front:
   `http://localhost:3000/auth/callback?code=<code de Keycloak>&state=<el mismo state>`.

> Clave para la defensa: hay **dos** `code` distintos. Uno de Google para Keycloak, y otro de Keycloak para
> el front. El front nunca ve nada de Google; para el front, un usuario de Google es un usuario de Keycloak más.

---

### Paso 4 — El callback: canje del code por tokens y armado de la sesión

`front/routes/auth.js`

```js
router.get("/auth/callback", async (req, res) => {
  let user;
  try {
    user = await authService.completeLogin(req, new URL(req.originalUrl, new URL(KEYCLOAK_REDIRECT_URI).origin));
  } catch (error) { /* limpia sesión y muestra login con 401 */ }

  try {
    await linkDomainAccount(req, user);            // paso 5
    return res.redirect(destinoTrasLogin(req.session.user));
  } catch (error) { /* logout + mensaje de error */ }
});
```

`front/src/services/auth-service.js` → `completeLogin`

```js
const pending = req.session?.oidcLogin;                       // lo que guardamos en el paso 2
const tokens = await oidc.authorizationCodeGrant(config, callbackUrl, {
  pkceCodeVerifier: pending.codeVerifier,
  expectedState: pending.state,
  expectedNonce: pending.nonce,
});
const user = userFromClaims(tokens.claims());                 // claims del id_token
await regenerateSession(req);                                 // id de sesión nuevo (anti session fixation)
storeTokens(req.session, tokens);                             // accessToken, refreshToken, idToken, vencimiento
req.session.user = user;
```

`authorizationCodeGrant` hace, servidor a servidor, `POST /protocol/openid-connect/token` con
`grant_type=authorization_code`, el `code` y el `code_verifier`. La librería además valida:
el `state`, la firma del `id_token`, `iss`, `aud`, `exp` y el `nonce`.

`userFromClaims` transforma los claims en el usuario de sesión:

```js
const ALLOWED_ROLES = ["ADMIN", "ENTIDAD", "DONANTE"];
const role = ALLOWED_ROLES.find((candidate) => roles.includes(candidate)); // claim "roles" del mapper
if (!role) throw new Error("La cuenta no tiene un rol habilitado en DonaTrack.");
return { id: claims.sub, username: claims.preferred_username, email: claims.email, nombre: claims.name, role };
```

Para alguien que entró con Google: `role = "DONANTE"` (por el mapper del paso 3) e `id = sub` de Keycloak.

**Dónde quedan los tokens**: en `req.session`, que está **en el servidor** (express-session, `front/server.js`).
El navegador solo tiene la cookie `donatrack.sid` (`httpOnly`, `sameSite: "lax"`). Es el patrón
*Backend for Frontend*: el JWT nunca llega a JavaScript del navegador, así que un XSS no lo puede robar.

---

### Paso 5 — Vincular la cuenta con el Donante (front → Donaciones)

`front/routes/auth.js` → `linkDomainAccount`

```js
} else if (user.role === "DONANTE") {
  try {
    const donor = await donatrackService.getDonorByIdentity(req, user.id);
    guardarDonanteEnSesion(req, donor);            // session.user.donanteId = donor.id
  } catch (error) {
    if (error.status !== 404) throw error;
    req.session.user.perfilPendiente = true;       // no hay donante todavía
  }
}
```

`front/src/services/donatrack-service.js`

```js
getDonorByIdentity: (req, keycloakUserId) =>
  apiRequest(req, "donaciones", `/api/donantes/por-identidad/${encodeURIComponent(keycloakUserId)}`),
```

`front/src/services/api-client.js` → `apiRequest` agrega el token de la sesión:

```js
const token = req?.session?.accessToken;
if (token) requestHeaders.set("Authorization", `Bearer ${token}`);
```

Así sale: `GET http://localhost:8080/api/donantes/por-identidad/{sub}` con `Authorization: Bearer <JWT>`.

---

### Paso 6 — Donaciones valida el token y busca al donante

**6.a Spring Security** (`servicio-donaciones/.../config/SecurityConfig.java`)

```java
.requestMatchers(HttpMethod.GET, "/api/donantes/por-identidad/**").hasAnyRole("DONANTE", "ADMIN")
.requestMatchers(HttpMethod.POST, "/api/donantes/por-identidad").hasRole("DONANTE")
...
.oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));
```

```java
JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
roles.setAuthoritiesClaimName("roles");   // el mismo claim que arma el mapper del cliente en Keycloak
roles.setAuthorityPrefix("ROLE_");        // DONANTE → ROLE_DONANTE, que es lo que mira hasRole("DONANTE")
```

Para cada request, el filtro de resource server:
1. lee el header `Authorization: Bearer ...`;
2. verifica la **firma** con las claves públicas de Keycloak (`jwk-set-uri`), el `iss` y que no esté vencido;
3. convierte el claim `roles` en authorities `ROLE_*`;
4. aplica las reglas de `authorizeHttpRequests`. Sin token → 401; con token pero sin rol → 403.

Es **stateless**: Donaciones no guarda sesión ni le pregunta nada a Keycloak por request (solo baja las claves y las cachea).

**6.b Controller** (`controller/DonantesController.java`)

```java
@GetMapping("/por-identidad/{keycloakUserId}")
public ResponseEntity<DonanteDTO> obtenerPorIdentidad(@PathVariable String keycloakUserId,
                                                      JwtAuthenticationToken autenticacion) {
    if (!IdentidadAutenticada.puedeConsultar(autenticacion, keycloakUserId)) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
    }
    String email = IdentidadAutenticada.esPropia(autenticacion, keycloakUserId)
            ? IdentidadAutenticada.emailVerificado(autenticacion)
            : null;
    return donantesService.obtenerPorIdentidad(keycloakUserId, email)
            .map(donante -> ResponseEntity.ok(new DonanteDTO(donante)))
            .orElseGet(() -> ResponseEntity.notFound().build());
}
```

`config/IdentidadAutenticada.java`:
- `puedeConsultar` → el `{keycloakUserId}` de la URL tiene que ser **igual al `sub` del token** (o ser ADMIN).
  Así un donante no puede pedir los datos de otro cambiando la URL.
- `emailVerificado` → devuelve el claim `email` **solo si** `email_verified == true`.

**6.c Service** (`service/DonantesService.java`)

```java
public Optional<Donante> obtenerPorIdentidad(String keycloakUserId, String emailVerificado) {
    Optional<Donante> vinculado = donantesRepository.findByKeycloakUserId(keycloakUserId);
    if (vinculado.isPresent() || emailVerificado == null) return vinculado;
    return buscarPorEmail(emailVerificado)
            .filter(donante -> donante.getKeycloakUserId() == null)
            .map(donante -> { donante.setKeycloakUserId(keycloakUserId); return donantesRepository.save(donante); });
}
```

Tres resultados posibles:

| Caso | Qué pasa | Respuesta |
|---|---|---|
| Ya había un donante con ese `keycloakUserId` | Lo devuelve. | **200** |
| No, pero hay un donante **sin cuenta** con ese mismo email (ej. importado por CSV) | Lo **vincula** (guarda el `sub`) y lo devuelve. Solo con email verificado. | **200** |
| No hay nada | — | **404** |

---

### Paso 7 — Redirección según el resultado

`front/src/lib/perfil-donante.js`

```js
export function necesitaCompletarPerfil(user) {
  return Boolean(user?.perfilPendiente) && user?.role === "DONANTE" && !user?.donanteId;
}
export function destinoTrasLogin(user) {
  return necesitaCompletarPerfil(user) ? URL_COMPLETAR_PERFIL : getRoleRoute(user?.role);
}
```

- **200** → `session.user.donanteId` cargado → `302 /donante` (panel del donante). **Fin del flujo.**
- **404** → `perfilPendiente = true` → `302 /completar-perfil` (paso 8).

Además, en `front/server.js` toda ruta de donante pasa por:

```js
app.use("/donante", requireRole("DONANTE"), requirePerfilCompleto);
```

`requireRole` (en `front/middleware/auth.js`) exige sesión con token y rol; `requirePerfilCompleto` redirige a
`/completar-perfil` mientras falte el donante. Así no se puede "saltear" el formulario escribiendo la URL.

---

### Paso 8 — Primer ingreso: completar el perfil

**GET** `/completar-perfil` (`front/routes/auth.js`): protegido por `soloPerfilPendiente`. Renderiza
`front/views/completar-perfil.hbs`, que permite elegir persona humana o jurídica, y precarga nombre y apellido
partiendo el `name` que vino de Google ("Ana Pérez" → "Ana" / "Pérez"). El email se muestra pero no es editable.

**POST** `/completar-perfil`:

```js
if (!hasValidFormToken(req, "perfil")) { /* 403: token CSRF del formulario inválido */ }
const { donante, errores, valores } = construirDonante(datosDelFormulario(req.body, req.session.user));
if (!donante) return renderCompletarPerfil(req, res, { tipo: valores.tipo, valores, errores }, 422);
const creado = await donatrackService.registerOwnDonor(req, donante);   // POST /api/donantes/por-identidad
guardarDonanteEnSesion(req, creado);                                    // donanteId, borra perfilPendiente
res.redirect(getRoleRoute("DONANTE"));                                  // /donante
```

- `datosDelFormulario` pisa el email con el de la sesión (el del token), nunca el que mande el navegador.
- `construirDonante` (`front/src/lib/ingreso-validacion.js`) valida y arma el mismo body que el alta de donante.
- Si Donaciones responde **409** (por ejemplo otra pestaña ya lo creó), se vuelve a hacer el GET por identidad
  y se vincula en lugar de fallar.

**Back**: `POST /api/donantes/por-identidad` → `DonantesController.registrarPorIdentidad`

```java
Donante donante = donantesService.registrarDonanteConIdentidad(datos,
        autenticacion.getToken().getSubject(),                 // sub del token, no de la URL ni del body
        IdentidadAutenticada.emailVerificado(autenticacion));  // email del token
```

`DonantesService.registrarDonanteConIdentidad`:

1. Sin email verificado → `IllegalArgumentException` → **400**.
2. Si ya existe (por `sub` o vinculable por email) → `DonanteYaRegistradoException` → **409**
   (lo mapea `ManejadorGlobalDeErrores`).
3. Si el email ya lo tiene un donante vinculado a **otra** cuenta → **409**.
4. Fuerza el contacto predeterminado = email del token, `usuarioId = null`, sin contraseña temporal.
5. `crearYGuardar` crea `DonantePersona` o `DonanteJuridico`, setea **`keycloakUserId = sub`** y guarda.
6. Envía una notificación de bienvenida por el Servicio de Notificaciones.
7. Devuelve **201** con el `DonanteDTO`.

A diferencia del alta que hace un administrador (`POST /api/donantes` → `registrarDonante`), acá **no se crea
otra cuenta en Keycloak**: la cuenta ya existe (la creó el broker de Google en el paso 3).

---

### Paso 9 — Después del login: cada request

- El navegador manda la cookie `donatrack.sid`; Express recupera la sesión con `user` y `accessToken`.
- `refreshSession` (`front/middleware/auth.js`, registrado en `server.js` antes de las rutas) llama a
  `authService.refreshIfNeeded`: si al access token le quedan menos de 30 s, usa el `refresh_token`
  (`oidc.refreshTokenGrant`) para pedir uno nuevo. Si Keycloak lo rechaza, borra la autenticación y la próxima
  ruta protegida manda a `/login`.
- Cada llamada a una API pasa por `apiRequest`, que agrega el `Bearer`. Cada microservicio vuelve a validar
  el JWT por su cuenta.

### Paso 10 — Logout

`POST /logout` → `authService.logout`: destruye la sesión de Express y arma la URL de
*RP-initiated logout* de Keycloak (`end_session_endpoint` con `id_token_hint`). Así se cierra también la
sesión SSO de Keycloak; si no, "Ingresar" volvería a entrar sin pedir nada. **No** se cierra la sesión de
Google de la persona (eso es de Google).

---

## 5. Resumen en una tabla

| # | Quién | Endpoint / función | Qué produce |
|---|---|---|---|
| 1 | Navegador → Front | `GET /auth/start?provider=google` | — |
| 2 | Front | `authService.startLogin` | PKCE + state + nonce en sesión; 302 a Keycloak con `kc_idp_hint=google` |
| 3 | Keycloak ↔ Google | broker `google` | usuario en Keycloak con rol `DONANTE` y email verificado; 302 al front con `code` |
| 4 | Front → Keycloak | `authService.completeLogin` → `/token` | access/id/refresh token en la sesión del servidor; `session.user = {id: sub, role: DONANTE, ...}` |
| 5 | Front → Donaciones | `GET /api/donantes/por-identidad/{sub}` | 200 (donante) o 404 |
| 6 | Donaciones | `SecurityConfig` + `IdentidadAutenticada` + `obtenerPorIdentidad` | valida JWT, rol y `sub`; busca o vincula por email |
| 7 | Front | `destinoTrasLogin` | `/donante` o `/completar-perfil` |
| 8 | Front → Donaciones | `POST /api/donantes/por-identidad` | Donante nuevo con `keycloakUserId = sub` |

---

## 6. Preguntas probables en la defensa

**¿Dónde se valida la contraseña de Google?**
En Google. Ni el front ni Keycloak la ven.

**¿Qué protocolo usan?**
OpenID Connect (capa de identidad sobre OAuth 2.0), flujo *Authorization Code* con *PKCE*.
Entre Keycloak y Google también es OIDC (Keycloak actúa como *identity broker*).

**¿Por qué Keycloak en el medio y no Google directo?**
Porque así los microservicios confían en **un solo emisor** de tokens con **nuestros roles** (`DONANTE`,
`ENTIDAD`, `ADMIN`). Agregar GitHub fue solo configuración en Keycloak; el código del back no cambió.

**¿Cómo sabe el back que es un donante?**
Por el claim `roles` del JWT, que Spring convierte en `ROLE_DONANTE`. El rol lo asignó el mapper
`oidc-hardcoded-role-idp-mapper` del IdP `google` en el realm.

**¿Cómo se relaciona la cuenta con el donante?**
Por `Donante.keycloakUserId = sub` del token. Se busca con `findByKeycloakUserId`.

**¿Qué impide que un donante vea los datos de otro?**
`IdentidadAutenticada.puedeConsultar`: el id de la URL tiene que coincidir con el `sub` del token firmado.
En el alta (`POST`) ni siquiera se lee de la URL: se usa directamente el `sub` del token.

**¿Por qué el email se toma del token y no del formulario?**
Porque el formulario lo controla el usuario y el token está firmado por Keycloak. Además se exige
`email_verified`; por eso la vinculación por email es segura con Google (`trustEmail: true`) y no se hace con
GitHub (`trustEmail: false`).

**¿Dónde están los tokens? ¿Los ve el navegador?**
No. Están en la sesión del servidor Express. El navegador solo tiene una cookie de sesión `httpOnly`.

**¿Qué protege PKCE, `state` y `nonce`?**
PKCE: que un `code` interceptado no se pueda canjear. `state`: CSRF en el callback. `nonce`: reutilización de un `id_token`.
Además, `regenerateSession` tras el login evita *session fixation*.

**¿Qué pasa si vence el token?**
El access token dura poco (5 min en Keycloak). `refreshSession` lo renueva con el refresh token antes de que
venza; si no se puede, se pide login de nuevo.

**¿Qué pasa si un donante cargado por CSV entra con Google?**
No tiene `keycloakUserId`. En el primer GET por identidad, `obtenerPorIdentidad` lo encuentra por email
verificado y le guarda el `sub`. Entra directo al panel, sin completar perfil.
