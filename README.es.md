[English](README.md) | **Español**

# SpringHost

[![CI](https://github.com/ManuelJesusPascual/springhost-platform/actions/workflows/ci.yml/badge.svg)](https://github.com/ManuelJesusPascual/springhost-platform/actions/workflows/ci.yml)

Un mini PaaS autoalojado para Spring Boot. Envías una URL de Git a una API REST y SpringHost clona
el repositorio, construye una imagen Docker, arranca el contenedor y lo publica en
`http://<subdominio>.localhost` detrás de un proxy inverso Nginx.

> [!WARNING]
> **Solo para uso local y demostración.** El contenedor de la API monta el socket de Docker del
> host (`/var/run/docker.sock`) para poder construir y arrancar contenedores. Tener acceso a ese
> socket equivale a ser **root en el host**, y cualquier usuario registrado puede construir y
> ejecutar código arbitrario de cualquier repositorio público. No expongas este stack a internet ni
> a usuarios no confiables sin un aislamiento real (una VM dedicada, Docker rootless o un builder
> aislado, cuotas de recursos, TLS y limitación de peticiones). Por defecto todos los puertos
> escuchan solo en `127.0.0.1`.

## Por qué

Quería entender qué hacen plataformas como Heroku o Render detrás de un `git push`: detectar la
herramienta de build y la versión de Java, construir una imagen, enrutar un nombre de host a un
contenedor y gestionar su ciclo de vida. El proyecto recorre todo ese camino con un código pequeño
y legible: una API Spring Boot para los usuarios y el estado, y unos pocos scripts bash que manejan
Docker y Nginx.

## Funcionalidades

- Registro e inicio de sesión con email y contraseña (BCrypt), autenticación JWT sin estado.
- Despliegue de cualquier repositorio público Spring Boot con Maven o Gradle, indicando URL, rama y subdominio.
- Despliegues asíncronos: la API responde `202 Accepted` al momento y la app pasa de `DEPLOYING` a
  `RUNNING` o `FAILED`.
- Arrancar, parar, reiniciar y borrar apps. Al borrar se eliminan el contenedor, la imagen, el
  código clonado y el vhost de Nginx, y el subdominio queda libre.
- Detección de la versión de Java desde `pom.xml` / `build.gradle`, con un Dockerfile multi-stage
  generado si el repositorio no trae uno.
- Cada usuario solo ve sus apps. La app de otro usuario devuelve `404`, así no se revela que existe.
- Errores como problem details RFC 9457 (`application/problem+json`).

## Arquitectura

```mermaid
flowchart LR
    client[Cliente / curl] -->|REST + JWT| api[API SpringHost<br/>Spring Boot :8090]
    api -->|JPA + Flyway| db[(PostgreSQL)]
    api -->|ProcessBuilder| scripts[deploy.sh / manage.sh]
    scripts -->|git clone| repo[(Repo Git público)]
    scripts -->|docker build / run<br/>vía docker.sock| apps[Contenedores de apps]
    scripts -->|escribe vhost + reload| nginx[Proxy Nginx :80]
    browser[Navegador] -->|"*.localhost"| nginx --> apps
```

1. `POST /api/apps` valida la entrada, guarda la app como `DEPLOYING` y devuelve `202`.
2. Un hilo en segundo plano ejecuta `deployment/deploy.sh` con los argumentos como lista (nunca
   como cadena de shell). El script clona la rama, detecta Maven o Gradle y la versión de Java,
   construye la imagen y arranca el contenedor en la red Docker `springhost-network`.
3. El script escribe `docker/nginx/sites-enabled/<subdominio>.conf` a partir de una plantilla y
   recarga Nginx. Nginx resuelve el nombre del contenedor en cada petición, así que arranca aunque
   falte algún contenedor.
4. La API guarda `RUNNING` o `FAILED` según el código de salida del script.

## Stack

| Área | Tecnología |
|---|---|
| Lenguaje | Java 21 |
| Framework | Spring Boot 4.2 (Web MVC, Security, Data JPA, Validation) |
| Base de datos | PostgreSQL 16, migraciones Flyway, validación del esquema con Hibernate |
| Autenticación | JWT (jjwt 0.13, HS256), BCrypt |
| Infraestructura | Docker, Docker Compose, Nginx, bash |
| Tests | JUnit 5, Mockito, AssertJ, MockMvc, Testcontainers |
| CI | GitHub Actions (Maven verify + shellcheck), Dependabot |

## Puesta en marcha

Requisitos: Docker con Docker Compose v2, en Linux, macOS o Windows (Docker Desktop).
Los nombres `*.localhost` resuelven a `127.0.0.1` en los navegadores modernos y en `curl`.

```bash
cp docker/.env.example docker/.env
# Edita docker/.env: pon POSTGRES_PASSWORD y un JWT_SECRET de al menos 32 caracteres,
# por ejemplo la salida de: openssl rand -base64 48
docker compose -f docker/docker-compose.yml up -d --build
```

Esto levanta PostgreSQL, la API en `http://localhost:8090`, Nginx en el puerto 80 y una app de
ejemplo en <http://demo.localhost>. El stack no arranca si falta `JWT_SECRET` o `POSTGRES_PASSWORD`.

Para pararlo: `docker compose -f docker/docker-compose.yml down`. Borra antes las apps desplegadas
desde la API, porque sus contenedores están conectados a la red del stack.

### Ejecutar la API fuera de Docker

```bash
docker compose -f docker/docker-compose.yml up -d postgres nginx
cd backend/api
cp .env.example .env    # pon DB_PASSWORD (igual que POSTGRES_PASSWORD) y JWT_SECRET
./mvnw spring-boot:run
```

Los scripts de despliegue necesitan `bash`, `git`, `jq`, `curl` y `grep` de GNU en el host.

## Uso

```bash
# Registro (o POST /api/auth/login con email y contraseña)
TOKEN=$(curl -s -X POST localhost:8090/api/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"email":"ana@example.com","password":"password123","confirmPassword":"password123"}' \
  | jq -r .token)

# Desplegar Spring PetClinic
curl -s -X POST localhost:8090/api/apps \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"gitUrl":"https://github.com/spring-projects/spring-petclinic","branch":"main","subdomain":"petclinic"}'
```

```json
{
  "id": "870cd7b3-b420-47d9-b29d-297f40b31a33",
  "subdomain": "petclinic",
  "gitUrl": "https://github.com/spring-projects/spring-petclinic",
  "branch": "main",
  "status": "DEPLOYING",
  "deployedAt": "2026-11-27T21:56:12.767331"
}
```

El primer build tarda unos minutos. Consulta la app hasta que esté en `RUNNING` y abre
<http://petclinic.localhost>:

```bash
curl -s localhost:8090/api/apps/<id> -H "Authorization: Bearer $TOKEN"
```

Los errores de validación indican qué campos fallan:

```bash
curl -s -X POST localhost:8090/api/apps \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"gitUrl":"http://example.com/repo","branch":"--upload-pack=x","subdomain":"../etc"}'
```

```json
{
  "title": "Bad Request",
  "status": 400,
  "detail": "Validation failed",
  "errors": {
    "gitUrl": "must be an https:// Git repository URL without credentials or query parameters",
    "branch": "must be a valid branch name",
    "subdomain": "must be a DNS label: lowercase letters, digits and hyphens (max 63)"
  }
}
```

### Endpoints

Todos los endpoints de `/api/apps` necesitan `Authorization: Bearer <token>`.

| Método | Ruta | Descripción | Éxito |
|---|---|---|---|
| `POST` | `/api/auth/register` | Crea una cuenta y devuelve un JWT | `200` |
| `POST` | `/api/auth/login` | Inicia sesión y devuelve un JWT | `200` |
| `GET` | `/api/apps` | Lista tus apps | `200` |
| `POST` | `/api/apps` | Despliega una app (asíncrono) | `202` |
| `GET` | `/api/apps/{id}` | Devuelve una app y su estado | `200` |
| `POST` | `/api/apps/{id}/start` | Arranca el contenedor | `200` |
| `POST` | `/api/apps/{id}/stop` | Para el contenedor | `200` |
| `POST` | `/api/apps/{id}/restart` | Reinicia el contenedor | `200` |
| `DELETE` | `/api/apps/{id}` | Borra la app y todo lo que creó | `204` |

Errores: `400` entrada no válida, `401` token ausente o no válido o credenciales incorrectas, `404`
app desconocida (o de otro usuario), `409` email o subdominio ya en uso, o acción sobre una app que
sigue en `DEPLOYING`, `500` fallo de un script.

### Estados de una app

```mermaid
stateDiagram-v2
    [*] --> DEPLOYING: POST /api/apps
    DEPLOYING --> RUNNING: deploy.sh sale con 0
    DEPLOYING --> FAILED: error en deploy.sh
    RUNNING --> STOPPED: stop
    STOPPED --> RUNNING: start
    RUNNING --> RUNNING: restart
    RUNNING --> [*]: delete
    STOPPED --> [*]: delete
    FAILED --> [*]: delete
```

## Decisiones de seguridad

- **Los secretos vienen del entorno.** No hay valores por defecto para `JWT_SECRET` ni para la
  contraseña de la base de datos, y un secreto JWT de menos de 256 bits detiene la aplicación al arrancar.
- **La entrada llega a scripts de shell, así que se valida dos veces.** El DTO solo acepta URLs
  `https://` simples (sin credenciales, query strings ni caracteres de shell), ramas que no empiecen
  por `-` ni contengan `..`, y subdominios que sean etiquetas DNS. `deploy.sh` y `manage.sh` repiten
  las comprobaciones, `git clone` recibe `--` antes de la URL y `jq` recibe los valores con `--arg`.
- **Sin concatenar cadenas de shell.** `ProcessBuilder` recibe el comando como lista de argumentos.
- **Sin fugas de información.** El mismo error para email desconocido y contraseña incorrecta,
  `404` para las apps de otros usuarios y ningún stack trace en las respuestas.
- **Puertos ligados a localhost.** PostgreSQL, la API y Nginx escuchan solo en `127.0.0.1`.

## Tests

```bash
cd backend/api
./mvnw verify
```

- Tests unitarios de `JwtUtil`, `AuthService` y `AppService` (Mockito).
- Un test parametrizado de las protecciones contra inyección de `DeployRequest`.
- Un test de integración contra un PostgreSQL real levantado con Testcontainers, que cubre las
  migraciones Flyway, la seguridad, la validación, la propiedad de las apps y las respuestas de
  error. `DeploymentService` está simulado, así que los tests no clonan ni construyen nada. Docker
  tiene que estar en marcha.

GitHub Actions ejecuta el mismo build en cada push y pull request, además de `shellcheck` sobre los scripts.

## Estructura del proyecto

```
backend/api/          API REST Spring Boot (controladores, servicios, JPA, seguridad, Flyway)
deployment/           deploy.sh, manage.sh, sync-registry.sh y plantillas (Dockerfile, vhost Nginx)
docker/               docker-compose.yml, configuración de Nginx y vhosts generados
apps/demoapp/         App Spring Boot de ejemplo servida en demo.localhost
apps/deployed/        Repositorios clonados en ejecución (ignorados por git)
```

## Limitaciones conocidas

- Los builds se ejecutan en el daemon Docker del host, sin límites de CPU, memoria ni tiempo por usuario.
- Solo repositorios públicos HTTPS. Sin repositorios privados, claves SSH ni webhooks.
- Sin TLS: las apps se sirven por HTTP en `*.localhost`.
- Los logs del build solo van al log de la API y no hay un endpoint para leerlos.
- Si la API se reinicia durante un build, esa app se queda en `DEPLOYING`.
- Los proyectos Gradle necesitan su propio Dockerfile. El generado solo soporta Maven.

## Licencia

[MIT](LICENSE) © Manuel Jesús Pascual
