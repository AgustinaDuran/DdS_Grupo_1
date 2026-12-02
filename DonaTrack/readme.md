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
