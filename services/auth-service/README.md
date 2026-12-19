# CircleUp Auth Service (`auth-service`)

Foundational authentication and JWT security service for CircleUp (`server.port=8081`), using Java 21, Spring Boot `4.2.0`, Spring Security, Spring Data JPA, PostgreSQL (shared Render database, `auth` schema), and Flyway.

---

## Swagger UI & OpenAPI Documentation

When running locally on port `8081`:

* **Swagger UI:** `http://localhost:8081/swagger-ui/index.html` (or `http://localhost:8081/swagger-ui.html`)
* **OpenAPI JSON:** `http://localhost:8081/v3/api-docs`

---

## API Endpoints

| Method & Path | Auth | Description |
| :--- | :--- | :--- |
| `POST /api/auth/register` | Public | Registers a new member (`ROLE_USER`), hashes password with BCrypt, returns `201 Created` with `AuthResponse`, and sets the `HttpOnly` refresh cookie. Errors: `400`, `409`, `429`, `503`. |
| `POST /api/auth/login` | Public | Authenticates an existing member, returns `200 OK` with `AuthResponse`, and sets the `HttpOnly` refresh cookie. Errors: `400`, `401`, `403`, `429`, `503`. |
| `POST /api/auth/refresh` | Refresh Cookie | Validates and atomically rotates the `HttpOnly` refresh cookie in Redis (with family-wide reuse detection), reloads current user role/status from PostgreSQL, and returns `200 OK` with a fresh `AuthResponse`. Enforces `Origin`/`Referer` allowlist. Errors: `401`, `403`, `429`, `503`. |
| `POST /api/auth/logout` | Refresh Cookie (optional) | Revokes the session family in Redis (when present), clears the `HttpOnly` refresh cookie (`Max-Age=0`), and returns `204 No Content`. Idempotent. Errors: `403`, `503`. |
| `GET /api/auth/me` | Bearer JWT | Returns `200 OK` with the authenticated user's `id` and `roles` extracted from the verified JWT. Errors: `401`. |
| `GET /actuator/health` | Public | Health/liveness/readiness probe. |

### Example Requests

**Register (`POST /api/auth/register`):**
```json
{
  "email": "member@example.com",
  "password": "ChangeThisPassword123!"
}
```

**Login (`POST /api/auth/login`):**
```json
{
  "email": "member@example.com",
  "password": "ChangeThisPassword123!"
}
```

### Using Bearer JWT in Swagger UI

1. Open `http://localhost:8081/swagger-ui/index.html`.
2. Expand `POST /api/auth/register` (or `POST /api/auth/login`), click **Try it out**, submit a valid request, and copy the `accessToken` string from the response.
3. Click **Authorize** at the top right of Swagger UI, paste only the raw `accessToken` (without typing `Bearer `), and confirm **Authorize**.
4. Expand `GET /api/auth/me`, click **Try it out** → **Execute** to verify `200 OK` with your authenticated `id` and `roles`.

---

## JWT Configuration Properties

Configured in [application.properties](src/main/resources/application.properties) and bound via `JwtProperties` (`circleup.jwt.*`):

| Property | Default | Description |
| :--- | :--- | :--- |
| `circleup.jwt.secret` | *(none — required)* | HMAC-SHA256 signing secret loaded from `${CIRCLEUP_JWT_SECRET}` (or `${JWT_SECRET}`). Must be at least **32 bytes (256 bits)**. |
| `circleup.jwt.issuer` | `circleup-auth-service` | Expected `iss` claim populated from `${JWT_ISSUER:circleup-auth-service}`. |
| `circleup.jwt.access-token-expiration` | `15m` | Access token lifetime populated from `${JWT_ACCESS_TOKEN_EXPIRATION:15m}`. |

Startup validation (`JwtProperties#validate`) fails fast if `circleup.jwt.secret` is blank or shorter than 32 UTF-8 bytes, if `issuer` is blank, or if `access-token-expiration` is not positive.

---

## Required Environment Variables

For local non-test runs (`mvn spring-boot:run`), values may be exported in the shell or placed in the git-ignored root `.env` file (see root `.env.example` for safe template variable names):

| Variable | Required | Example / Notes |
| :--- | :--- | :--- |
| `CIRCLEUP_JWT_SECRET` | **Yes** | Cryptographically random secret (`>= 32` characters / 256 bits). Never commit real secrets. |
| `AUTH_DB_URL` | Optional* | Full JDBC URL (`jdbc:postgresql://<host>:5432/<db>?currentSchema=auth&sslmode=require`). If omitted, constructed from `DB_HOST`, `DB_PORT`, and `DB_NAME`. |
| `DB_HOST` / `DB_PORT` / `DB_NAME` | If `AUTH_DB_URL` omitted | Shared PostgreSQL host, port (default `5432`), and database name. |
| `AUTH_DB_USERNAME` | **Yes** | PostgreSQL username (`circleup_agent1` for Auth Service). |
| `AUTH_DB_PASSWORD` | **Yes** | PostgreSQL password for `AUTH_DB_USERNAME`. |
| `JWT_ISSUER` | Optional | Defaults to `circleup-auth-service`. |
| `JWT_ACCESS_TOKEN_EXPIRATION` | Optional | ISO-8601 / Spring duration (defaults to `15m`). |
| `AUTH_DB_POOL_MAX_SIZE` | Optional | Bounded HikariCP max pool size (defaults to `5`). |
| `AUTH_DB_POOL_MIN_IDLE` | Optional | Bounded HikariCP min idle connections (defaults to `1`). |
| `AUTH_RATE_LIMIT_ENABLED` | Optional | Enables distributed Redis rate limiting and brute-force cooldowns (defaults to `true`). |
| `AUTH_RATE_LIMIT_FAILURE_POLICY` | Optional | Redis outage policy: `FAIL_CLOSED` (default, HTTP `503`) or `FAIL_OPEN`. |
| `AUTH_RATE_LIMIT_LOGIN_MAX_REQUESTS` | Optional | Max `POST /api/auth/login` requests per IP window (defaults to `20` per `1m`). |
| `AUTH_RATE_LIMIT_REGISTER_MAX_REQUESTS` | Optional | Max `POST /api/auth/register` requests per IP window (defaults to `5` per `5m`). |
| `AUTH_BRUTE_FORCE_MAX_FAILED_ATTEMPTS` | Optional | Failed login attempts per `(IP, email)` before cooldown (defaults to `5` in `5m`, cooldown `5m`). |
| `REDIS_HOST` / `REDIS_PORT` | **Yes (non-test)** | Redis host and port for distributed rate limiting (defaults to `localhost:6379`). |
| `REDIS_USERNAME` / `REDIS_PASSWORD` | Optional / Prod | Redis ACL username and password (never hardcode secrets). |
| `REDIS_SSL_ENABLED` | Optional | Enables TLS for Redis connections (defaults to `false`). |
| `AUTH_REFRESH_TOKEN_ENABLED` | Optional | Enables Redis-backed opaque rotating refresh tokens and HttpOnly cookies (defaults to `true`). |
| `AUTH_REFRESH_COOKIE_NAME` | Optional | Refresh cookie name (defaults to `circleup_refresh_token`). |
| `AUTH_REFRESH_COOKIE_PATH` | Optional | Refresh cookie path (defaults to `/api/auth`). |
| `AUTH_REFRESH_COOKIE_SAMESITE` | Optional | Cookie `SameSite` attribute (defaults to `Lax`). |
| `AUTH_REFRESH_COOKIE_SECURE` | Optional | Cookie `Secure` flag. **Defaults to `true`** (HTTPS production). Set `false` only for local plain-HTTP development. |
| `AUTH_REFRESH_TOKEN_EXPIRATION` | Optional | Refresh session lifetime (defaults to `7d`). |
| `AUTH_ALLOWED_ORIGINS` | Optional | Comma-separated allowed `Origin`/`Referer` values for cookie-authenticated `POST /api/auth/refresh` and `/logout`. |
| `AUTH_RATE_LIMIT_REFRESH_MAX_REQUESTS` | Optional | Max `POST /api/auth/refresh` requests per IP window (defaults to `30` per `1m`). |
| `AUTH_BOOTSTRAP_ADMIN_ENABLED` | Optional | Opt-in startup provisioning for the initial `ROLE_ADMIN` account (defaults to `false`). |
| `AUTH_BOOTSTRAP_ADMIN_EMAIL` | If bootstrap enabled | Email for the initial `ROLE_ADMIN` account (never hardcoded). |
| `AUTH_BOOTSTRAP_ADMIN_PASSWORD` | If bootstrap enabled | Password for the initial `ROLE_ADMIN` account (`>= 12` chars, `<= 72` UTF-8 bytes; BCrypt hashed). |

### Local HTTP vs Production HTTPS Cookie Guidance
* **Production (HTTPS):** Keep `AUTH_REFRESH_COOKIE_SECURE=true`, `AUTH_REFRESH_COOKIE_SAMESITE=Lax`, `AUTH_REFRESH_COOKIE_PATH=/api/auth`, and set `AUTH_ALLOWED_ORIGINS` to the exact production portal origins.
* **Local Development (HTTP):** When running Auth Service over plain HTTP without TLS (e.g., `http://localhost:8082` behind Vite dev proxy), set `AUTH_REFRESH_COOKIE_SECURE=false` so cookies are sent reliably over HTTP. Note that `localhost:5173` and `localhost:5174` share host-scoped cookies in the same browser profile—test Member Web and Admin Portal in separate browser profiles or incognito windows when testing simultaneously.

### Initial `ROLE_ADMIN` Bootstrap Procedure
Public registration (`POST /api/auth/register`) **always** creates `ROLE_USER` accounts. There is no public admin promotion endpoint. To provision the first administrator:
1. Supply `AUTH_BOOTSTRAP_ADMIN_ENABLED=true`, `AUTH_BOOTSTRAP_ADMIN_EMAIL`, and `AUTH_BOOTSTRAP_ADMIN_PASSWORD` (12–72 UTF-8 bytes) via environment variables / secret manager—never commit them.
2. Start Auth Service once. `AdminBootstrapService` creates the `ROLE_ADMIN` record idempotently with a BCrypt hash. It skips safely if the admin already exists, handles concurrent startup races cleanly, and refuses to auto-promote an existing `ROLE_USER`.
3. Set `AUTH_BOOTSTRAP_ADMIN_ENABLED=false` and remove the bootstrap password variable after provisioning.

---

## Production Profile (`prod`)

Activate with `SPRING_PROFILES_ACTIVE=prod` (see `src/main/resources/application-prod.properties`):
* Disables `/v3/api-docs` and `/swagger-ui/**` (`springdoc.api-docs.enabled=false`, `springdoc.swagger-ui.enabled=false`).
* Restricts Actuator web exposure to `health` with `show-details=never` and `show-components=never`.
* Preserves JWT verification, bounded HikariCP pooling, and ADR 0001 JSON error responses without exposing stack traces.

---

## Running Auth Service Locally

From the CircleUp repository root (requires root `.env` populated):

```powershell
mvn -f services/auth-service/pom.xml spring-boot:run
```

Or from `services/auth-service/`:

```bash
./mvnw spring-boot:run
```

---

## Running Tests

Tests use the `test` profile (`src/test/resources/application-test.properties`) with Flyway + an in-memory H2 database in PostgreSQL compatibility mode and a test-only JWT secret—no Docker container or real PostgreSQL credentials are required:

```bash
cd services/auth-service
./mvnw test
```

On Windows with Maven installed globally:

```powershell
mvn -f services/auth-service/pom.xml test
```

---

## Docker Production Build & Hardening

The [Dockerfile](Dockerfile) uses a multi-stage build (Maven 3.9 + Temurin 21 builder -> Temurin 21 JRE runtime), runs as non-root UID/GID `10001`, enables JVM container memory limits (`-XX:MaxRAMPercentage=75.0`, `-XX:+ExitOnOutOfMemoryError`), and defines a `HEALTHCHECK` against `http://localhost:8081/actuator/health`.

Build from `services/auth-service/`:

```bash
docker build -t circleup-auth-service:1.0 services/auth-service
```

Run in production mode (`prod` profile, `--network circleup-net`, `--restart unless-stopped`, runtime `.env` secrets, and hardened container flags):

```bash
docker network create circleup-net || true

docker run -d \
  --name circleup-auth \
  --network circleup-net \
  --restart unless-stopped \
  -p 8082:8081 \
  --read-only \
  --tmpfs /tmp:rw,noexec,nosuid,size=64m \
  --cap-drop ALL \
  --security-opt no-new-privileges:true \
  --memory 768m \
  -e SPRING_PROFILES_ACTIVE=prod \
  -e REDIS_HOST=circleup-redis \
  -e REDIS_PORT=6379 \
  --env-file .env \
  circleup-auth-service:1.0
```
