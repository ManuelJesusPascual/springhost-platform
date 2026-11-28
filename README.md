**English** | [Español](README.es.md)

# SpringHost

[![CI](https://github.com/ManuelJesusPascual/springhost-platform/actions/workflows/ci.yml/badge.svg)](https://github.com/ManuelJesusPascual/springhost-platform/actions/workflows/ci.yml)

A self-hosted mini PaaS for Spring Boot. Send a Git URL to a REST API and SpringHost clones the
repository, builds a Docker image, starts the container and publishes it at
`http://<subdomain>.localhost` behind an Nginx reverse proxy.

> [!WARNING]
> **Local and demo use only.** The API container mounts the host's Docker socket
> (`/var/run/docker.sock`) so it can build and run containers. Access to that socket is
> equivalent to **root on the host**, and every registered user can build and run arbitrary code
> from any public repository. Do not expose this stack to the internet or to untrusted users
> without real isolation (a dedicated VM, rootless Docker or a sandboxed builder, resource quotas,
> TLS and rate limiting). By default every port is bound to `127.0.0.1`.

## Why

I wanted to understand what platforms like Heroku or Render do behind a `git push`: detect the
build tool and Java version, build an image, route a hostname to a container and manage its
lifecycle. The project goes through that whole path with a small, readable codebase: a Spring
Boot API for users and state, and a few bash scripts that drive Docker and Nginx.

## Features

- Register and log in with email and password (BCrypt), stateless JWT authentication.
- Deploy any public Maven or Gradle Spring Boot repository by URL, branch and subdomain.
- Asynchronous deployments: the API answers `202 Accepted` at once and the app moves from
  `DEPLOYING` to `RUNNING` or `FAILED`.
- Start, stop, restart and delete apps. Deleting removes the container, the image, the cloned
  code and the Nginx vhost, and frees the subdomain.
- Java version detection from `pom.xml` / `build.gradle`, with a generated multi-stage Dockerfile
  when the repository has none.
- Each user only sees their own apps. Another user's app returns `404`, so its existence is not revealed.
- Errors as RFC 9457 problem details (`application/problem+json`).

## Architecture

```mermaid
flowchart LR
    client[Client / curl] -->|REST + JWT| api[SpringHost API<br/>Spring Boot :8090]
    api -->|JPA + Flyway| db[(PostgreSQL)]
    api -->|ProcessBuilder| scripts[deploy.sh / manage.sh]
    scripts -->|git clone| repo[(Public Git repo)]
    scripts -->|docker build / run<br/>via docker.sock| apps[App containers]
    scripts -->|write vhost + reload| nginx[Nginx proxy :80]
    browser[Browser] -->|"*.localhost"| nginx --> apps
```

1. `POST /api/apps` validates the input, saves the app as `DEPLOYING` and returns `202`.
2. A background thread runs `deployment/deploy.sh` with the arguments as a list (never a shell
   string). The script clones the branch, detects Maven or Gradle and the Java version, builds the
   image and starts the container on the `springhost-network` Docker network.
3. The script writes `docker/nginx/sites-enabled/<subdomain>.conf` from a template and reloads
   Nginx. Nginx resolves the container name per request, so it still starts if a container is gone.
4. The API stores `RUNNING` or `FAILED` depending on the script's exit code.

## Tech stack

| Area | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 4.2 (Web MVC, Security, Data JPA, Validation) |
| Database | PostgreSQL 16, Flyway migrations, Hibernate schema validation |
| Auth | JWT (jjwt 0.13, HS256), BCrypt |
| Infrastructure | Docker, Docker Compose, Nginx, bash |
| Tests | JUnit 5, Mockito, AssertJ, MockMvc, Testcontainers |
| CI | GitHub Actions (Maven verify + shellcheck), Dependabot |

## Getting started

Requirements: Docker with Docker Compose v2, on Linux, macOS or Windows (Docker Desktop).
`*.localhost` names resolve to `127.0.0.1` in modern browsers and in `curl`.

```bash
cp docker/.env.example docker/.env
# Edit docker/.env: set POSTGRES_PASSWORD and a JWT_SECRET of at least 32 characters,
# for example the output of: openssl rand -base64 48
docker compose -f docker/docker-compose.yml up -d --build
```

This starts PostgreSQL, the API on `http://localhost:8090`, Nginx on port 80 and a sample app at
<http://demo.localhost>. The stack refuses to start if `JWT_SECRET` or `POSTGRES_PASSWORD` is missing.

To stop it: `docker compose -f docker/docker-compose.yml down`. Delete deployed apps through the
API first, because their containers are attached to the stack's network.

### Running the API outside Docker

```bash
docker compose -f docker/docker-compose.yml up -d postgres nginx
cd backend/api
cp .env.example .env    # set DB_PASSWORD (same as POSTGRES_PASSWORD) and JWT_SECRET
./mvnw spring-boot:run
```

The deployment scripts need `bash`, `git`, `jq`, `curl` and GNU `grep` on the host.

## Usage

```bash
# Register (or POST /api/auth/login with email and password)
TOKEN=$(curl -s -X POST localhost:8090/api/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"email":"ana@example.com","password":"password123","confirmPassword":"password123"}' \
  | jq -r .token)

# Deploy Spring PetClinic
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

The first build takes a few minutes. Poll the app until it is `RUNNING`, then open
<http://petclinic.localhost>:

```bash
curl -s localhost:8090/api/apps/<id> -H "Authorization: Bearer $TOKEN"
```

Validation errors list the failing fields:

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

All `/api/apps` endpoints need `Authorization: Bearer <token>`.

| Method | Path | Description | Success |
|---|---|---|---|
| `POST` | `/api/auth/register` | Create an account, returns a JWT | `200` |
| `POST` | `/api/auth/login` | Log in, returns a JWT | `200` |
| `GET` | `/api/apps` | List your apps | `200` |
| `POST` | `/api/apps` | Deploy an app (asynchronous) | `202` |
| `GET` | `/api/apps/{id}` | Get one app and its status | `200` |
| `POST` | `/api/apps/{id}/start` | Start the container | `200` |
| `POST` | `/api/apps/{id}/stop` | Stop the container | `200` |
| `POST` | `/api/apps/{id}/restart` | Restart the container | `200` |
| `DELETE` | `/api/apps/{id}` | Delete the app and everything it created | `204` |

Errors: `400` invalid input, `401` missing or invalid token or wrong credentials, `404` unknown app
(or owned by another user), `409` email or subdomain already taken, or action on an app that is
still `DEPLOYING`, `500` script failure.

### App status

```mermaid
stateDiagram-v2
    [*] --> DEPLOYING: POST /api/apps
    DEPLOYING --> RUNNING: deploy.sh exit 0
    DEPLOYING --> FAILED: deploy.sh error
    RUNNING --> STOPPED: stop
    STOPPED --> RUNNING: start
    RUNNING --> RUNNING: restart
    RUNNING --> [*]: delete
    STOPPED --> [*]: delete
    FAILED --> [*]: delete
```

## Security decisions

- **Secrets come from the environment.** There are no default values for `JWT_SECRET` or the
  database password, and a JWT secret shorter than 256 bits stops the application at startup.
- **Input reaches shell scripts, so it is validated twice.** The request DTO only accepts plain
  `https://` URLs (no credentials, query strings or shell characters), branch names that cannot
  start with `-` or contain `..`, and DNS-label subdomains. `deploy.sh` and `manage.sh` repeat the
  checks, `git clone` gets `--` before the URL, and `jq` receives values with `--arg`.
- **No shell string concatenation.** `ProcessBuilder` gets the command as a list of arguments.
- **No information leaks.** Same error for unknown email and wrong password, `404` for other
  users' apps, and no stack traces in responses.
- **Ports bound to localhost.** PostgreSQL, the API and Nginx listen on `127.0.0.1` only.

## Tests

```bash
cd backend/api
./mvnw verify
```

- Unit tests for `JwtUtil`, `AuthService` and `AppService` (Mockito).
- A parameterized test of the injection guards in `DeployRequest`.
- An integration test against a real PostgreSQL started by Testcontainers, covering Flyway
  migrations, security, validation, ownership and error responses. `DeploymentService` is mocked,
  so the tests do not clone or build anything. Docker must be running.

GitHub Actions runs the same build on every push and pull request, plus `shellcheck` on the scripts.

## Project structure

```
backend/api/          Spring Boot REST API (controllers, services, JPA, security, Flyway)
deployment/           deploy.sh, manage.sh, sync-registry.sh and templates (Dockerfile, Nginx vhost)
docker/               docker-compose.yml, Nginx configuration and generated vhosts
apps/demoapp/         Sample Spring Boot app served at demo.localhost
apps/deployed/        Repositories cloned at runtime (git-ignored)
```

## Known limitations

- Builds run on the host's Docker daemon, with no CPU, memory or build-time limits per user.
- Only public HTTPS repositories. No private repositories, SSH keys or webhooks.
- No TLS: apps are served over plain HTTP on `*.localhost`.
- Build logs go to the API log only, and there is no endpoint to read them.
- If the API restarts during a build, that app stays in `DEPLOYING`.
- Gradle projects need their own Dockerfile. The generated one only supports Maven.

## License

[MIT](LICENSE) © Manuel Jesús Pascual
