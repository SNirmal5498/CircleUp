# CircleUp Report Service

Agent 4-owned Spring Boot microservice providing user/group reporting and an audit-only `ROLE_ADMIN` moderation workflow.

- **Port:** `8090` (internal)
- **Stack:** Java 21, Spring Boot `4.2.0`, Maven, Spring Security, Spring Data JPA, Hibernate (`ddl-auto=validate`), PostgreSQL, Flyway, Valkey (`StringRedisTemplate` read-only), `jjwt` `0.13.0`
- **PostgreSQL Schema:** `report_service` (`reports`, `moderation_actions`) on shared database `circleup_wxgv`
- **Authentication:** HS256 JWT (validation-only) + read-only Valkey `circleup:auth:tv:<userId>` revocation check (fail-closed `401` / `503`).
- **Roles:** Existing `ROLE_USER` and `ROLE_ADMIN` (no `ROLE_MODERATOR`).
- **MVP Scope:** Decisions are **audit-only** (never automatically disable users or archive groups). Cross-service target existence validation against User/Group Services is **deferred**.

## REST API (all require Bearer JWT)

| Method | Path | Authorization | Purpose | Statuses |
|---|---|---|---|---|
| `POST` | `/api/reports` | Authenticated (`ROLE_USER` / `ROLE_ADMIN`) | Submit report (`targetType`: `USER`\|`GROUP`, `targetId`, `reason`, `description`) | `201`, `400`, `401`, `409`, `503` |
| `GET` | `/api/reports/me` | Authenticated | Paginated list of caller's own reports (newest first) | `200`, `401`, `503` |
| `GET` | `/api/reports/{reportId}` | Reporter owner or `ROLE_ADMIN` | Report details (includes `moderationActions` for admins only) | `200`, `401`, `403`, `404`, `503` |
| `GET` | `/api/reports` | `ROLE_ADMIN` | Paginated moderation queue (filters: `status`, `targetType`; newest first) | `200`, `401`, `403`, `503` |
| `POST` | `/api/reports/{reportId}/review` | `ROLE_ADMIN` | Transition `PENDING -> UNDER_REVIEW`, assign reviewer, record `START_REVIEW` | `200`, `400`, `401`, `403`, `404`, `409`, `503` |
| `POST` | `/api/reports/{reportId}/decision` | `ROLE_ADMIN` | Transition `PENDING`/`UNDER_REVIEW` -> `RESOLVED` or `REJECTED` with required `resolutionNote` | `200`, `400`, `401`, `403`, `404`, `409`, `503` |

Only `/actuator/health` and `/actuator/health/**` are permitted without authentication.

### Example Requests

Submit report (`POST /api/reports`):
```json
{
  "targetType": "GROUP",
  "targetId": "11111111-1111-1111-1111-111111111111",
  "reason": "SPAM",
  "description": "Repeated spam links posted in group."
}
```

Moderation decision (`POST /api/reports/{reportId}/decision`):
```json
{
  "decision": "RESOLVED",
  "resolutionNote": "Reviewed and recorded for audit."
}
```

### Error Response Format (ADR 0001)
```json
{
  "timestamp": "2026-12-23T15:30:00Z",
  "status": 400,
  "error": "Bad Request",
  "code": "INVALID_REQUEST_BODY",
  "message": "Request body is invalid or contains an unsupported value.",
  "path": "/api/reports",
  "details": [],
  "correlationId": null
}
```

Error codes: `UNAUTHORIZED` (`401`), `INVALID_TOKEN` (`401`), `TOKEN_EXPIRED` (`401`), `TOKEN_REVOKED` (`401`), `AUTH_REVOCATION_UNAVAILABLE` (`503`), `FORBIDDEN` (`403`), `RESOURCE_NOT_FOUND` (`404`), `INVALID_ARGUMENT` (`400`), `INVALID_REQUEST_BODY` (`400`), `VALIDATION_ERROR` (`400`), `CONFLICT` (`409`), `INTERNAL_ERROR` (`500`).

## Lifecycle & Duplicate Prevention

```text
PENDING -> UNDER_REVIEW -> RESOLVED | REJECTED
   \---------------------> RESOLVED | REJECTED
```

- `active_dedup_key` (`<reporterUserId>:<targetType>:<targetId>`) has a `UNIQUE` constraint enforcing at most one open (`PENDING` or `UNDER_REVIEW`) report per reporter and target in both PostgreSQL and H2. It is cleared to `NULL` on `RESOLVED`/`REJECTED`.
- Concurrent moderation transitions serialize via pessimistic row locking (`findByIdForUpdate`).
- Self-reporting (`targetType == USER && targetId == jwt.sub`) is rejected with `400`.
- All foreign keys (`fk_moderation_actions_report`) remain inside `report_service`.
- Migrations are non-destructive; production defaults `REPORT_FLYWAY_CREATE_SCHEMAS=false`.

## Environment Variables

| Variable | Required | Default | Description |
|---|---|---|---|
| `DB_HOST` | Yes | `localhost` | Shared PostgreSQL host |
| `DB_PORT` | No | `5432` | PostgreSQL port |
| `DB_NAME` | No | `circleup_wxgv` | Shared database name |
| `DB_SSL_MODE` | No | `require` | PostgreSQL SSL mode (`disable` only for local isolated smoke tests) |
| `REPORT_DB_URL` | No | derived | Full JDBC URL override |
| `REPORT_DB_USERNAME` | Yes | — | PostgreSQL role for `report_service` |
| `REPORT_DB_PASSWORD` | Yes | — | PostgreSQL password |
| `REPORT_DB_POOL_MAX_SIZE` | No | `5` | HikariCP max pool size |
| `REPORT_DB_POOL_MIN_IDLE` | No | `1` | HikariCP min idle |
| `SPRING_FLYWAY_ENABLED` | No | `true` | Toggle Flyway migrations |
| `REPORT_FLYWAY_CREATE_SCHEMAS` | No | `false` | Pre-created in prod; `true` only for isolated smoke tests |
| `CIRCLEUP_JWT_SECRET` | Yes | — | HS256 secret (≥ 32 UTF-8 bytes, matching Auth Service) |
| `JWT_ISSUER` | No | `circleup-auth-service` | Expected JWT `iss` claim |
| `AUTH_TOKEN_VERSION_KEY_PREFIX` | No | `circleup:auth` | Read-only Valkey prefix (`<prefix>:tv:<userId>`) |
| `VALKEY_HOST` | Yes | `localhost` | Valkey host |
| `VALKEY_PORT` | No | `6379` | Valkey port |
| `VALKEY_USERNAME` | No | — | Valkey ACL username |
| `VALKEY_PASSWORD` | No | — | Valkey ACL password |
| `VALKEY_SSL_ENABLED` | No | `false` | Enable TLS to Valkey |

## Running Tests & Docker Build

```powershell
# Unit, security, H2/Flyway, MockMvc, and concurrency tests
mvn -B -f services/report-service/pom.xml test

# Build Docker image (non-root appuser, HEALTHCHECK on :8090/actuator/health)
docker build -t circleup-report-service:1.0 services/report-service
```

## Isolated Live Smoke Test

Run temporary PostgreSQL 17 + Valkey 8.1.3 + `report-service` on a dedicated bridge network (`report-smoke-net`) with `DB_SSL_MODE=disable` and `REPORT_FLYWAY_CREATE_SCHEMAS=true`. Do **not** point smoke tests at shared/production databases, and remove temporary containers/network when finished.

## Known Limitations

- Cross-service target existence validation against User Service / Group Service is deferred for MVP (local UUID + enum checks only).
- Moderation decisions are audit-only (no automatic account disable or group archive callbacks).
- No `ROLE_MODERATOR` exists; moderation uses `ROLE_ADMIN`.

## Required Agent 1 Integration Steps

1. Provision `report_service` schema & runtime DB credentials (`REPORT_DB_USERNAME`, `REPORT_DB_PASSWORD`) on shared PostgreSQL (`circleup_wxgv`).
2. Add `report-service` (`8090`, hardened container) to root `docker-compose.yml` and `.env.example`.
3. Add `location ^~ /api/reports` route and `REPORT_UPSTREAM_HOST` in NGINX Gateway (`default.conf.template` and `gateway/nginx/Dockerfile`).
4. Add `report-service` build/test job to `.github/workflows/ci.yml`.
