# Ingreso a sesión con SSO (Google)

Documento de estudio para la defensa. Explica cómo funciona el ingreso con Google en DonaTrack, qué parte
ya existía y qué se agregó (backend `servicio-donaciones` y frontend `dds_grupo_1_frontend`), y **por qué**
se hizo cada cosa.

---

## 1. Conceptos que hay que tener claros

| Concepto | Qué es | Dónde aparece en DonaTrack |
|---|---|---|
| **SSO** (Single Sign-On) | Iniciar sesión una vez en un proveedor de identidad y que varias aplicaciones confíen en esa sesión. | Keycloak es el único lugar donde se inicia sesión; todos los microservicios confían en sus tokens. |
| **OpenID Connect (OIDC)** | Protocolo de autenticación montado sobre OAuth 2.0. Agrega el *ID token* y claims estándar (`sub`, `email`, `email_verified`, `name`). | Front ↔ Keycloak. |
| **Identity Provider (IdP)** | Quien dice "esta persona es quien dice ser". | Keycloak es nuestro IdP. Google es un IdP **externo** al que Keycloak delega (*identity brokering*). |
| **Identity brokering** | Keycloak no valida la contraseña: redirige a Google, Google autentica, y Keycloak crea/actualiza su propia cuenta "espejo" del usuario. | `identityProviders` en `servicio-autenticacion/keycloak/donatrack-realm.json`. |
| **Authorization Code + PKCE** | El navegador nunca recibe tokens: recibe un `code` de un solo uso, que el **servidor** del front canjea por tokens. PKCE (`code_verifier`/`code_challenge`) evita que alguien que robe el `code` lo pueda canjear. | `authService.startLogin` / `completeLogin` en el front (`openid-client`). |
| **JWT (access token)** | Token firmado por Keycloak con los claims del usuario. Cualquiera puede leerlo, **nadie puede modificarlo** sin invalidar la firma. | El front lo manda en `Authorization: Bearer ...`; los servicios Spring lo validan contra el JWKS de Keycloak. |
| **`sub`** | Identificador único e inmutable del usuario en Keycloak. | Se guarda en `Donante.keycloakUserId` para vincular cuenta ↔ donante. |
| **`email_verified`** | Claim que indica que el IdP comprobó que el email es de esa persona. | Google tiene `trustEmail: true` en el realm → Keycloak emite `email_verified=true`. |

---

## 2. Flujo completo

```mermaid
sequenceDiagram
    actor U as Usuario
    participant F as Front (Express, servidor)
    participant K as Keycloak
    participant G as Google
    participant D as Servicio Donaciones

    U->>F: Click "Ingresar con Google" (/auth/start?provider=google)
    F->>F: genera state, nonce, code_verifier (PKCE) y los guarda en la sesión
    F-->>U: redirect a Keycloak con kc_idp_hint=google
    U->>K: /auth
    K-->>U: redirect a Google
    U->>G: login con Google
    G-->>K: identidad (email verificado)
    K->>K: crea/actualiza la cuenta y le asigna rol DONANTE (mapper)
    K-->>U: redirect a /auth/callback?code=...
    U->>F: /auth/callback
    F->>K: canjea code + code_verifier por tokens
    K-->>F: access token (JWT) + id token + refresh token
    F->>D: GET /api/donantes/por-identidad/{sub} (Bearer JWT)
    alt ya es donante (o se vincula por email verificado)
        D-->>F: 200 donante
        F-->>U: redirect /donante
    else primer ingreso, no existe
        D-->>F: 404
        F-->>U: redirect /completar-perfil   (NUEVO)
        U->>F: POST /completar-perfil (datos del formulario)
        F->>D: POST /api/donantes/por-identidad (Bearer JWT)   (NUEVO)
        D->>D: crea Donante con keycloakUserId = sub y email del token
        D-->>F: 201 donante
        F-->>U: redirect /donante
    end
```

---

## 3. Qué ya existía (commit `62d613a`, "Autenticacion")

- **Keycloak** (`servicio-autenticacion/keycloak/donatrack-realm.json`):
  - identity provider `google` (se activa con `GOOGLE_LOGIN_ENABLED`, `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` en `DonaTrack/.env`);
  - `trustEmail: true` para Google (para GitHub está en `false`, porque GitHub no garantiza lo mismo);
  - mapper `oidc-hardcoded-role-idp-mapper` → quien entra por Google recibe el rol `DONANTE`.
- **Donaciones**:
  - `SecurityConfig`: es *resource server* OAuth2; valida la firma del JWT y convierte el claim `roles` en `ROLE_*`;
  - `GET /api/donantes/por-identidad/{sub}`: devuelve el donante vinculado, o lo vincula por email verificado
    si había sido importado por CSV (`DonantesService.obtenerPorIdentidad`).
- **Front**: login OIDC con PKCE, botón de Google (`SOCIAL_LOGIN_PROVIDERS=google`), tokens guardados en la
  sesión del servidor (nunca en el navegador), renovación con refresh token y logout de Keycloak.

**El hueco:** si una persona entraba con Google y no estaba cargada como donante, el GET daba 404, el front la
dejaba pasar con un aviso y su panel quedaba vacío, sin ninguna forma de darse de alta. El alta que existía
(`POST /api/donantes`) es solo para ADMIN y además **crea otra cuenta en Keycloak** con contraseña temporal,
lo que no tiene sentido para alguien que ya tiene cuenta (la de Google).

---

## 4. Cambios en el backend (`servicio-donaciones`)

### 4.1 `DonantesService.registrarDonanteConIdentidad(dto, sub, emailVerificado)`
Crea el donante de alguien que **ya tiene cuenta en Keycloak**.

- Valida que haya email verificado y tipo de donante → si no, `IllegalArgumentException` (400).
- Si `obtenerPorIdentidad(sub, email)` ya encuentra uno, o el email ya es de otro donante →
  `DonanteYaRegistradoException` (409). **Por qué:** evita duplicados y que alguien se "adueñe" de un donante ajeno.
- Pisa del DTO lo que no debe venir del cliente:
  - `contactoPredeterminado` = MAIL con el email **del token**;
  - `tipoUsuario` se deduce del `tipo` (HUMANA→PERSONA, JURIDICA→ORGANIZACION), para que nadie mande `ADMINISTRADOR`;
  - `usuarioId` y `contrasenaTemporal` en `null`.
- Guarda el donante con `keycloakUserId = sub` y manda un mail de bienvenida sin contraseña.

**Refactor:** la parte común "armar `DatosUsuario` + `Donante` y guardar" se extrajo de `registrar(...)` a
`crearYGuardar(...)`. El alta de admin sigue igual (crea cuenta en Keycloak + rollback si falla); el alta con
identidad reutiliza `crearYGuardar` **sin** ese paso. Así no se duplica código (principio DRY).

### 4.2 `DonantesController` → `POST /api/donantes/por-identidad`
- Recibe el mismo body que el alta de donante (`CrearDonanteDTO`).
- Toma `sub` de `autenticacion.getToken().getSubject()` y el email de `IdentidadAutenticada.emailVerificado(...)`.
- **Por qué no del body:** el body lo controla el cliente; el JWT está firmado por Keycloak y Spring verificó
  la firma antes de llegar al controller. Si el `sub` viniera del body, cualquiera podría crear un donante
  vinculado a la cuenta de otra persona.
- Responde 201 / 400 / 409.

### 4.3 `SecurityConfig`
```java
.requestMatchers(HttpMethod.POST, "/api/donantes/por-identidad").hasRole("DONANTE")
```
Va **antes** de `.requestMatchers("/api/donantes/**").hasRole("ADMIN")`. **Por qué:** Spring Security
evalúa las reglas en orden y aplica la primera que coincide; si estuviera después, un donante recibiría 403.
Solo `DONANTE` porque es un alta de uno mismo (todo el que entra por Google recibe ese rol).

### 4.4 `DonanteYaRegistradoException` + `ManejadorGlobalDeErrores`
Excepción de dominio que el `@RestControllerAdvice` traduce a **409 CONFLICT** con código
`DONANTE_YA_REGISTRADO`, siguiendo el patrón que ya usaba el servicio.

### 4.5 Tests (`DonantesIdentidadTest`)
- crea y vincula con el `sub`, **sin** llamar a `keycloakUserClient.crearDonante`;
- usa el email del token aunque el body traiga otro, y asigna `ORGANIZACION` para jurídica;
- rechaza si la cuenta ya es donante, si el email es de otra cuenta y si no hay email verificado.

---

## 5. Cambios en el frontend (`dds_grupo_1_frontend`)

### 5.1 `src/lib/perfil-donante.js` (nuevo)
Funciones **puras** (sin Express ni red), como el resto de `src/lib`, para poder testearlas solas:
- `necesitaCompletarPerfil(user)`: rol DONANTE, marca `perfilPendiente` y sin `donanteId`.
- `destinoTrasLogin(user)`: `/completar-perfil` o la ruta del rol.
- `datosDelFormulario(body, user)`: agrega el email **de la sesión** (no el del navegador).

### 5.2 `routes/auth.js`
- En `linkDomainAccount`, el 404 de donante ahora marca `req.session.user.perfilPendiente = true` (antes
  mostraba un toast y lo dejaba entrar con el panel vacío). El callback redirige con `destinoTrasLogin`.
- `GET /completar-perfil`: formulario, prellenado con el nombre que informa Google.
- `POST /completar-perfil`:
  1. verifica el token CSRF del formulario (mismo mecanismo que login y registro de entidad);
  2. valida con `construirDonante` — **la misma función** que usa el alta de donante del admin (reutilización);
  3. llama a `donatrackService.registerOwnDonor` → `POST /api/donantes/por-identidad`;
  4. guarda `donanteId` e `incentivosUsuario` en la sesión y redirige a `/donante`;
  5. si el back responde 409 (por ejemplo, se envió dos veces), intenta vincular con el GET en vez de fallar.
- Guardia `soloPerfilPendiente`: sin sesión → login; con perfil ya completo → su panel.

### 5.3 `middleware/auth.js` + `server.js`
`requirePerfilCompleto` en `/donante`: si el perfil está pendiente redirige a `/completar-perfil`. **Por qué:**
sin `donanteId` todas las pantallas de donante quedarían vacías o con errores.

### 5.4 `views/completar-perfil.hbs` (nuevo)
Reutiliza los partials `ingreso-campo`, `ingreso-select` e `ingreso-errores` del alta de admin, con selector
persona humana / jurídica. El email se muestra **solo lectura** porque viene de Google.

### 5.5 `src/services/donatrack-service.js`
`registerOwnDonor(req, donor)` → `POST /api/donantes/por-identidad`. `apiRequest` agrega solo el
`Authorization: Bearer` con el token de la sesión del servidor.

### 5.6 Tests (`test/perfil-donante.test.js`)
Destino tras el login para cada caso y que el email salga de la sesión.

---

## 5 bis. Panel del donante nuevo (sin donaciones)

**Problema:** después de completar el perfil, el panel `/donante` mostraba errores rojos ("Donante no encontrado:
Facundo…", "No se pudo cargar el historial de aportes", misiones e insignias sin cargar).

**Causa:** el Servicio de Incentivos guarda a un donante recién cuando Donaciones le informa su **primera
donación** (`POST /api/incentivos/donantes/{donanteId}/donaciones`). Antes de eso, perfil, misiones y vitrina
respondían 404 (`DonanteNoEncontradoException`), y el front mostraba cualquier falla como error.

**Idea clave para la defensa:** "donante sin actividad" no es lo mismo que "recurso inexistente". Un donante
nuevo tiene un estado válido: categoría inicial, 0 donaciones, misiones del primer nivel en 0% y sin insignias.

### Backend (`servicio-incentivos`, `AnaliticaService`)
- `donanteOInicial(nombre)`: `findById(...).orElseGet(() -> new DonanteIncentivos(nombre))`. Arma el donante
  inicial **en memoria y no lo guarda** (los métodos son `@Transactional(readOnly = true)`); se persiste recién
  con la primera donación, como antes.
- Lo usan `ObtenerEstadisticasGenerales`, `ObtenerProgresoMisiones` y `ObtenerInsignias`. Se borró
  `DonanteNoEncontradoException`, que quedó sin usos.
- Tests `DonanteSinActividadTest`: perfil en cero, misiones del primer nivel sin progreso, vitrina vacía y que
  no se guarda nada.

### Frontend
- `src/lib/donante-panel.js` (puro, con `test/donante-panel.test.js`):
  - `cargarSeccion`: un **404 = sección vacía**, no error; los avisos rojos quedan para fallas reales (5xx,
    servicio caído). Esto también cubre el ranking del mes no publicado y deja el panel bien aunque el servidor
    todavía tenga el back viejo (defensa en profundidad).
  - `armarPanelDonante`: lo que antes estaba dentro de la ruta, más `sinDonaciones` y `misionesPorEmpezar`.
    Sin donaciones, "Posición" y "Vs. mes anterior" muestran "—" (un 0% o un puesto 0 confunde).
- `routes/donor.js` quedó reducido a pedir las 4 secciones en paralelo (`Promise.all`) y delegar el armado.
- Vistas: tarjeta "Todavía no registraste donaciones" que explica qué hacer (llevar la donación al depósito)
  con links a "Cómo funciona" y a la galería de entregas; textos vacíos que explican en vez de culpar.

---

## 6. Decisiones de seguridad (preguntas probables en la defensa)

- **¿Por qué los tokens no están en el navegador?** El front es SSR: los tokens viven en la sesión del
  servidor Express y el navegador solo tiene la cookie `httpOnly` de sesión. Un XSS no puede leer el token.
- **¿Qué evita que alguien se registre como otra persona?** El `sub` y el email salen del JWT firmado por
  Keycloak, nunca del body. Además el back exige `email_verified`.
- **¿Qué pasa si un donante importado por CSV entra con Google?** No llega al formulario: el GET lo vincula
  por email verificado y entra directo a su panel.
- **¿Y si alguien entra con GitHub con el mismo email?** GitHub tiene `trustEmail: false` → sin email verificado
  no se vincula por email y el alta responde 400.
- **¿Por qué 409 y no 400 cuando ya existe?** 400 es "pedido mal formado"; 409 es "conflicto con el estado
  actual del recurso", que es exactamente el caso.
- **¿Por qué PKCE si el cliente corre en un servidor?** El cliente `donatrack-frontend` es público (sin secreto);
  PKCE asegura que solo quien inició el login pueda canjear el `code`.
- **¿Qué es `state` y `nonce`?** `state` protege el callback contra CSRF; `nonce` evita la reutilización
  (*replay*) de un ID token.

---

## 7. Cómo probarlo

1. Crear un **ID de cliente OAuth (aplicación web)** en Google Cloud Console, con redirect URI
   `http://localhost:8084/realms/donatrack/broker/google/endpoint`.
2. `DonaTrack/.env`: `GOOGLE_LOGIN_ENABLED=true`, `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`.
3. `.env` del front: `SOCIAL_LOGIN_PROVIDERS=google`.
4. `docker compose up --build keycloak servicio-donaciones` (y lo que haga falta) y `npm run dev` en el front.
5. Ingresar con una cuenta de Google que **no** sea donante → aparece "Completá tu perfil" → guardar →
   panel de donante. Volver a ingresar → entra directo al panel.

Tests automáticos:
- Backend: `mvn -pl mensajeria install -DskipTests` y luego `mvn -pl servicio-donaciones test`.
- Frontend: `npm test`.
