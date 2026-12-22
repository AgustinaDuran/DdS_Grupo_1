# Trabajo Práctico Anual: DonaTrack
### Grupo 1

## Levantar el proyecto con Docker Compose

### Requisitos

- Instalar Docker Desktop y dejarlo iniciado.
- Contar con Docker Compose v2, incluido en Docker Desktop.
- Abrir una terminal en esta carpeta (`DonaTrack`).

### Preparar la configuración

Copiar el archivo de ejemplo `.env.example` como `.env` y reemplazar los valores de ejemplo por credenciales locales:

```powershell
Copy-Item .env.example .env
```

Editar `.env` para configurar, como mínimo, `KEYCLOAK_ADMIN_PASSWORD` y `KEYCLOAK_REGISTRATION_CLIENT_SECRET`. Mantener `.env` fuera del control de versiones y no compartir credenciales reales.

### Construir e iniciar los servicios

Ejecutar el siguiente comando para construir las imágenes e iniciar los contenedores en primer plano:

```powershell
docker compose up --build
```

Esperar a que MySQL, MongoDB y RabbitMQ estén disponibles y a que los servicios terminen de iniciar. Mantener abierta la terminal para ver los logs; usar `Ctrl+C` para detenerlos. Para iniciar en segundo plano, agregar `-d`:

```powershell
docker compose up --build -d
```

Consultar el estado con `docker compose ps` y los logs con `docker compose logs -f`. Para seguir los logs de un servicio específico, indicar su nombre, por ejemplo `docker compose logs -f servicio-donaciones`.

### Direcciones locales

- Donaciones: `http://localhost:8080`
- Notificaciones: `http://localhost:8081`
- Incentivos: `http://localhost:8082`
- Logística: `http://localhost:8083`
- Keycloak: `http://localhost:8084`
- RabbitMQ Management: `http://localhost:15672` (usuario y contraseña: `donatrack`)

Comprobar el estado de salud de cada servicio Spring en `http://localhost:<puerto>/actuator/health`.

### Detener los servicios

Ejecutar `docker compose down` desde esta carpeta para detener y quitar los contenedores. Evitar `docker compose down -v` salvo que se quiera borrar también el volumen de MongoDB. Tener en cuenta que MySQL no tiene un volumen persistente configurado en este Compose; al quitar su contenedor con `down`, también se pierde su directorio de datos.

## Script de base de datos y datos de prueba

La carpeta `db/datos-prueba/` tiene la estructura de las bases y un conjunto de datos de ejemplo:

- `estructura-y-datos.sql`: crea las bases `donaciones`, `incentivos` y `notificaciones`, todas sus tablas (las mismas que generan las entidades JPA) y las carga con datos de prueba. Incluye catálogo, donantes, entidades beneficiarias con necesidades, donaciones en cada estado del ciclo de vida con su historial, insignias, rankings y notificaciones.
- `logistica-datos.js`: carga la base MongoDB de Logística con las entregas de esas donaciones y la flota de camiones, uno de ellos con una ruta en curso.

`docker-compose.yml` ejecuta ambos scripts solo, la primera vez que se crea cada base. Para volver a los datos de prueba desde cero, ejecutar `docker compose down -v` y levantar de nuevo. Esto borra todo lo cargado, también el volumen de MongoDB. Los compose de producción y de despliegue no los montan.

Para cargarlos a mano sobre un MySQL 8 y un MongoDB vacíos:

```bash
mysql -u root -p < db/datos-prueba/estructura-y-datos.sql
mongosh < db/datos-prueba/logistica-datos.js
```

Los correos de prueba usan el dominio reservado `example.com`.

### Cuentas de prueba

`docker-compose.yml` también importa en Keycloak una cuenta por cada donante y cada entidad de los datos de prueba, más un administrador. Las cuentas están definidas en `db/datos-prueba/keycloak/donatrack-users-0.json`. Todas usan la contraseña `DonaTrack2026`:

| Usuario | Rol | Qué ve en el front |
| --- | --- | --- |
| `admin` | ADMIN | Panel de administración: donaciones pendientes con su ranking, logística, rankings y notificaciones |
| `ana.garcia` | DONANTE | 5 donaciones en distintos estados, 3 insignias |
| `martin.lopez` | DONANTE | Una entrega fallida y una donación en depósito |
| `supermercadosdelsur` | DONANTE | Donante jurídico con donaciones entregadas y una vencida |
| `comedor.lospibitos` | ENTIDAD | Comedor Los Pibitos |
| `escuela12` | ENTIDAD | Escuela Rural N° 12, con una entrega en camino |
| `aprenderjuntos` | ENTIDAD | Asociación Civil Aprender Juntos |

La imagen de Keycloak solo trae el realm. Las cuentas se montan desde el compose de desarrollo, así que no existen en producción ni en el despliegue.

## Observabilidad: métricas, logs y trazas

Definir `GRAFANA_ADMIN_PASSWORD` en `.env` y levantar el sistema junto con el monitoreo:

```bash
docker compose -f docker-compose.yml -f docker-compose.observabilidad.yml up -d --build
```

- Grafana: `http://localhost:3001` (usuario `admin`). Los dashboards están en la carpeta **DonaTrack**.
- Prometheus: `http://localhost:9090` (ver `/targets`).
- Alloy: `http://localhost:12345` (estado del pipeline de logs).

Cada señal llega a Grafana por su propio camino:

| Señal | Cómo se recolecta | Dónde se ve |
|---|---|---|
| Métricas | Prometheus lee `/actuator/prometheus` de cada servicio | Dashboard *DonaTrack — Visión general* |
| Logs | Los servicios escriben por consola; Grafana Alloy los lee de Docker y los envía a Loki | Dashboard *DonaTrack — Logs* |
| Trazas | Los servicios exportan spans por OTLP a Tempo (sólo con el archivo de observabilidad) | *Explore → Tempo*, o el link del `traceId` en cada log |

En el dashboard *DonaTrack — Logs*, cargar un id en la variable **Id de donación** para ver toda la historia de esa donación en Donaciones y en Logística. Los mails y teléfonos aparecen enmascarados (`a***@mail.com`).

**Autorestart:** cada servicio tiene un healthcheck y `restart: unless-stopped`. El contenedor `autoheal` reinicia los que quedan `unhealthy` (vivos pero sin responder). Para probarlo, congelar el proceso Java de un servicio con `docker exec api-incentivos sh -c "kill -STOP 1"`: el contenedor sigue corriendo pero deja de responder, el healthcheck falla 5 veces seguidas (unos 75 segundos) y autoheal lo reinicia. Seguirlo con `docker ps` o en los logs de `donatrack-autoheal`.

## Consultar Logística con GraphQL

Enviar consultas `POST` a `http://localhost:8083/graphql` con un token JWT que incluya el rol `ADMIN`. Usar el filtro opcional por estado, donación o patente y seleccionar únicamente los campos necesarios:

```graphql
query EntregasPendientes($filtro: FiltroEntregaInput) {
  entregas(filtro: $filtro) {
    id
    donacionId
    estado
  }
}
```

Enviar las variables `{"filtro":{"estado":"PENDIENTE"}}` en la solicitud GraphQL. Consultar también `entrega(id: ID!)`, `camiones` y `rutasActivas`. Mantener las operaciones de escritura y el callback del optimizador en los endpoints REST existentes.

## Despliegue

Para levantar el sistema completo en una VM (backend, Keycloak, frontend y monitoreo), ver [docs/despliegue.md](docs/despliegue.md).
