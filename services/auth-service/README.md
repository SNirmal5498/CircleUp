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
| `POST /api/auth/register` | Public | Registers a new member (`ROLE_USER`), hashes password with BCrypt, and returns `201 Created` with `AuthResponse`. Errors: `400`, `409`. |
| `POST /api/auth/login` | Public | Authenticates an existing member and returns `200 OK` with `AuthResponse`. Errors: `400`, `401`, `403`. |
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
