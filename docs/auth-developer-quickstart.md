# CircleUp Auth Service — Developer Quickstart

This guide explains how to run, configure, test, and troubleshoot `services/auth-service` using the existing CircleUp repository configuration. Never commit `.env` or share secret values.

---

## 1. Prerequisites

- **Java 21** & **Maven 3.9+**
- **Docker Desktop** (for Redis, Gateway, Media/MinIO, or running Auth in Compose)
- **PostgreSQL 17+** (shared database `circleup_wxgv`, isolated schema `auth`)
- **Redis 7+** (required for rate limiting, brute-force protection, refresh tokens, and token-version revocation)

---

## 2. Environment Variables

Copy `.env.example` to `.env` (already git-ignored via `.gitignore`) and supply values locally:

| Variable | Purpose | Local / Prod Notes |
| --- | --- | --- |
| `DB_HOST`, `DB_PORT`, `DB_NAME` | Shared PostgreSQL connection | `DB_NAME=circleup_wxgv` |
| `AUTH_DB_USERNAME`, `AUTH_DB_PASSWORD` | Auth schema DB role | Restricted role (`circleup_agent1`) |
| `CIRCLEUP_JWT_SECRET` | HS256 signing key | Min 32 UTF-8 bytes; required |
| `JWT_ISSUER` | Token issuer claim | Default: `circleup-auth-service` |
| `JWT_ACCESS_TOKEN_EXPIRATION` | Access JWT lifetime | Default: `15m` |
| `AUTH_EMAIL_OUTBOX_ENCRYPTION_KEY` | Dedicated AES-256-GCM outbox key | Min 32 bytes, **distinct** from JWT secret (required in `prod`) |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_SSL_ENABLED` | Redis connection | Docker: `REDIS_HOST=redis`; `REDIS_SSL_ENABLED=false` locally |
| `AUTH_REFRESH_COOKIE_SECURE` | Cookie `Secure` flag | `true` in prod HTTPS, `false` for local HTTP |
| `AUTH_ALLOWED_ORIGINS` | Allowed CORS/CSRF origins | Exact comma-separated origins (HTTPS required in `prod`) |
| `AUTH_REQUIRE_ORIGIN_HEADER` | Reject missing `Origin`/`Referer` | `true` in prod |
| `AUTH_EMAIL_VERIFICATION_BASE_URL` | Frontend verify link base | HTTPS required in `prod` |
| `AUTH_PASSWORD_RESET_BASE_URL` | Frontend reset link base | HTTPS required in `prod` |
| `AUTH_MAIL_ENABLED`, `MAIL_*` | SMTP delivery settings | Optional locally; required credentials when enabled |
| `AUTH_BOOTSTRAP_ADMIN_*` | Opt-in first `ROLE_ADMIN` | Keep `ENABLED=false` after provisioning |

---

## 3. Running with Docker Compose

From the repository root (note: on `develop`, `docker-compose.yml` includes `redis`, `auth-service`, `minio`, `media-service`, and `gateway` on external network `circleup-net`):

```powershell
# Validate Compose config without printing secrets
docker compose config --quiet

# Start core Auth stack + Gateway
docker compose up -d redis auth-service gateway

# Check health
docker compose ps
curl.exe http://localhost:8085/health
```

- **Gateway URL:** `http://localhost:8085`
- **Auth Service:** internal only (`circleup-auth:8081`), reached via Gateway `/api/auth/**` and `/api/admin/**`.

---

## 4. Running Auth Service Locally (Maven)

For local development with tests or running outside Docker against a local Redis & PostgreSQL instance:

```powershell
cd services/auth-service

# Run full automated test suite (uses H2 + embedded Redis; no production secrets needed)
mvn clean test

# Run locally with explicit env vars configured in your shell
mvn spring-boot:run
```

> **Swagger UI / OpenAPI:** Disabled in `prod` profile and blocked externally by NGINX Gateway (`/swagger-ui*`, `/v3/api-docs`, `/actuator/*` return `404`). When running Auth Service directly in non-`prod` profile, Swagger UI is available at `http://localhost:8081/swagger-ui.html`.

---

## 5. Register, Login & Call Protected Endpoints

Using `curl.exe` through the Gateway (`http://localhost:8085`):

### Register a New Member
```powershell
curl.exe -i -c cookies.txt -X POST http://localhost:8085/api/auth/register `
  -H "Content-Type: application/json" `
  -d "{\"email\":\"dev.user@example.com\",\"password\":\"StrongPassword!123\"}"
```

### Login
```powershell
curl.exe -i -c cookies.txt -X POST http://localhost:8085/api/auth/login `
  -H "Content-Type: application/json" `
  -d "{\"email\":\"dev.user@example.com\",\"password\":\"StrongPassword!123\"}"
```

Copy `accessToken` from the JSON response (`expiresInSeconds: 900`).

### Call Protected Endpoint (`/api/auth/me`)
```powershell
curl.exe -i http://localhost:8085/api/auth/me `
  -H "Authorization: Bearer <accessToken>"
```

### Refresh Access Token
```powershell
curl.exe -i -b cookies.txt -c cookies.txt -X POST http://localhost:8085/api/auth/refresh `
  -H "Origin: http://localhost:5173"
```

### Logout
```powershell
curl.exe -i -b cookies.txt -X POST http://localhost:8085/api/auth/logout `
  -H "Origin: http://localhost:5173"
```

*(Delete `cookies.txt` afterward so refresh tokens are not left on disk.)*

---

## 6. Troubleshooting Common Errors

| Symptom | Cause | Fix |
| --- | --- | --- |
| `401 UNAUTHORIZED` | Missing `Authorization: Bearer ...` header | Include the Bearer access token |
| `401 TOKEN_EXPIRED` | Access JWT passed 15m TTL | Call `POST /api/auth/refresh` with the cookie |
| `401 TOKEN_REVOKED` | Password changed/reset, role/status updated, or user disabled | Sign in again to get a token with the updated `ver` claim |
| `401 INVALID_REFRESH_TOKEN` | Missing/expired/revoked/reused refresh cookie | Sign in again (note: reusing an old cookie revokes the whole family) |
| `403 FORBIDDEN` | Valid member JWT calling `/api/admin/**` | Requires `ROLE_ADMIN` |
| `403 FORBIDDEN_ORIGIN` | Missing or disallowed `Origin`/`Referer` on `/refresh`, `/logout`, or `/change-password` | Send an `Origin` listed in `AUTH_ALLOWED_ORIGINS` |
| `429 RATE_LIMIT_EXCEEDED` | Hit Auth/endpoint rate limit or login brute-force lockout | Wait for `Retry-After` window before retrying |
| `503 AUTH_REVOCATION_UNAVAILABLE` | Redis unreachable during token-version check (fail-closed) | Check `circleup-redis` health and `REDIS_*` config |
| Gateway `404` on `/api/admin/users` | Running an outdated Gateway config without `/api/admin/` | Deploy Gateway from `develop` (`3106694`) |
| Startup error: `must use HTTPS in the prod profile` | Local `http://` URLs used with `SPRING_PROFILES_ACTIVE=prod` | Use HTTPS URLs in `prod`, or use non-`prod` profile locally |
