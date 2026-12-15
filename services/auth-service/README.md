# CircleUp Auth Service (`auth-service`)

Foundational authentication and JWT security service for CircleUp (`server.port=8081`), using Java 21, Spring Boot `4.2.0`, Spring Security, Spring Data JPA, PostgreSQL (shared Render database, `auth` schema), and Flyway.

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

For local non-test runs (`mvn spring-boot:run`), values may be exported in the shell or placed in the git-ignored root `.env` file:

| Variable | Required | Example / Notes |
| :--- | :--- | :--- |
| `CIRCLEUP_JWT_SECRET` | **Yes** | Cryptographically random secret (`>= 32` characters / 256 bits). Never commit real secrets. |
| `AUTH_DB_URL` | Optional* | Full JDBC URL (`jdbc:postgresql://<host>:5432/<db>?currentSchema=auth&sslmode=require`). If omitted, constructed from `DB_HOST`, `DB_PORT`, and `DB_NAME`. |
| `DB_HOST` / `DB_PORT` / `DB_NAME` | If `AUTH_DB_URL` omitted | Shared PostgreSQL host, port (default `5432`), and database name. |
| `AUTH_DB_USERNAME` | **Yes** | PostgreSQL username (`circleup_agent1` for Auth Service). |
| `AUTH_DB_PASSWORD` | **Yes** | PostgreSQL password for `AUTH_DB_USERNAME`. |
| `JWT_ISSUER` | Optional | Defaults to `circleup-auth-service`. |
| `JWT_ACCESS_TOKEN_EXPIRATION` | Optional | ISO-8601 / Spring duration (defaults to `15m`). |

---

## How the JWT & Security Foundation Works

1. **`JwtProperties`** (`com.circleup.auth.config`): Binds and validates `circleup.jwt.*` configuration at startup.
2. **`JwtService`** (`com.circleup.auth.security`):
   - Generates `HS256`-signed JWT access tokens containing `jti`, `iss`, `sub`, `iat`, `exp`, `tokenType="ACCESS"`, and `roles` (no passwords or sensitive fields).
   - Validates signature, expiration, `tokenType="ACCESS"`, and configured `issuer` via `parseAndValidateToken` / `isTokenValid`.
   - Extracts `subject`, `roles`, and `expiration` from validated tokens.
3. **`JwtAuthenticationFilter`** (`com.circleup.auth.security`): Reads `Authorization: Bearer <token>` headers, validates tokens via `JwtService`, and populates `SecurityContextHolder` when valid; invalid/expired tokens clear the context without logging token material.
4. **`SecurityConfig`** (`com.circleup.auth.config`): Configures stateless Spring Security (`SessionCreationPolicy.STATELESS`, `401 Unauthorized` entry point, form login/HTTP Basic disabled). Permits `/actuator/health` and `/actuator/health/**`, and requires authentication on all other endpoints until explicit public auth endpoints are added.

---

## Running Tests

Tests use the `test` profile (`src/test/resources/application-test.properties`) with an in-memory H2 database in PostgreSQL compatibility mode and a test-only JWT secret—no Docker container or real PostgreSQL credentials are required:

```bash
cd services/auth-service
./mvnw test
```

On Windows with Maven installed globally:

```powershell
mvn -f services/auth-service/pom.xml test
```
