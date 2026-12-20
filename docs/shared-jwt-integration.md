# CircleUp — Shared JWT Integration Guide

This guide defines how every CircleUp microservice integrates with Auth Service (`services/auth-service`) JWT access tokens and immediate revocation. All contract details are derived directly from `JwtService`, `JwtAuthenticationFilter`, `RedisAccessTokenVersionService`, and `SecurityAuthenticationEntryPoint`.

---

## 1. JWT Contract

| Property | Value |
| --- | --- |
| Signing Algorithm | **HS256** (`Jwts.SIG.HS256`) |
| Shared Secret Env Var | `CIRCLEUP_JWT_SECRET` (UTF-8 bytes, minimum 32 bytes) |
| Issuer (`iss`) | `circleup-auth-service` (`JWT_ISSUER`) |
| Access Token Lifetime | **15 minutes** (`900` seconds, `JWT_ACCESS_TOKEN_EXPIRATION`) |
| Delivery | `Authorization: Bearer <accessToken>` header |

### Claims Payload

> **Important:** The actual claim name emitted by `JwtService.java` is **`tokenType`** (with value `"ACCESS"`), **not** `type`.

| Claim | Type | Description |
| --- | --- | --- |
| `jti` | String (UUID) | Unique token identifier |
| `iss` | String | Must equal `circleup-auth-service` |
| `sub` | String (UUID) | Canonical Auth user ID — **primary identity key across all services** |
| `tokenType` | String | Must equal `"ACCESS"` |
| `roles` | `string[]` | Platform roles, e.g. `["ROLE_USER"]` or `["ROLE_ADMIN"]` |
| `ver` | Long (`>= 0`) | User's monotonic security token version (`auth.users.token_version`) |
| `iat` | NumericDate | Issued-at timestamp (UTC) |
| `exp` | NumericDate | Expiration timestamp (`iat + 15m`) |

Example decoded payload:

```json
{
  "jti": "9b2a1c44-8f3d-4e7a-9c12-1234567890ab",
  "iss": "circleup-auth-service",
  "sub": "11111111-1111-1111-1111-111111111111",
  "tokenType": "ACCESS",
  "roles": ["ROLE_USER"],
  "ver": 0,
  "iat": 1797768000,
  "exp": 1797768900
}
```

---

## 2. Token Validation Requirements (Every Microservice)

Every protected downstream service must validate:

1. **Signature** using the shared `CIRCLEUP_JWT_SECRET` (HS256).
2. **Expiration (`exp`)** — reject expired tokens (`401 TOKEN_EXPIRED`).
3. **Issuer (`iss`)** — must equal `JWT_ISSUER` (`circleup-auth-service`).
4. **Token Type (`tokenType`)** — must equal `"ACCESS"`.
5. **Subject (`sub`)** — must be a non-blank UUID string.
6. **Token Version (`ver`)** — must be a non-negative integer matching the authoritative Redis revocation key (fail closed on missing, corrupt, or unreachable Redis).

**Role-Based Authorization:** Map `roles` claims directly to Spring Security authorities (e.g., `ROLE_USER`, `ROLE_ADMIN`) and enforce access with `@PreAuthorize` / route security rules. Never trust user IDs or roles supplied in request bodies or query parameters over the validated JWT `sub` and `roles`.

---

## 3. Token Version & Redis Revocation Mechanism

### Redis Key Contract

- **Key pattern:** `circleup:auth:tv:<userId>` (prefix configured by `AUTH_REFRESH_TOKEN_KEY_PREFIX`, default `circleup:auth`)
- **Redis data type:** String
- **Possible values:**
  - Decimal integer string (e.g., `"0"`, `"1"`, `"2"`) → active user; JWT `ver` must match exactly.
  - `"DISABLED"` → account disabled; reject all tokens (`401 TOKEN_REVOKED`).

### Ownership Rules (Strict)

| Component | Allowed Access to `circleup:auth:tv:*` |
| --- | --- |
| **Auth Service** | **Exclusive writer** (and reader/backfiller). Owns `auth.users.token_version`. |
| **All other services** (User, Group, Expense, Event, Rule, Media, Location, Notification, Report, Call) | **Read-only** `GET` only. **Never** `SET`, `INCR`, `DEL`, or modify keys. |

### When Token Version Increments (Auth Service Only)

- **Password change** (`POST /api/auth/change-password`) → increments `token_version`, revokes all refresh families, syncs Redis.
- **Password reset** (`POST /api/auth/reset-password`) → increments `token_version`, revokes all refresh families, syncs Redis.
- **Admin account disable/enable** (`PATCH /api/admin/users/{id}/status`) → increments `token_version`, syncs `"DISABLED"` (or new version) to Redis.
- **Admin role change** (`PATCH /api/admin/users/{id}/role`) → increments `token_version`, syncs Redis.
- **Logout** (`POST /api/auth/logout`) → revokes **only** the refresh-token family; does **not** increment `token_version`.

### Cache Miss & Fail-Closed Behavior

- **Auth Service on Redis cache miss:** Queries `auth.users` in PostgreSQL, backfills `circleup:auth:tv:<userId>` in Redis, and validates against the authoritative DB value.
- **Downstream services on Redis cache miss:** **Needs Verification** — downstream services do **not** have read access to the `auth` PostgreSQL schema. Either fail closed (`401`) or confirm an agreed cache-miss contract with Auth Service.
- **Corrupt / non-numeric Redis value (not `"DISABLED"`):** Fail closed → `401 TOKEN_REVOKED`.
- **Redis unavailable (`DataAccessException`):** **Fail closed** → return **HTTP `503 Service Unavailable`**:

```json
{
  "timestamp": "2026-12-20T12:00:00Z",
  "status": 503,
  "error": "Service Unavailable",
  "code": "AUTH_REVOCATION_UNAVAILABLE",
  "message": "Authentication verification is temporarily unavailable. Please try again shortly.",
  "path": "/api/auth/me",
  "details": [],
  "correlationId": "..."
}
```

---

## 4. API Gateway vs. Microservice Responsibilities

| Responsibility | NGINX API Gateway (`circleup-gateway`) | Individual Microservices |
| --- | --- | --- |
| Route forwarding (`/api/auth/`, `/api/admin/`, `/api/users`, `/api/groups`, `/api/invitations`, `/api/media`) | **Yes** | No |
| Forward `Authorization` header unchanged | **Yes** (`proxy_pass_request_headers on`) | Consumes header |
| Propagate `X-Request-Id` correlation ID | **Yes** | Logs & echoes in errors |
| Overwrite `X-Real-IP`, `X-Forwarded-For`, `X-Forwarded-Proto` safely | **Yes** | Trusts gateway headers only behind NGINX |
| Apply edge security headers & block `/actuator`, `/swagger-ui`, `/v3/api-docs` | **Yes** | Also configures Spring Security |
| Edge rate limiting (`/api/auth/`, `/api/admin/`) | **Yes** (`auth_edge`) | Distributed Redis limits (Auth Service) |
| Cryptographic JWT verification (HS256, `iss`, `exp`, `tokenType`, `sub`) | **No** (pass-through) | **Yes — mandatory in every service** |
| Redis token-version revocation check (`circleup:auth:tv:<userId>`) | **No** | **Yes** |
| Business & role-based authorization (`ROLE_USER`, `ROLE_ADMIN`, ownership) | **No** | **Yes** |

---

## 5. Per-Service Integration Checklist

All 10 domain services (**User, Group, Expense, Event, Rule, Media, Location, Notification, Report, Call**) must follow the same rules:

1. Validate `Authorization: Bearer <token>` locally using `CIRCLEUP_JWT_SECRET` + `JWT_ISSUER` (HS256, `tokenType == "ACCESS"`, non-expired, UUID `sub`).
2. Use `sub` (UUID) as the canonical user identifier when storing or querying domain records — **never** use email as a primary key or create a separate random user UUID.
3. Read `circleup:auth:tv:<userId>` (read-only) from Redis when revocation enforcement is enabled for that service; fail closed with `503 AUTH_REVOCATION_UNAVAILABLE` if Redis cannot be reached.
4. For **service-to-service calls**: propagate the caller's Bearer JWT where user context is required, or use a separately agreed internal auth mechanism (**Needs Verification** — no shared M2M token contract is currently defined in Auth Service).
5. Return ADR 0001 JSON error payloads using consistent status codes:

| Scenario | HTTP Status | Error Code |
| --- | --- | --- |
| Missing `Authorization` header | `401` | `UNAUTHORIZED` |
| Expired JWT | `401` | `TOKEN_EXPIRED` |
| Invalid signature / malformed / wrong `iss` or `tokenType` / missing `ver` | `401` | `INVALID_TOKEN` |
| Mismatched `ver`, `"DISABLED"` marker, or corrupt Redis value | `401` | `TOKEN_REVOKED` |
| Valid JWT but insufficient role | `403` | `FORBIDDEN` |
| Redis revocation store unreachable | `503` | `AUTH_REVOCATION_UNAVAILABLE` |

### Service-Specific Notes
- **User Service & Group Service:** Current integration status on `develop` should verify JWT validation filters against this contract (`Needs Verification` where not yet enforced).
- **Media Service:** Already shares `CIRCLEUP_JWT_SECRET` and `JWT_ISSUER` in `docker-compose.yml` for validation-only JWT verification.
- **Expense, Event, Rule, Location, Notification, Report, Call Services:** Adopt the exact contract above as each service is implemented.
