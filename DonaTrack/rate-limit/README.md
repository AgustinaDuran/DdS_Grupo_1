# Rate limiting (Entrega 7)

Módulo compartido que limita las solicitudes entrantes de **Donaciones, Incentivos, Notificaciones y Logística**, para protegerlos de abusos o sobrecarga. No lo usa `servicio-logistica-mock`, que simula a un proveedor externo.

## Estrategia

- **Algoritmo token bucket** ([Bucket4j](https://bucket4j.com/)). Cada cliente tiene un bucket con `limite` fichas, y cada solicitud consume una. El bucket se recarga por completo cada `ventana`. Por defecto son **200 solicitudes cada 5 minutos**.
- **Un único límite por cliente.** El cliente se identifica así:
  - `usr:<sub>` si la solicitud trae un JWT válido de Keycloak. El front llama al backend **desde su servidor Node**, así que, visto desde el backend, todos los usuarios tienen la misma IP. Si se limitara solo por IP, todos compartirían un mismo cupo.
  - `ip:<ip>` si es anónima. La IP es el primer valor de `X-Forwarded-For`, que completan Caddy (en prod) y el servidor del front. Si no viene, se usa la IP de la conexión.
- **Dónde corre:** `RateLimitFilter` es un filtro de Servlet con orden 0, ubicado **después** de Spring Security (orden -100). El usuario ya está autenticado cuando se calcula la clave. Las solicitudes rechazadas con 401/403 no consumen cupo.
- **Memoria:** los buckets se guardan en un cache Caffeine (máx. 100.000 clientes). El bucket de un cliente que no hace solicitudes durante una ventana entera se descarta. Para entonces ya estaría lleno, así que descartarlo no cambia nada.
- **Alcance:** los buckets viven en memoria de cada instancia. Con una réplica por servicio, como en este TP, el límite es exacto. Para escalar horizontalmente habría que pasar a Bucket4j con Redis, para que las réplicas compartan los contadores.

## Respuesta

Toda respuesta que pasa por el filtro lleva los headers estándar del draft IETF *RateLimit header fields* (los mismos que `express-rate-limit` con `standardHeaders: "draft-7"`):

```
RateLimit-Policy: 200;w=300
RateLimit: limit=200, remaining=187, reset=241
```

Al superar el límite, la respuesta es **429 Too Many Requests**, con `Retry-After` (en segundos) y un cuerpo con la misma forma que `ErrorDTO`:

```json
{"status":429,"codigo":"DEMASIADAS_SOLICITUDES","mensaje":"Demasiadas solicitudes. Esperá 241 segundos y volvé a intentar."}
```

El front muestra `mensaje` directamente (ver `src/services/api-client.js`).

## Rutas que no se limitan

| Ruta | Motivo |
|---|---|
| `/actuator/**` | Healthchecks de Docker. Un 429 marcaría el contenedor como *unhealthy* y lo reiniciaría. |
| `/swagger-ui/**`, `/v3/api-docs/**` | Documentación. |
| `/api/incentivos/donantes/*/donaciones` (solo en Incentivos, `rutas-internas`) | Donaciones la llama sin token por cada donación y no reintenta: cortarla perdería puntos de incentivos. |

## Configuración

| Propiedad | Variable de entorno | Default |
|---|---|---|
| `donatrack.rate-limit.enabled` | `RATE_LIMIT_ENABLED` | `true` |
| `donatrack.rate-limit.limite` | `RATE_LIMIT_LIMITE` | `200` |
| `donatrack.rate-limit.ventana` | `RATE_LIMIT_VENTANA` | `5m` |
| `donatrack.rate-limit.confiar-x-forwarded-for` | `RATE_LIMIT_CONFIAR_XFF` | `true` |
| `donatrack.rate-limit.excluir-rutas` | — | actuator y swagger |
| `donatrack.rate-limit.rutas-internas` | — | vacío |

`RATE_LIMIT_CONFIAR_XFF` es `false` en `docker-compose.deploy.yml`. Ahí Logística publica el puerto 8083 sin un proxy delante, y cualquiera podría mandar un `X-Forwarded-For` falso para esquivar el límite.

## Observabilidad

- Cada rechazo deja un log `WARN` con el cliente y la ruta.
- Cada rechazo incrementa el contador de Micrometer `donatrack.ratelimit.rechazos`, con el tag `tipo` = `usuario` | `ip`.

## Cómo probarlo

```bash
# Tests del módulo
mvn -pl rate-limit test

# Demo: bajar el límite en DonaTrack/.env y levantar
#   RATE_LIMIT_LIMITE=5
#   RATE_LIMIT_VENTANA=1m
docker compose up --build

# 5 respuestas 200 y después 429
for i in $(seq 1 8); do curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8080/api/categorias; done
curl -i http://localhost:8080/api/categorias        # ver RateLimit y Retry-After
curl -i http://localhost:8080/actuator/health       # sigue en 200
```
