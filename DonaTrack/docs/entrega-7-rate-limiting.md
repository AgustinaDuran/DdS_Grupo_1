# Entrega 7: Rate limiting

Este documento cubre el **requerimiento 3** de la Entrega 7: *"implementar un sistema de limitación de solicitudes (Rate Limiting) que regule el tráfico entrante, protegiendo los recursos del sistema frente a abusos o sobrecarga"*.

Explica qué se implementó, por qué se eligió esta forma, cómo funciona por dentro, cómo se configura y cómo se prueba. La referencia corta del módulo está en [`rate-limit/README.md`](../rate-limit/README.md).

---

## 1. Resumen

- Los servicios **Donaciones, Incentivos, Notificaciones y Logística** limitan las solicitudes que reciben. Por defecto el límite es **200 solicitudes cada 5 minutos por cliente**.
- El cliente se identifica por el **usuario del JWT** (Keycloak). Si la solicitud no trae token, se usa la **IP**.
- Al superar el límite, el servicio responde **`429 Too Many Requests`** con:
  - el header `Retry-After`;
  - los headers estándar `RateLimit` / `RateLimit-Policy`;
  - un cuerpo JSON con la misma forma que el resto de los errores (`ErrorDTO`).
- El código está **una sola vez**, en un módulo Maven compartido (`rate-limit`) que usan los cuatro servicios.
- Los healthchecks (`/actuator/**`) **nunca** se limitan, para no romper el autorestart de Docker de la Entrega 7.
- El front muestra el mensaje *"Demasiadas solicitudes. Esperá N segundos y volvé a intentar."* y reenvía la IP del navegador al backend.

---

## 2. Decisiones de diseño

| # | Decisión | Por qué |
|---|---|---|
| D1 | El límite se aplica **en el backend (Spring)**, no en el front. | Las APIs son accesibles sin pasar por el front: los puertos 8080–8083 están publicados y en prod Caddy enruta `/api/*` directo a cada servicio. Un límite que estuviera solo en el front se esquivaría llamando a la API directamente. El requerimiento pide proteger *los recursos del sistema*, que son los microservicios. |
| D2 | Se usa **Bucket4j** (algoritmo *token bucket*). | Es la librería estándar de rate limiting en Java. Es liviana y no necesita infraestructura extra. Además, permite pasar a un almacenamiento distribuido (Redis) sin cambiar el algoritmo. |
| D3 | Hay **un único límite** por cliente (200 / 5 min), igual para todos los servicios y configurable. | Es simple de explicar, de probar y de ajustar. Es el mismo criterio que `express-rate-limit` con un `limiteGeneral`. |
| D4 | La clave del cliente es el **usuario del JWT (`sub`)**, o la IP si no hay token. | El front llama al backend **desde su servidor Node**, así que el backend ve a todos los usuarios con la misma IP. Con un límite solo por IP, todos los usuarios compartirían un único cupo de 200, y con pocos usuarios a la vez el sistema ya respondería 429. |
| D5 | El código vive en un **módulo compartido** (`rate-limit`), como `mensajeria`. | Hay una sola implementación para los cuatro servicios. Cambiar el comportamiento (por ejemplo, el mensaje) se hace en un solo lugar. |
| D6 | El filtro corre **después de Spring Security**. | Así ya se sabe quién es el usuario cuando se calcula la clave. Las solicitudes rechazadas por seguridad (401/403) no gastan cupo. |
| D7 | Los healthchecks y Swagger **no se limitan**. | Si `/actuator/health` respondiera 429, Docker marcaría el contenedor como *unhealthy* y lo reiniciaría. El rate limiting rompería el monitoreo proactivo (requerimiento 2). |
| D8 | El 429 usa la **misma forma que `ErrorDTO`** (`status`, `codigo`, `mensaje`). | El front ya muestra el campo `mensaje` de los errores 4xx, así que el 429 se muestra sin código especial en cada pantalla. |
| D9 | `servicio-logistica-mock` **no** lleva rate limiting. | Simula a un proveedor externo. No forma parte de los recursos propios que hay que proteger. |

### Alternativas descartadas

- **Rate limiting en el gateway (Caddy, con el plugin `caddy-ratelimit`):**
  - Solo aplica en producción, porque en local no hay Caddy.
  - Requiere compilar una imagen de Caddy propia.
  - Solo puede limitar por IP, con el problema de D4.
- **`express-rate-limit` en el front:** no protege los servicios (ver D1). Podría sumarse como barrera adicional para las páginas del front, pero no reemplaza al límite del backend.

---

## 3. Cómo funciona

### 3.1 Algoritmo: token bucket

Cada cliente tiene un "balde" con **200 fichas**:

1. Cada solicitud **consume una ficha**.
2. Si quedan fichas, la solicitud pasa.
3. Si no quedan, se responde **429**.
4. Cada **5 minutos** el balde se vuelve a llenar por completo (recarga por intervalos, equivalente a una ventana fija).

```java
Bandwidth.builder()
        .capacity(limite)                        // 200 fichas
        .refillIntervally(limite, ventana)       // +200 cada 5 minutos
        .build();
```

### 3.2 Recorrido de una solicitud

```
Cliente ──► Tomcat ──► Spring Security (orden -100) ──► RateLimitFilter (orden 0) ──► Controller
                           │                                 │
                           │ JWT inválido → 401/403          │ ¿ruta excluida? (/actuator/**...) → pasa sin contar
                           │ (no gasta cupo)                 │ clave = usr:<sub>  o  ip:<ip>
                                                             │ ¿quedan fichas?
                                                             │    sí → headers RateLimit + sigue
                                                             │    no → 429 + Retry-After + JSON
```

### 3.3 Identificación del cliente

```java
Principal usuario = request.getUserPrincipal();   // lo completa Spring Security
if (usuario != null) return "usr:" + usuario.getName();   // getName() = sub del JWT
return "ip:" + ipDelCliente(request);
```

- **Con JWT válido**, la clave es `usr:<sub>`. Cada usuario tiene su propio cupo, aunque todos lleguen desde el servidor del front.
- **Sin JWT**, la clave es `ip:<ip>`. La IP es el primer valor del header `X-Forwarded-For`, si se confía en él (ver 4.3). Si no se confía, o el header no viene, se usa la IP de la conexión.

### 3.4 Dónde se guardan los contadores

- Los buckets se guardan en memoria, en un cache **Caffeine** (máximo 100.000 clientes).
- Si un cliente no hace solicitudes durante una ventana completa, su bucket se descarta. Para entonces ya estaría lleno, así que descartarlo no cambia nada y evita que el mapa crezca sin límite.
- **Cada servicio tiene sus propios contadores.** Las 200 solicitudes se cuentan por separado en Donaciones, en Logística, etc.

### 3.5 Respuesta

Toda solicitud que pasa por el filtro recibe los headers estándar del draft IETF *RateLimit header fields*. Son los mismos que manda `express-rate-limit` con `standardHeaders: "draft-7"`:

```
RateLimit-Policy: 200;w=300
RateLimit: limit=200, remaining=187, reset=241
```

Cuando se supera el límite:

```
HTTP/1.1 429
RateLimit-Policy: 200;w=300
RateLimit: limit=200, remaining=0, reset=241
Retry-After: 241
Content-Type: application/json;charset=UTF-8

{"status":429,"codigo":"DEMASIADAS_SOLICITUDES","mensaje":"Demasiadas solicitudes. Esperá 241 segundos y volvé a intentar."}
```

### 3.6 Cómo lo usa cada servicio sin escribir código

1. El módulo `rate-limit` está declarado en el `pom.xml` raíz.
2. Cada servicio lo agrega como dependencia en su `pom.xml`.
3. Cada `@SpringBootApplication` está en el paquete `org.donatrack`, así que escanea los subpaquetes. El filtro está en `org.donatrack.ratelimit`, entonces Spring lo encuentra.
4. Como es un `@Component` que implementa `Filter`, Spring Boot lo registra solo en Tomcat.
5. Cada Dockerfile copia el módulo (`COPY rate-limit ./rate-limit`) y compila con `mvn -pl <servicio> -am`. El `-am` también compila los módulos de los que depende el servicio.

---

## 4. Configuración

### 4.1 Propiedades

| Propiedad | Variable de entorno | Default | Para qué |
|---|---|---|---|
| `donatrack.rate-limit.enabled` | `RATE_LIMIT_ENABLED` | `true` | Prende o apaga el filtro sin tocar código. |
| `donatrack.rate-limit.limite` | `RATE_LIMIT_LIMITE` | `200` | Solicitudes permitidas por ventana. |
| `donatrack.rate-limit.ventana` | `RATE_LIMIT_VENTANA` | `5m` | Duración de la ventana (`30s`, `5m`, `1h`). |
| `donatrack.rate-limit.confiar-x-forwarded-for` | `RATE_LIMIT_CONFIAR_XFF` | `true` | Si se toma la IP anónima de `X-Forwarded-For`. |
| `donatrack.rate-limit.excluir-rutas` | — | `/actuator/**`, `/swagger-ui/**`, `/v3/api-docs/**` | Rutas que no se limitan. |
| `donatrack.rate-limit.rutas-internas` | — | vacío | Rutas servicio a servicio que no se limitan (se suman a las excluidas). |

### 4.2 Dónde se cambia

La configuración es **general**: los cuatro servicios leen las mismas variables. Para cambiar el límite o la ventana se editan las variables en `DonaTrack/.env`:

```
RATE_LIMIT_LIMITE=200
RATE_LIMIT_VENTANA=5m
```

Después se corre `docker compose up -d`. Solo se recrean los servicios afectados, sin recompilar.

Orden de prioridad:
1. Variable definida en la terminal o en el `environment:` del docker-compose.
2. `DonaTrack/.env`.
3. Default del docker-compose (`${RATE_LIMIT_LIMITE:-200}`).
4. Default del `application.properties` de cada servicio (`${RATE_LIMIT_LIMITE:200}`).
5. Default del código (`RateLimitProperties`).

Las plantillas `.env.example`, `.env.prod.example` y `.env.deploy.example` incluyen estas variables para que quien arme cada entorno sepa que existen.

### 4.3 Diferencias por entorno

| Entorno | Archivo | `X-Forwarded-For` | Motivo |
|---|---|---|---|
| Local | `docker-compose.yml` | Se confía | El front reenvía la IP del navegador. |
| Producción | `docker-compose.prod.yml` | Se confía | Caddy está adelante y **reemplaza** el `X-Forwarded-For` con la IP real. El cliente no puede falsificarlo. |
| Deploy de Logística | `docker-compose.deploy.yml` | **No** se confía (`RATE_LIMIT_CONFIAR_XFF: "false"`) | El puerto 8083 se publica sin proxy. Si se confiara, cualquiera podría mandar un `X-Forwarded-For` falso para esquivar el límite. |

### 4.4 Excepción: llamada interna Donaciones → Incentivos

Donaciones llama a `POST /api/incentivos/donantes/{donanteId}/donaciones` en estas condiciones:
- al registrar la donación, con su id de origen y sin organización asignada;
- una segunda vez cuando Logística confirma la entrega, para completar la organización sin duplicar la actividad;
- **sin token**;
- **sin reintento**: si falla, solo lo deja en el log.

Todas esas llamadas llegan desde la misma IP, la del contenedor de Donaciones. Si se limitaran, con suficiente actividad se perderían los puntos de incentivos de los donantes sin que nadie se entere. Por eso Incentivos excluye esa ruta:

```properties
donatrack.rate-limit.rutas-internas=/api/incentivos/donantes/*/donaciones
```

El polling de Donaciones a Logística (cada 10 segundos, unas 30 solicitudes cada 5 minutos) entra cómodo en el límite, así que no se excluye.

---

## 5. Cambios en el front

El front **no tiene configuración de rate limiting**: no sabe cuál es el límite y lo descubre por la respuesta. Los cambios son:

| Archivo | Cambio |
|---|---|
| `src/services/api-client.js` | Reenvía `X-Forwarded-For` con la IP del navegador (`req.ip`), para que los visitantes anónimos no compartan el cupo del servidor del front. Ante un 429, lee `Retry-After` y el `mensaje` del backend y arma `error.mensajeUsuario`. Agrega `error.retryAfter` y la función `esLimiteExcedido(error)`. |
| `src/services/logistica-client.js` | Ante un 429, conserva el mensaje del backend en lugar de reemplazarlo por el texto genérico de la acción. |
| `server.js` | El manejador global de errores muestra una página *"Demasiadas solicitudes"* con status 429 y `Retry-After`, en lugar de *"Algo salió mal"* con status 500. |
| `test/logistica-client.test.js`, `test/asignaciones-client.test.js` | Tests del 429 y del reenvío de IP. |

`asignaciones-client.js` e `ingreso-client.js` no necesitaron cambios: en los 4xx ya muestran el campo `mensaje` del backend.

---

## 6. Observabilidad

El rate limiting también deja información para el requerimiento 1:

- **Logs:** cada rechazo deja una línea `WARN` con el cliente y la ruta:
  ```
  WARN o.donatrack.ratelimit.RateLimitFilter : Rate limit excedido: cliente=ip:172.19.0.1 GET /api/categorias (reintentar en 58s)
  ```
- **Métrica:** cada rechazo incrementa el contador de Micrometer `donatrack.ratelimit.rechazos`, con el tag `tipo` = `usuario` | `ip`. Hoy Actuator solo expone `health` e `info`. Para ver la métrica hay que agregar `metrics` (o `prometheus`) a `management.endpoints.web.exposure.include`.

---

## 7. Pruebas

### 7.1 Automáticas

**Backend:** `rate-limit/src/test/java/org/donatrack/ratelimit/RateLimitFilterTest.java` tiene 8 tests:
- deja pasar hasta el límite y después responde 429, con `Retry-After`, los headers y el cuerpo esperado;
- la solicitud rechazada no llega al controller;
- los healthchecks nunca se limitan;
- las rutas internas no se limitan y las demás sí;
- dos usuarios desde la misma IP tienen cupos separados;
- el anónimo se identifica por el primer valor de `X-Forwarded-For`;
- con `confiar-x-forwarded-for=false` se usa la IP de la conexión;
- con `enabled=false` no se limita nada.

Para correrlos:
```powershell
# Con Maven instalado
mvn -pl rate-limit test

# Sin Maven, con Docker (desde DonaTrack)
docker run --rm -v "${PWD}:/app" -w /app maven:3.9-eclipse-temurin-23 mvn -q -f rate-limit/pom.xml test
```

**Front:** `npm test`, que incluye los tests del 429 y del reenvío de IP.

### 7.2 Manual (verificado)

1. Levantar con un límite bajo, sin tocar el `.env`:
   ```powershell
   $env:RATE_LIMIT_LIMITE="5"; $env:RATE_LIMIT_VENTANA="1m"; docker compose up -d --build --wait
   ```
2. Probar el corte:
   ```powershell
   1..7 | ForEach-Object { curl.exe -s -o NUL -w "%{http_code} " http://localhost:8080/api/categorias }
   # 200 200 200 200 200 429 429
   curl.exe -i http://localhost:8080/api/categorias        # muestra RateLimit, Retry-After y el JSON
   curl.exe http://localhost:8080/actuator/health          # sigue en 200
   ```
   Resultado: el 429 aparece en Donaciones y en Logística, cada uno con su propio cupo. Una IP distinta en `X-Forwarded-For` sigue respondiendo 200, y los contenedores siguen *healthy*.
3. Desde el front, sin Keycloak:
   1. Poner `AUTH_DEV_BYPASS=true` en el `.env` del front y reiniciar `npm run dev`.
   2. Abrir `http://localhost:3000/donante/donaciones?donanteId=1` y refrescar 3 o 4 veces.
   3. Aparece *"Demasiadas solicitudes. Esperá N segundos y volvé a intentar."*.
   4. Al terminar, volver a `AUTH_DEV_BYPASS=false`.

   El inicio y la galería del front usan datos fijos y no llaman al backend, así que ahí el límite nunca aparece.
4. Volver al límite normal: `docker compose up -d`, desde una terminal nueva.

---

## 8. Limitaciones y trabajo futuro

- **Contadores en memoria por instancia.** Con una réplica por servicio, como en este TP, el límite es exacto. Para escalar horizontalmente habría que pasar a Bucket4j con **Redis**, para que las réplicas compartan los contadores.
- **Anónimos en producción.** Si el front llama a la API a través de Caddy, Caddy reemplaza el `X-Forwarded-For` del front por la IP del servidor del front. En ese caso, los visitantes anónimos que entran por el front comparten un cupo. Los usuarios logueados no se ven afectados, porque se limitan por usuario. Se resolvería configurando `trusted_proxies` en Caddy con la IP del front.
- **Página de Seguimiento del front (`/seguimiento`).** Ante un 429 muestra el texto genérico *"No se pudo cargar la información."*, porque usa `error.message` en lugar de `error.mensajeUsuario`. El límite funciona igual: solo cambia el texto que se muestra.
- **Límite único.** Todos los endpoints comparten el mismo cupo. Si hiciera falta, se podría agregar un límite más estricto para endpoints sensibles, como el registro público de entidades.

---

## 9. Archivos involucrados

**Backend (`DonaTrack/`):**

| Archivo | Qué hay |
|---|---|
| `rate-limit/pom.xml` | Módulo nuevo: Bucket4j y Caffeine. |
| `rate-limit/src/main/java/org/donatrack/ratelimit/RateLimitFilter.java` | El filtro. |
| `rate-limit/src/main/java/org/donatrack/ratelimit/RateLimitProperties.java` | La configuración y sus defaults. |
| `rate-limit/src/test/java/org/donatrack/ratelimit/RateLimitFilterTest.java` | Tests. |
| `rate-limit/README.md` | Referencia corta del módulo. |
| `pom.xml` | Registra el módulo. |
| `servicio-{donaciones,incentivos,notificaciones,logistica}/pom.xml` | Dependencia `rate-limit`. |
| `servicio-*/src/main/resources/application.properties` | Propiedades `donatrack.rate-limit.*`. Incentivos además tiene `rutas-internas`. |
| `servicio-*/Dockerfile` | `COPY rate-limit`. El del mock copia solo el pom, porque Maven lo necesita aunque el mock no use el módulo. |
| `docker-compose.yml`, `docker-compose.prod.yml`, `docker-compose.deploy.yml` | Variables `RATE_LIMIT_*`. |
| `.env.example`, `.env.prod.example`, `.env.deploy.example` | Variables documentadas para cada entorno. |
| `readme.md` | Enlace a la documentación. |

**Front (`dds_grupo_1_frontend/`):** ver la sección 5.
