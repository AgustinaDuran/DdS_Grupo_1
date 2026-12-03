# Despliegue de DonaTrack en una VM

Cómo levantar el sistema completo en un servidor: backend (5 servicios), Keycloak, frontend y,
opcionalmente, monitoreo (Grafana, Prometheus, Loki, Tempo). Todo corre con Docker Compose en una
sola VM, detrás de Caddy, que saca solo los certificados HTTPS.

## Cómo queda

| URL | Qué atiende |
|---|---|
| `https://app.<DOMAIN>` | Frontend |
| `https://auth.<DOMAIN>` | Keycloak (login; consola en `/admin`) |
| `https://<DOMAIN>` | APIs (Caddy enruta por path a cada servicio) |
| `https://grafana.<DOMAIN>` | Grafana (sólo si se levanta el monitoreo) |

Sólo se exponen los puertos 80 y 443. Las bases, RabbitMQ, los servicios y Prometheus quedan en la
red interna de Docker. El frontend llama a las APIs por esa red; el navegador nunca habla directo con
los servicios.

Las imágenes se construyen **en tu máquina** y se suben a Docker Hub. El servidor no necesita el
código: sólo baja las imágenes y usa los archivos de configuración.


## 1. Construir y subir las imágenes (en tu máquina)


| Variable | Para qué |
|---|---|
| `DOCKERHUB_USER` | Usuario de Docker Hub: arma el nombre de las imágenes (`<usuario>/donatrack-*`). |
| `FRONTEND_PATH` | Ruta al repo del frontend. Por defecto `../../dds_grupo_1_frontend`. |
| `DOMAIN`, `SESSION_SECRET`, `KEYCLOAK_ADMIN_USERNAME`, `KEYCLOAK_ADMIN_PASSWORD`, `KEYCLOAK_REGISTRATION_CLIENT_SECRET` | El compose las exige para poder leerse. Para construir alcanza con cualquier valor. |

Después(hay que ver si lo pueden hacer):

```bash
docker login
docker compose -f docker-compose.prod.yml --env-file .env build
docker compose -f docker-compose.prod.yml push
```

Se suben 7 imágenes: `donaciones`, `notificaciones`, `incentivos`, `logistica`, `logistica-mock`,
`keycloak` y `frontend`. **Verificar que el `push` termine sin errores**: si falla a mitad, el
servidor sigue bajando las versiones viejas.

## 2. Preparar el servidor

Copiar los archivos de configuración (desde `DonaTrack`, en tu máquina):

```bash
ssh <usuario>@<IP> "mkdir -p ~/donatrack" 
scp -r docker-compose.prod.yml Caddyfile db .env.prod.example <usuario>@<IP>:~/donatrack/

# Sólo si se va a levantar el monitoreo:
scp -r docker-compose.observabilidad.yml docker-compose.observabilidad.prod.yml observabilidad <usuario>@<IP>:~/donatrack/
```

el usuario y la ip, las pase por discord.
`db/` tiene el script que crea las bases y los usuarios de MySQL: sin él, los servicios no pueden
conectarse.


| Variable | Valor |
|---|---|
| `DOCKERHUB_USER` | El mismo usuario de Docker Hub del paso 1. |
| `DOMAIN` | Ej: `20-30-40-50.sslip.io`. |
| `PUBLIC_URL` | `https://<DOMAIN>`, sin `/` al final. |
| `MYSQL_ROOT_PASSWORD`, `RABBITMQ_USER`, `RABBITMQ_PASSWORD`, `MONGO_USER`, `MONGO_PASSWORD` | Credenciales de la infraestructura. **Todas obligatorias**: sin `MYSQL_ROOT_PASSWORD`, MySQL no arranca y no levanta nada. |
| `KEYCLOAK_ADMIN_USERNAME`, `KEYCLOAK_ADMIN_PASSWORD` | Usuario de la consola de Keycloak. Queda pública en internet: usar una contraseña fuerte. |
| `KEYCLOAK_REGISTRATION_CLIENT_SECRET` | Secreto largo. El compose se lo pasa a Keycloak, a Donaciones y al front. |
| `SESSION_SECRET` | Secreto largo para la cookie de sesión del front. |
| `GRAFANA_ADMIN_USER`, `GRAFANA_ADMIN_PASSWORD` | Sólo con monitoreo. También queda pública: contraseña fuerte. |
| `BREVO_*` | Opcional: envío de mails. |
| `GOOGLE_*`, `GITHUB_*`, `SOCIAL_LOGIN_PROVIDERS` | Opcional: social login (ver más abajo). |

Para generar contraseñas y secretos: `openssl rand -hex 32`. Evitar los caracteres `@ : / ? #` en las
contraseñas de MySQL, RabbitMQ y Mongo, porque van dentro de URIs de conexión.

## 3. Levantar

Sin monitoreo:

```bash
docker compose -f docker-compose.prod.yml pull
docker compose -f docker-compose.prod.yml up -d --no-build
```

Con monitoreo, siempre con los tres archivos:

```bash

docker compose -f docker-compose.prod.yml -f docker-compose.observabilidad.yml -f docker-compose.observabilidad.prod.yml pull
docker compose -f docker-compose.prod.yml -f docker-compose.observabilidad.yml -f docker-compose.observabilidad.prod.yml up -d --no-build
```

> Si una vez se levantó con monitoreo, seguir usando siempre los tres archivos. Un `up` sólo con
> `docker-compose.prod.yml` recrea los servicios sin la configuración de trazas.

## 4. Verificar

```bash
docker compose -f docker-compose.prod.yml ps
```

Los servicios Java tardan 1 o 2 minutos en pasar de `health: starting` a `healthy`. Cuando estén
todos `healthy` (Keycloak, el front y Caddy no tienen healthcheck: alcanza con que estén `Up`):

- `https://app.<DOMAIN>` → pantalla de inicio del front.
- `https://auth.<DOMAIN>/admin` → consola de Keycloak.
- `https://grafana.<DOMAIN>` → Grafana, con los dashboards ya cargados.

## Actualizar a una versión nueva

En tu máquina, repetir el paso 1 (`build` + `push`). En el servidor:

```bash
cd ~/donatrack
docker compose -f docker-compose.prod.yml pull     # (o "dc pull" con monitoreo)
docker compose -f docker-compose.prod.yml up -d --no-build
```

Compose recrea sólo los contenedores cuya imagen cambió. Los datos (MySQL, Mongo, Keycloak, fotos
subidas, Grafana) están en volúmenes y no se pierden.

Si cambió algún archivo de configuración (compose, `Caddyfile`, `observabilidad/`), volver a copiarlo
con `scp` antes del `up`. Para que Caddy tome un `Caddyfile` nuevo: `docker restart donatrack-caddy`.

## Comandos útiles

```bash
docker compose -f docker-compose.prod.yml ps                  # estado de cada contenedor
docker logs -f api-donaciones                                  # logs de un servicio
docker logs donatrack-caddy --tail 30                          # errores de certificados HTTPS
docker stats --no-stream                                       # memoria y CPU por contenedor
docker compose -f docker-compose.prod.yml stop                 # pausar todo (conserva los datos)
docker compose -f docker-compose.prod.yml down                 # borrar contenedores (conserva los volúmenes)
```

`down -v` **borra también los volúmenes**: se pierden todas las bases, los usuarios de Keycloak y las
fotos.

## Social login (opcional) (no se si esta hecho)

1. En la consola del proveedor (Google o GitHub), registrar como redirect URI:
   `https://auth.<DOMAIN>/realms/donatrack/broker/google/endpoint` (o `/github/endpoint`).
2. En el `.env`: `GOOGLE_LOGIN_ENABLED=true`, `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` y
   `SOCIAL_LOGIN_PROVIDERS=google` (o `google,github`).
3. Estos valores se leen sólo en el primer arranque de Keycloak (ver abajo).

## Problemas frecuentes

**Keycloak ignora un cambio en el `.env`.** Keycloak lee la configuración del realm (URL del front,
`KEYCLOAK_REGISTRATION_CLIENT_SECRET`, social login) **sólo la primera vez** que arranca; después
queda guardada en el volumen. Si se cambia `DOMAIN` o alguno de esos valores, el login falla (por
ejemplo, con *Invalid redirect uri*). Hay dos salidas: cambiar el valor a mano en la consola de
Keycloak, o borrar el volumen, lo que también borra los usuarios creados:

```bash
docker compose -f docker-compose.prod.yml down
docker volume rm donatrack_keycloak-data
docker compose -f docker-compose.prod.yml up -d --no-build
```

(El prefijo `donatrack_` de los volúmenes es el nombre de la carpeta donde está el compose.)

**El sitio no carga o da error de certificado.** Casi siempre son los puertos 80/443 cerrados en
Azure, o un `DOMAIN` que no apunta a la VM. `docker logs donatrack-caddy --tail 30` muestra si Let's
Encrypt no pudo validar el dominio. Después de abrir los puertos: `docker restart donatrack-caddy`.

**`container donatrack-db is unhealthy` y no levanta nada.** Falta `MYSQL_ROOT_PASSWORD` en el `.env`
(el `up` lo avisa con un `WARN` al principio), o falta la carpeta `db/`. Corregir y volver a hacer
`up -d --no-build`. Si MySQL ya se había inicializado mal, borrar su volumen
(`docker volume rm donatrack_mysql-data`) y volver a levantar.

**Los servicios Java se reinician solos cada pocos minutos.** El contenedor `autoheal` reinicia todo
contenedor que Docker marca como `unhealthy`. Para ver por qué falla el healthcheck:

```bash
docker inspect --format '{{range .State.Health.Log}}{{.ExitCode}} {{.Output}}{{"\n"}}{{end}}' api-incentivos
docker exec api-incentivos wget -S -O - http://localhost:8082/actuator/health
```

El código de salida es el de `wget`: `4` es que el servicio todavía no escucha (normal mientras
arranca) y `8` es que respondió con un error HTTP. La causa más común de un `8` son **imágenes
viejas** en el servidor (un `pull` hecho antes de que terminara el `push`): comparar los IDs de
`docker images | grep donatrack` con los de tu máquina y repetir `push` y `pull`. Si el health
responde `DOWN`, el JSON indica qué componente falla.

Para cortar el ciclo de reinicios mientras se investiga: `docker stop logistica-autoheal` (el próximo
`up` lo vuelve a levantar).
