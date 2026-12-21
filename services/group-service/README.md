# CircleUp — Group Service

Manages groups, group memberships, group-level roles (`OWNER`, `MEMBER`), and the invitation lifecycle for CircleUp.

- **Port:** `8083`
- **Stack:** Java 21, Spring Boot `4.2.0`, Maven, PostgreSQL (`circleup_wxgv`, schema `group_service`), Flyway (`V1`–`V2`), Spring Security (HS256 JWT + read-only Redis token-version revocation).

---

## 1. Environment Variables

Never commit real secrets. All values are supplied via environment variables (or root `.env` via `run-local.ps1`):

| Variable | Required | Default | Purpose |
| --- | --- | --- | --- |
| `DB_HOST`, `DB_PORT`, `DB_NAME` | Yes | — | Shared PostgreSQL (`circleup_wxgv`, `sslmode=require`) |
| `USER_DB_USERNAME`, `USER_DB_PASSWORD` | Yes | — | Agent 2 DB role (`circleup_agent2`) |
| `CIRCLEUP_JWT_SECRET` | Yes | — | Shared HS256 secret (min 32 UTF-8 bytes) |
| `JWT_ISSUER` | No | `circleup-auth-service` | Expected JWT `iss` claim |
| `AUTH_TOKEN_VERSION_KEY_PREFIX` | No | `circleup:auth` | Redis key prefix (`<prefix>:tv:<userId>`) |
| `REDIS_HOST`, `REDIS_PORT` | No | `localhost`, `6379` | Redis host/port (`redis` inside Docker) |
| `REDIS_USERNAME`, `REDIS_PASSWORD`, `REDIS_SSL_ENABLED` | No | empty / `false` | Optional Redis auth/TLS |
| `GROUP_JPA_SHOW_SQL` | No | `false` | Keep `false` in shared/prod environments |
| `GROUP_FLYWAY_CREATE_SCHEMAS` | No | `false` | Schema must be pre-created in shared DB |
| `GROUP_DB_POOL_MAX_SIZE`, `GROUP_DB_POOL_MIN_IDLE` | No | `5`, `1` | Bounded HikariCP pool |

---

## 2. Database & Flyway

- **Shared database:** `circleup_wxgv` (`currentSchema=group_service&sslmode=require`)
- **Hibernate:** `ddl-auto=validate`, `open-in-view=false`
- **Migrations:**
  - `V1__create_group_tables.sql` — `groups`, `group_memberships` (`UNIQUE (group_id, user_id)`), `invitations`.
  - `V2__add_group_lifecycle_and_constraints.sql` — additive `status` (`ACTIVE`/`ARCHIVED`), `archived_at`, `updated_at`, `CHECK` constraints, and indexes.
- Zero cross-schema foreign keys or direct access to `auth` / `user_service` tables.

---

## 3. JWT & Redis Revocation

All `/api/groups/**` and `/api/invitations/**` endpoints require `Authorization: Bearer <accessToken>`:

- Validates HS256 signature, `iss=circleup-auth-service`, `exp`, `tokenType="ACCESS"`, UUID `sub`, `roles`, and numeric `ver >= 0`.
- Reads Redis `circleup:auth:tv:<userId>` (**read-only**; never writes or deletes keys).
- Caller identity comes exclusively from JWT `sub` — request-body/query user IDs are ignored.
- Errors follow ADR 0001 JSON with `correlationId`:
  - `401`: `UNAUTHORIZED`, `TOKEN_EXPIRED`, `INVALID_TOKEN`, `TOKEN_REVOKED`
  - `403`: `FORBIDDEN`, `GROUP_OPERATION_FORBIDDEN`
  - `404`: `GROUP_NOT_FOUND`, `INVITATION_NOT_FOUND`, `MEMBER_NOT_FOUND`
  - `409`: `GROUP_ARCHIVED`, `LAST_OWNER_PROTECTED`, `INVALID_INVITATION_STATE`, `DUPLICATE_INVITATION`, `DATA_CONFLICT`
  - `503`: `AUTH_REVOCATION_UNAVAILABLE` (Redis outage — fail closed)

---

## 4. API Endpoints

### Groups (`/api/groups`)
| Method | Path | Access | Status |
| --- | --- | --- | --- |
| `POST` | `/api/groups` | Authenticated | `201` (creator becomes `OWNER`) |
| `GET` | `/api/groups?includeArchived=false` | Authenticated | `200` |
| `GET` | `/api/groups/{groupId}` | Group member | `200` (`GroupResponseDTO` — Expense Service contract preserved) |
| `PUT` | `/api/groups/{groupId}` | `OWNER` (active group) | `200` |
| `POST` | `/api/groups/{groupId}/archive` | `OWNER` | `200` (cancels pending invitations) |
| `GET` | `/api/groups/{groupId}/members` | Group member | `200` |
| `PATCH` | `/api/groups/{groupId}/members/{userId}/role` | `OWNER` (active group) | `200` (blocks last `OWNER` demotion) |
| `DELETE` | `/api/groups/{groupId}/members/{userId}` | `OWNER` (active group) | `204` (blocks last `OWNER` removal) |
| `POST` | `/api/groups/{groupId}/leave` | Member (active group) | `204` (blocks last `OWNER` leave) |

### Invitations
| Method | Path | Access | Status |
| --- | --- | --- | --- |
| `POST` | `/api/groups/{groupId}/invitations` | `OWNER` (active group) | `201` |
| `GET` | `/api/invitations?status=PENDING` | Authenticated (`sub`) | `200` |
| `GET` | `/api/invitations/{invitationId}` | Invitee or `OWNER` | `200` |
| `POST` | `/api/invitations/{invitationId}/accept` | Invitee (`sub`, active group) | `200` (atomic `MEMBER` creation) |
| `POST` | `/api/invitations/{invitationId}/reject` | Invitee (`sub`) | `200` |
| `POST` | `/api/invitations/{invitationId}/cancel` | `OWNER` | `200` |

### Example: Create Group
Request:
```json
{ "name": "Weekend Trip", "description": "Mountains cabin" }
```
Response (`201 Created`):
```json
{
  "groupId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
  "name": "Weekend Trip",
  "description": "Mountains cabin",
  "createdByUserId": "11111111-1111-1111-1111-111111111111",
  "createdAt": "2026-12-21T12:00:00Z",
  "members": [
    { "userId": "11111111-1111-1111-1111-111111111111", "role": "OWNER", "memberSince": "2026-12-21T12:00:00Z" }
  ],
  "status": "ACTIVE",
  "archivedAt": null,
  "updatedAt": "2026-12-21T12:00:00Z"
}
```

---

## 5. Running & Testing

```powershell
# Run full automated test suite (H2 PostgreSQL mode + Flyway V1-V2)
mvn -f services/group-service/pom.xml clean test

# Run locally using root .env (override REDIS_HOST=localhost if running outside Docker)
cd services/group-service
$env:REDIS_HOST = "localhost"
.\run-local.ps1

# Build Docker image (Java 21, non-root appuser 10001, healthcheck on :8083/actuator/health)
docker build -t circleup-group-service:1.0 services/group-service
```

---

## 6. Concurrency & Locking

All state-changing group/invitation operations lock in a single consistent order to prevent deadlocks:
1. **Group row first** (`GroupRepository.findByIdForUpdate`)
2. **Invitation row second** (`InvitationRepository.findByIdForUpdate`, using scalar `findGroupIdById` first so Hibernate's L1 cache never returns a stale entity)

---

## 7. Known External Dependencies
- **Agent 1 (Compose):** Add `group-service` (`circleup-group:8083`) to root `docker-compose.yml` on `circleup-net` so Expense Service's live membership check succeeds.
- **Agent 2 (User Service):** No cross-service user-existence check for `inviteeUserId` yet.
- **Team (Cold Redis Cache Miss):** After a Redis flush/restart, valid active JWTs return `401 TOKEN_REVOKED` until Auth Service refreshes the key.
