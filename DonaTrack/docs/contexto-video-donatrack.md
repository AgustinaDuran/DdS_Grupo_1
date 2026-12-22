# Contexto para el video de DonaTrack

Este documento es el contexto completo para producir el video final del TP de DonaTrack (Diseño de Sistemas, UTN FRBA, curso K3002, Grupo 1), con animaciones, rótulos y placas. Resume los dos repositorios (backend y frontend), el guion que ya existe y los datos exactos que conviene animar.

---

## 1. Qué es DonaTrack

Sistema para gestionar y dar trazabilidad a las donaciones de **UTN Solidaria**, desde que entran al depósito hasta que llegan a una entidad beneficiaria.

**Tres actores:**

| Actor | Qué quiere |
|---|---|
| Persona donante | Saber qué pasó con lo que donó. Suma misiones, insignias y ranking. |
| Entidad beneficiaria | Cargar lo que necesita y recibirlo. Confirma la recepción con fotos. |
| Persona administradora | Operar el depósito: carga donaciones, elige a qué entidad va cada una, administra camiones y rutas. |

**Integrantes (Grupo 1):** Aguero Silva Daniel, Duran Agustina Denise, Elías Thiago, Letizia Joaquín, Sarba Máximo, Schoeffler Facundo Ezequiel, Tilve Franco Enrique, Tisman Facundo Martín.

---

## 2. Los dos repositorios

| Repo | Qué tiene | Stack |
|---|---|---|
| `DdS_Grupo_1/DonaTrack` (backend) | 5 servicios Spring Boot + 2 librerías compartidas, Docker Compose, Keycloak, observabilidad, despliegue | Java 23, Spring Boot 3.5, Maven multimódulo |
| `dds_grupo_1_frontend` (frontend) | Cliente web MVC renderizado en el servidor | Node 20, Express 5, Handlebars, express-session, Leaflet 1.9.4, openid-client |

### 2.1 Backend: servicios

| Servicio | Puerto local | Responsabilidad | Base |
|---|---|---|---|
| **Donaciones** | 8080 | Núcleo: donantes, entidades, necesidades, bienes, categorías, ciclo de vida de la donación, asignación. Coordina al resto. | MySQL |
| **Notificaciones** | 8081 | Envía mails (Brevo). Soporta mail, SMS y WhatsApp (solo mail envía de verdad). | MySQL |
| **Incentivos** | 8082 | Gamificación: misiones, insignias, categorías de donante, ranking mensual. | MySQL |
| **Logística** | 8083 | Camiones, entregas, rutas con optimizador externo, mapa en tiempo real. REST + GraphQL. | MongoDB |
| **Logística mock** | — | Simula un proveedor de logística externo con otra API (en inglés). Respaldo por failover. | — |
| **Keycloak** | 8084 | Login OIDC, JWT, roles, login con Google. | — |
| `mensajeria` (librería) | — | Config de RabbitMQ y publicador, compartida. | — |
| `rate-limit` (librería) | — | Filtro de rate limiting compartido (Bucket4j). | — |

### 2.2 Backend: capas (iguales en todos los servicios)

```
controller   → API REST, DTOs
service      → casos de uso, orquesta
dominio      → entidades y reglas de negocio
repository   → Spring Data JPA / MongoDB
integracion  → clientes a otros servicios, colas, schedulers
```

Las dependencias van en un solo sentido: controller → service → dominio / repository / integracion.

### 2.3 Frontend

- El navegador **nunca** llama a las APIs. El servidor Node recibe el request, llama a las APIs con el token de la sesión, arma el modelo y devuelve HTML hecho con Handlebars.
- Formularios con Post/Redirect/Get y mensajes flash que se muestran como toasts.
- Rutas protegidas por rol con `requireRole("ADMIN" | "ENTIDAD" | "DONANTE")` en `server.js`.
- Login: Authorization Code + PKCE contra Keycloak. Los tokens quedan en la sesión del servidor; el navegador solo tiene la cookie `donatrack.sid`.
- El mapa es la única parte que hace polling desde el navegador (a un endpoint propio del front, cada 10 s).

**Pantallas principales:**

| Ruta | Pantalla |
|---|---|
| `/` | Landing pública: propósito, indicadores, donaciones del último mes, mapa de entregas |
| `/galeria` | Fotos de donaciones entregadas, sin login |
| `/seguimiento`, `/entregas/:id` | Seguimiento público de una entrega |
| `/login`, `/registro`, `/completar-perfil` | Ingreso (usuario/contraseña o Google), registro de entidad, perfil de donante nuevo |
| `/donante`, `/donante/donaciones` | Panel del donante: métricas, categoría, misión actual, insignias; sus donaciones filtrables |
| `/entidad`, `/entidad/donaciones/:id` | Panel de entidad: necesidades; donaciones asignadas; confirmar recepción con fotos o marcar no recibida |
| `/administracion` | Panel admin: métricas, flota, ranking mensual, historial de notificaciones |
| `/admin/donaciones/nueva` → `/resultado` | Ingreso de una donación (se segmenta) |
| `/admin/donaciones/importar` | Importación CSV de donantes |
| `/admin/donaciones/pendientes` | Cola de asignación con ranking por donación |
| `/admin/logistica/camiones` · `/entregas` · `/mapa` | Flota, planificación de rutas, mapa en tiempo real |
| `/admin/categorias` | ABM de categorías y subcategorías |

---

## 3. El recorrido de una donación (hilo narrativo del video)

```
Donante trae cosas al depósito
   ↓  Admin carga todo en UNA operación (DonacionCompleta)
   ↓  El dominio la SEGMENTA: una Donacion por subcategoría
EN DEPÓSITO
   ↓  03:00 AM: dos algoritmos rankean entidades (hasta 10 cada uno)
   ↓  Admin ve la intersección y elige la entidad
ASIGNACIÓN REALIZADA  → mail a entidad y donante; se registra la entrega en Logística
   ↓
LISTA PARA ENTREGAR
   ↓  00:00: Logística manda lotes de hasta 100 entregas al optimizador externo
   ↓  El optimizador responde por callback con las rutas por camión
   ↓  El chofer inicia la ruta
EN TRASLADO  → mail con link al mapa en tiempo real
   ↓
ENTREGADA (entidad confirma con fotos → galería pública)   o   ENTREGA FALLIDA → vuelve a EN DEPÓSITO
   ↓
Incentivos: suma a misiones, puede ganar insignia → webhook a Make → posteo en Discord
```

### 3.1 Máquina de estados de la donación (patrón State)

Transiciones exactas del código (`dominio/donacion/Estado*.java`):

| Estado | Puede pasar a |
|---|---|
| `EN_DEPOSITO` | `ASIGNACION_REALIZADA`, `VENCIDA` |
| `ASIGNACION_REALIZADA` | `LISTA_PARA_ENTREGAR` |
| `LISTA_PARA_ENTREGAR` | `EN_TRASLADO` |
| `EN_TRASLADO` | `ENTREGADA`, `ENTREGA_FALLIDA` |
| `ENTREGA_FALLIDA` | `EN_DEPOSITO` (vuelve a revisión) |
| `ENTREGADA` | estado final |
| `VENCIDA` | estado final |

Una transición inválida lanza excepción. La donación guarda el estado actual y además el historial completo (desnormalización).

**Estados de una entrega en Logística:** `PENDIENTE` → `EN_TRASLADO` → `ENTREGADA` o `NO_RECIBIDA`.

### 3.2 Algoritmos de asignación (patrón Strategy)

Interfaz `AlgoritmoAsignacion`; Spring inyecta todas las implementaciones en `CoordinadorAsignacion`, que corre cada una y calcula la **intersección**.

| Algoritmo | Regla | Límite |
|---|---|---|
| **Compatibilidad semántica** | Filtra entidades con una necesidad activa de la misma subcategoría que la donación. Ordena por cantidad total pedida (mayor primero). | 10 entidades |
| **Prioridad a subatendidos** | Ordena por cuántas donaciones entregadas recibió cada entidad en los últimos 3 meses (menos primero). | 10 entidades |

El admin ve primero las entidades que aparecen en ambos rankings; si no hay coincidencias, ve los dos rankings completos. Agregar un algoritmo nuevo = agregar una clase.

### 3.3 Incentivos (gamificación)

Tres categorías de donante, cada una con 4 misiones. Completar todas las misiones sube de categoría. Cada misión da una insignia (Factory de insignias).

| Misión | Colaborador (Bronce) | Sostenedor (Plata) | Transformador (Oro) |
|---|---|---|---|
| Racha: meses consecutivos donando | 3 | 6 | 12 |
| Completitud: categorías distintas | 3 | 6 | 9 |
| Hábil donador: bienes donados | 2 | 10 | 20 |
| Donaciones exitosas | 2 | 5 | 10 |

- 4 tipos × 3 niveles = **12 insignias** (ej. "Racha - ORO").
- La racha se reinicia si pasa un mes completo sin donar.
- Ranking mensual: se calcula el día 1 de cada mes a las 00:00 y queda guardado (podio fijo).
- Al ganar una insignia: webhook a **Make** → Data store con el título según misión y nivel → publicación en Discord felicitando al donante. Timeouts cortos (2 s / 3 s), nunca frena una donación.

### 3.4 Tareas programadas (buena materia para un reloj animado)

| Hora | Proceso | Servicio |
|---|---|---|
| 00:00 diario | Planificación de rutas (lotes de 100 al optimizador) | Logística |
| 00:00 día 1 de cada mes | Ranking mensual de donantes | Incentivos |
| 03:00 diario | Asignación: corren los dos algoritmos | Donaciones |
| 09:00 diario | Aviso de inactividad a donantes | Donaciones |
| cada 60 s | Polling de estados de entregas | Donaciones → Logística |
| cada 10 s | Refresco del mapa | Front |

---

## 4. Cómo se comunican las partes

| Mecanismo | Dónde | Por qué |
|---|---|---|
| **REST síncrono** | Donaciones → Incentivos, Donaciones → Logística | Necesita saber si el otro aceptó. Timeouts explícitos (3 s conexión, 5 s lectura). |
| **RabbitMQ** | Donaciones e Incentivos → Notificaciones | "Disparar y olvidar". Exchange direct, cola durable, **dead-letter queue**, mensajes JSON. Si el mail falla, no se pierde nada ni se bloquea a quien publicó. |
| **Polling** | Donaciones consulta a Logística cada 60 s | La consigna prohíbe que Logística llame a Donaciones. Idempotente: no notifica dos veces. |
| **Callback** | Optimizador externo → `POST /api/logistica/rutas` | La planificación tarda; por eso Logística necesita URL pública. |
| **Webhook saliente** | Incentivos → Make | Publicar logros en redes. |
| **GraphQL** | Front → Logística (`POST /graphql`) | El front pide solo los campos que muestra. Queries: `entregas(filtro)`, `entrega(id)`, `camiones`, `rutasActivas`. |

### 4.1 Broker de logística (patrones Adapter + failover)

`BrokerLogistica` habla con una lista ordenada de `ProveedorLogistica`:
1. `LogisticaPropiaAdapter` → nuestro servicio de Logística.
2. `LogisticaMockAdapter` → proveedor externo con otra API (rutas, campos y estados en inglés), traducido por el adapter.

Al registrar una entrega prueba en orden y se queda con el primero que responde. Al consultar pregunta a todos. Sumar un proveedor = agregar una clase.

### 4.2 Notificaciones (Strategy + Factory)

`MedioEnvioFactory` crea `EnvioMail`, `EnvioSMS` o `EnvioWhatsapp` según el contacto. `Notificador` llama a `notificar(...)` sin saber cuál es. Si falla, la notificación queda guardada como fallida con el motivo. `EnvioMail` delega en `BrevoClienteEmail` (POST a la API de Brevo). Si faltan credenciales, arranca con un cliente nulo (Null Object) en vez de no arrancar.

---

## 5. Persistencia

- **Políglota:** Donaciones, Incentivos y Notificaciones en **MySQL 8** con JPA/Hibernate, un esquema y un usuario por servicio. Logística en **MongoDB 7**.
- Ningún servicio lee las tablas de otro.
- Jerarquías del dominio (estados, tipos de donante, bienes) con herencia JPA (`JOINED`).
- **Mongo modelado por cómo se lee:** la ruta activa embebida en el camión; el historial de estados embebido en la entrega; la ruta referencia entregas por id.
- **Desnormalizaciones clave:** la donación guarda `estado_actual_id` además del historial; Incentivos guarda su propia copia de cada donación y contadores (`total_donaciones`, `impacto_acumulado`); el podio mensual queda fijo; Notificaciones guarda el destinatario al momento del envío.

---

## 6. Seguridad, rate limiting y observabilidad

- **Keycloak** como único proveedor de identidad (SSO). Login con usuario/contraseña o Google (identity brokering, `kc_idp_hint=google`). Quien entra por Google recibe rol `DONANTE`; si es su primera vez va a `/completar-perfil`.
- Access token de 5 min; el front lo renueva si faltan menos de 30 s (`refreshIfNeeded`).
- Cada servicio Spring es **resource server**: valida el JWT, toma el claim `roles` con prefijo `ROLE_`.
- **Rate limiting:** 200 solicitudes cada 5 min por cliente (token bucket, Bucket4j). Clave = usuario del JWT o IP. Responde **429** con `Retry-After`. El front muestra "Demasiadas solicitudes. Esperá N segundos y volvé a intentar." y reenvía la IP real (`X-Forwarded-For`). Los healthchecks nunca se limitan.
- **Observabilidad:** Prometheus (métricas), Grafana Alloy → Loki (logs), Tempo (trazas), todo en Grafana. Dashboards *DonaTrack — Visión general* y *DonaTrack — Logs* (se filtra por id de donación y se ve su historia entre servicios). Mails y teléfonos enmascarados en los logs (`a***@mail.com`).
- **Autoheal:** cada contenedor tiene healthcheck; `autoheal` reinicia los que quedan unhealthy (5 fallos seguidos, unos 75 s).

## 7. Despliegue

Todo en una VM con Docker Compose detrás de **Caddy** (HTTPS automático). Solo se exponen los puertos 80 y 443.

| URL | Qué atiende |
|---|---|
| `https://app.<DOMAIN>` | Frontend |
| `https://auth.<DOMAIN>` | Keycloak |
| `https://<DOMAIN>` | APIs (Caddy enruta por path) |
| `https://grafana.<DOMAIN>` | Grafana |

Las imágenes se construyen localmente y se suben a Docker Hub (7 imágenes: donaciones, notificaciones, incentivos, logistica, logistica-mock, keycloak, frontend). El servidor solo baja imágenes. Builds multi-stage (Maven compila, la imagen final solo tiene JRE + .jar).

---

## 8. Stack completo (para una slide)

| Capa | Tecnología |
|---|---|
| Servicios de negocio | Java, Spring Boot, Maven multimódulo, OpenAPI/Swagger |
| Persistencia relacional | MySQL 8, JPA/Hibernate, un esquema por servicio |
| Persistencia documental | MongoDB 7, Spring Data MongoDB (solo Logística) |
| Mensajería | RabbitMQ, librería compartida `mensajeria` |
| Autenticación | Keycloak (OIDC, JWT), login con Google |
| Front | Node 20, Express, Handlebars, express-session, Leaflet |
| Automatización | Webhook de Make (el enunciado sugería n8n; se eligió Make como decisión) |
| API flexible | GraphQL en Logística |
| Rate limiting | Bucket4j, librería compartida `rate-limit` |
| Observabilidad | Prometheus, Grafana, Loki, Tempo, Alloy, autoheal |
| Despliegue | Docker, Docker Compose, Caddy (HTTPS), Docker Hub, VM |

**Patrones de diseño usados:** State (estados de donación), Strategy (algoritmos de asignación y medios de envío), Factory (medios e insignias), Adapter (proveedores de logística), Composite (categorías), Null Object (cliente de mail sin configurar).

---

## 9. Identidad visual (para que las animaciones combinen con la app)

Sistema de diseño "Civic Solidary Modernism". Logo: "DonaTrack" con el lema **"Conectamos solidaridad"**.

| Token | Color | Uso |
|---|---|---|
| `--primary` | `#004ac6` | Azul principal, acciones |
| `--primary-hover` | `#2563eb` | Hover |
| `--ink` | `#0b1c30` | Texto |
| `--ink-muted` | `#434655` | Texto secundario |
| `--surface` | `#f8f9ff` | Fondo |
| `--surface-low` | `#eff4ff` | Fondo de secciones |
| `--surface-raised` | `#ffffff` | Tarjetas |
| `--outline` | `#c3c6d7` | Bordes |
| `--green` / `--green-soft` | `#006c49` / `#d7f7e9` | Estados positivos (entregada, éxito) |
| `--violet` / `--violet-soft` | `#632ecd` / `#e9ddff` | Incentivos, insignias |
| `--red` / `--red-soft` | `#ba1a1a` / `#ffdad6` | Errores, fallida, vencida |

- **Tipografías:** Plus Jakarta Sans 600/700 (títulos), Inter 400–700 (texto). Ambas de Google Fonts.
- **Radios:** 8 / 12 / 16 px. Sombras suaves.
- **Para medallas:** Bronce / Plata / Oro.

**Assets del repo del front que se pueden reutilizar:**
- `Interfazes/*.png`: mockups de las pantallas (acceso, donante, entidad, admin, registro de entidad, login de entidad, visualizar donación).
- `public/images/visitante/`: ilustraciones (`alimentos.png`, `ropa.png`, `comunidad.png`, `entrega-caja.png`, `login-ilustracion.png`), fotos `donacion1..9.jpeg` e íconos en `icons.svg` (incluye `#brand`, el logo).

---

## 10. El guion que ya existe

Está en el doc "Guion video final DonaTrack". Hay dos versiones del plan:

- **Pestaña 1 (plan general):** video de ~21 min, 8 personas, en tres bloques en el orden que pide el profesor: (1) requerimientos y diseño, (2) demo sobre el sistema desplegado, (3) recorrida por el código.
- **Pestaña "Parte 3: demo y código" (versión más trabajada):** 5 clips, **9:20 en total**, que siguen a una misma donación. Cada clip alterna tomas DEMO (sistema desplegado) y CÓDIGO (IDE).

### 10.1 Los 5 clips de la Parte 3

| # | Responsable | Tema | Duración | Frase de pase |
|---|---|---|---|---|
| 1 | Facu Tisman | Autenticación y notificaciones | 2:05 | "Ya con sesión de admin, Facu nos muestra cómo entra una donación." |
| 2 | Facu Schoeffler | Ingreso de donaciones y necesidades | 2:05 | "Estas donaciones quedan en depósito; Thiago muestra cómo se decide a quién van." |
| 3 | Thiago | Asignación, algoritmos e importación CSV | 1:45 | "Una vez asignadas, las donaciones pasan a Logística, que muestra Maxi." |
| 4 | Maxi | Logística | 2:35 | "Además de viajar, cada donación suma a los incentivos de quien la hizo, que muestra Agus." |
| 5 | Agus | Incentivos | 1:30 | Cierre del video |

### 10.2 Tomas de cada clip, con rótulo y archivos

**Clip 1 — Tisman**
1. DEMO · *Ingreso con SSO* (0:00–0:30): `/login` → Google → `/completar-perfil` → panel donante; corte a ingreso de admin con usuario y contraseña.
2. CÓDIGO · *Autenticación* (0:30–1:10): front `src/services/auth-service.js` (`storeTokens`, `refreshIfNeeded`), `src/services/api-client.js` (header `Authorization: Bearer`), `server.js` (`requireRole("ADMIN")`); back `servicio-donaciones/.../config/SecurityConfig.java`.
3. CÓDIGO · *RabbitMQ + Strategy* (1:10–1:45): `NotificacionesClient.java` → `mensajeria/.../ConfiguracionRabbit.java` (cola durable + DLQ) → `NotificacionQueueConsumer.java` (`@RabbitListener`) → `MedioEnvioFactory.java` → `Notificador.java`.
4. CÓDIGO + DEMO · *Mail vía Brevo* (1:45–2:05): `EnvioMail.java`, `BrevoClienteEmail.java`, y el mail de bienvenida llegando a la bandeja.

**Clip 2 — Schoeffler**
0. DEMO · *Panel de administración* (20 s): `/administracion`.
1. DEMO · *Ingreso de donaciones* (0:00–0:40): `/admin/donaciones/nueva` con 6 sillas usadas, 100 paquetes de fideos y 50 tetra-packs de tomate (vence 01/01/2027) → `/resultado` con varias donaciones, una por subcategoría.
2. CÓDIGO · *Segmentación* (0:40–1:15): `DonacionesService.java` (`registrarDonacion`) → `DonacionCompleta.java` (`segmentarDonacion`) → `Bien.java`.
3. DEMO · *Necesidades* (1:15–1:45): como entidad en `/entidad`, una necesidad recurrente (100 paquetes de fideos por semana) y una extraordinaria (30 sillas por una inundación).

**Clip 3 — Thiago**
1. DEMO · *Asignación de donaciones* (0:00–0:35): `/admin/donaciones/pendientes` → las sillas → ranking de cada algoritmo y entidades en común → asignar → toast, estado *Asignación realizada*.
2. CÓDIGO · *Strategy* (0:35–1:10): `AlgoritmoAsignacion.java` → `CompatibilidadSemantica.java` → `CoordinadorAsignacion.java` (`interseccion`) → `JobAsignacion.java` (`@Scheduled`, 3 AM).
3. DEMO · *Importación CSV · 20.000 filas* (1:10–1:25): `/admin/donaciones/importar` → resumen con creados, actualizados y errores. Se lee línea por línea con un índice mail → donante.

**Clip 4 — Maxi**
0. DEMO · *Logística · Camiones* (20 s): flota con patente, volumen, altura y carga; patentes de otros países; baja de un camión en ruta deja sus entregas como no recibidas.
1. DEMO · *Logística · Planificación* (0:00–0:25): `/admin/logistica/entregas` → *Planificar* → *Simular optimizador* → rutas por camión con orden de visita.
2. CÓDIGO · *Optimizador externo* (0:25–0:50): `LogisticaService.java` (`MAX_ENTREGAS_POR_LOTE = 100`, `@Scheduled`) y `LogisticaController.java` (`POST /api/logistica/rutas`).
3. DEMO · *Seguimiento en tiempo real* (0:50–1:20): *Iniciar ruta* → `/admin/logistica/mapa` → mover el camión con `PUT /api/logistica/camiones/{patente}/ubicacion` desde Swagger → el marcador se mueve → mail de inicio de ruta.
4. DEMO · *Confirmación de recepción* (1:45–1:55): como entidad, `/entidad/donaciones/:id` → *Confirmar recepción* con foto.
5. CÓDIGO · *Broker + Polling* (1:55–2:15): `BrokerLogistica.java` (`registrarEntregas`) → `LogisticaPollingScheduler.java`.

**Clip 5 — Agus**
1. DEMO · *Incentivos* (0:00–0:25): `/donante` → métricas, categoría junto al nombre, misión actual con barra de progreso, vitrina de insignias.
2. CÓDIGO · *Misiones* (0:25–1:05): `Mision.java` → `MisionRacha.java` → `CategoriaDonante.java` (`GetSiguienteCategoria`) → `DonanteIncentivos.java` (`CalcularRachaActual`).
3. DEMO · *Automatización con Make* (1:05–1:30): escenario de Make (webhook → Data store → Discord) y la publicación. Cierre: "Con esto terminamos el recorrido por el flujo de DonaTrack…".

### 10.3 Reglas de montaje ya acordadas

- Cada toma se abre con su **rótulo**. Las tomas de CÓDIGO llevan una etiqueta fija en una esquina. Entre clips va una **placa con el nombre de la persona y el tema**.
- Archivos de cada toma: `P3-<clip>-<toma>-<persona>-<DEMO|CODIGO>.mp4` (ej. `P3-4-3-Maxi-CODIGO.mp4`).
- 1920×1080, navegador al 125%, IDE con letra de ~18 pt y el mismo tema para todos.
- Un segundo de silencio al principio y al final de cada toma, para las transiciones.
- Audio sin música; la música se agrega en el montaje.
- En código se resalta la línea que se nombra, sin scrollear mientras se habla.
- **Nunca mostrar** el `.env`, contraseñas, tokens en Swagger ni la IP del servidor.

---

## 11. Ideas de animación apoyadas en datos reales

Todas usan datos exactos del sistema, así que se pueden animar sin inventar nada:

1. **Intro / arquitectura:** los 5 servicios como tarjetas que aparecen alrededor de Donaciones (el núcleo), con flechas que se dibujan por tipo de comunicación: REST (línea sólida), RabbitMQ (línea punteada con un sobre viajando), polling (flecha que pulsa cada tanto), callback (flecha de vuelta desde "Optimizador externo").
2. **Segmentación:** una caja "Donación completa" con sillas, fideos y tomates que se abre y se divide en tres tarjetas, una por subcategoría.
3. **Máquina de estados:** chips con los 7 estados (azul en curso, verde Entregada, rojo Fallida/Vencida); una ficha recorre el camino feliz y en Entrega fallida rebota a En depósito.
4. **Asignación:** dos columnas de hasta 10 entidades (una por algoritmo) que se iluminan donde coinciden (diagrama de Venn o resaltado de la intersección). Reloj marcando 03:00.
5. **Logística:** 100 entregas que se agrupan en un lote, viajan al optimizador y vuelven como rutas por camión con orden de visita; un camión que se mueve sobre el mapa.
6. **RabbitMQ:** mensajes que entran a la cola; uno falla y cae a la dead-letter queue en vez de perderse.
7. **Broker con failover:** el request intenta "Logística propia", aparece una X, y pasa al "Proveedor externo" (con un globito que traduce campos al inglés).
8. **Incentivos:** escalera Colaborador → Sostenedor → Transformador con medallas Bronce / Plata / Oro y barras de progreso de las 4 misiones con sus números (3/6/12, 3/6/9, 2/10/20, 2/5/10).
9. **Rate limiting:** un balde con 200 fichas que se vacían con cada request; al llegar a 0 aparece "429 · Esperá N segundos" y a los 5 minutos se vuelve a llenar.
10. **Línea de tiempo del día:** 00:00 rutas · 03:00 asignación · 09:00 aviso de inactividad · día 1 del mes ranking.
11. **Cierre:** logo DonaTrack con "Conectamos solidaridad" y créditos con los 8 integrantes.

Ya tengo todo lo necesario. Hay una buena noticia para el arreglo del front: la sesión **ya guarda el id del donante** (`donanteId`, en `routes/auth.js:176`), así que es un cambio de una línea.

---

# Lo que cambió Agus en la rama `incentivos`: arreglos pendientes y pruebas en el front

## A. Arreglos

### Imprescindibles (sin esto se rompe el uso normal)

**1. El front manda el nombre del donante a Incentivos (dan 400 perfil, misiones y vitrina)**
- En el front, [routes/donor.js:14](../dds_grupo_1_frontend/routes/donor.js#L14): hoy usa `user.incentivosUsuario` (el nombre). Hay que usar `user.donanteId`.
- Después, `incentivosUsernameFor()` y `incentivosUsuario` quedan sin uso: se pueden borrar, junto con su test en `test/auth-service.test.js`.

**2. Donaciones que quedan trabadas si Logística saltea un estado entre dos consultas**
- En el back, [LogisticaPollingScheduler.java](DonaTrack/servicio-donaciones/src/main/java/org/donatrack/integracion/LogisticaPollingScheduler.java), método `procesarEntrega`.
- Ejemplos: si Donaciones está en `LISTA_PARA_ENTREGAR` y Logística ya dice `ENTREGADA` o `ENTREGA_FALLIDA`, hoy lo descarta.
- Arreglo: avanzar por los estados intermedios hasta llegar al que informa Logística, notificando en cada paso, en lugar de descartar el cambio.

**3. Recrear la base local**
- Cambió el esquema de Incentivos y de necesidades. Correr `docker compose down` y después `docker compose up --build -d`. MySQL no tiene volumen, así que se recrea con el script nuevo.

### A decidir en equipo

**4. `ASIGNACION_REALIZADA` dura un instante**
- Al confirmar la entidad, la donación pasa directo a `LISTA_PARA_ENTREGAR` ([DonacionesService.java](DonaTrack/servicio-donaciones/src/main/java/org/donatrack/service/DonacionesService.java), caso `ASIGNACION_REALIZADA`).
- Hay que elegir una de dos:
  - **Que se vea "Asignada":** sacar ese `donacion.siguiente()`.
  - **Que pase directo:** sacar "Asignada" del front, en `RECORRIDO` de `src/lib/asignaciones-vista.js` y en los filtros de `src/lib/asignaciones-validacion.js`.

**5. Datos que ya existen (solo importa si hay una base con datos reales, como el deploy)**
- `donantes_incentivos` tiene filas guardadas con el nombre como clave. Hace falta un script que las pase al id del donante, o empezar con la base limpia.
- Las necesidades recurrentes que ya estaban inactivas no tienen `fecha_proxima_reactivacion`, así que nunca se reactivan solas.

### Menores
- **6.** `NecesidadesService.obtenerNecesidades` escribe en la base dentro de un GET. Funciona, pero conviene dejarlo solo en el cron.
- **7.** Incentivos hace 3 llamadas a Donaciones por cada carga del perfil para comprobar que el donante es el dueño. Si Donaciones está caído, el perfil devuelve 503.
- **8.** Para la próxima: commits más chicos y con mensajes claros. 74 archivos con el mensaje "resolucion errores tabla" no se pueden revisar.

---

## B. Pruebas en el front

Antes de empezar: base recreada, back en `incentivos` y front con `npm install` hecho.

### Donante
- [ ] Entrar como donante y abrir su panel: **perfil, misiones y vitrina cargan sin error**. Esto requiere el arreglo 1.
- [ ] Entrar como **otro** donante: ve sus propios datos y no los del anterior.
- [ ] Con los datos de prueba, Ana (id 1) debería tener 3 insignias, Martín (id 2) 1 y Supermercados (id 3) 2.
- [ ] Cargar una donación nueva: el **total de donaciones** sube enseguida. "Donaciones exitosas" **no** sube todavía.
- [ ] Misión **hábil donador**: una donación con muchas unidades la hace avanzar; varias donaciones chicas no.
- [ ] **Racha**: si el donante no donó este mes, muestra 0. Es el comportamiento nuevo y está bien.
- [ ] El ranking mensual muestra **nombres**, no ids.

### Admin, asignación
- [ ] Asignar una donación a una entidad: revisar qué estado queda y cómo se ve la línea de recorrido (arreglo 4).
- [ ] Filtrar donaciones por "Asignada" y ver si devuelve algo.
- [ ] Marcar una donación como vencida: sigue funcionando.
- [ ] Ver el listado de notificaciones: carga bien con la sesión de admin.

### Entidad
- [ ] Una entidad ve **sus propias** donaciones.
- [ ] Cambiar a mano el id de la URL por el de otra entidad: tiene que dar **403** y no mostrar datos.
- [ ] Confirmar la **recepción** con foto. Después de 1 o 2 minutos:
  - la donación pasa a **Entregada** en el front del donante y en el admin;
  - le llega la notificación al donante y a la entidad;
  - al donante le sube "Donaciones exitosas" y "Organizaciones ayudadas";
  - la necesidad de la entidad descuenta la cantidad entregada, y si se completa deja de figurar como activa.
- [ ] **Prueba de la traba (arreglo 2):** iniciar la ruta del camión y confirmar la recepción **antes de que pase un minuto**. Sin el arreglo, la donación se queda en "Lista para entregar" para siempre.
- [ ] Marcar una entrega como **no recibida** con un motivo: la donación pasa a "Entrega fallida".

### Logística (admin)
- [ ] Abrir un camión que no existe o iniciar una ruta sin camión: el front muestra un mensaje claro y no un error genérico. Ahora el back devuelve 404 o 409 en vez de 500.
- [ ] Planificar entregas dos veces seguidas: no se duplican las entregas ni se asignan dos veces al mismo camión.

### Que nada se haya roto
- [ ] No se puede marcar "Entregada" a mano desde ningún lado. Si alguna pantalla lo intenta, va a fallar con el mensaje "La entrega debe confirmarse desde Logística".
- [ ] Una entidad no puede editar ni borrar entidades: ahora eso es solo de admin. Verificar que ningún flujo de entidad lo necesite.

---

Si querés, lo publico como página con checkboxes para compartir con el grupo, o arranco directamente con los arreglos 1 y 2.