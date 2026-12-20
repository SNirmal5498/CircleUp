# CircleUp Auth Service — Complete Workflow & Architecture Reference

> **Owner:** Agent 1 (Auth Service, JWT Security, NGINX API Gateway, Shared Infrastructure)  
> **Location:** `services/auth-service/`  
> **Stack:** Java 21 · Spring Boot 4.2.0 · PostgreSQL 17 (`circleup`, schema `auth`) · Flyway (`V1`–`V8`) · Redis 7 · Spring Security · JWT HS256 (`jjwt` 0.13.0) · BCrypt · AES-256-GCM Email Outbox · NGINX 1.27

---

## 1. Architecture Overview

The Auth Service is a stateless microservice exposed strictly behind the NGINX API Gateway (`gateway/nginx`) on the internal `circleup-net` Docker network. It owns authentication, session management, security auditing, admin user management, and transactional email dispatch for CircleUp.

```mermaid
flowchart LR
    Client["Web Client / Admin Portal"] -->|"HTTPS / HTTP :8080"| GW["NGINX API Gateway\n(UID 101, read-only)"]
    GW -->|"/api/auth/**\nX-Real-IP / X-Forwarded-For / X-Request-Id"| Auth["Auth Service :8081\n(UID 10001, read-only)"]
    Auth -->|"JDBC currentSchema=auth\nHikariCP max=5"| PG[("PostgreSQL 17\nDB: circleup / schema: auth")]
    Auth -->|"Rate limit, Brute-force,\nRefresh tokens, Token versions"| Redis[("Redis 7\n(UID 999, read-only)")]
    Auth -->|"Async @Scheduled worker\n(outside DB tx)"| SMTP["SMTP Relay\n(or UnconfiguredProdSender)"]
```

### Runtime Hardening (Docker Compose)
- **Non-root execution:** Auth (`10001:10001`), Gateway (`101:101`), Redis (`999:999`).
- **Filesystem & capabilities:** `read_only: true`, bounded `tmpfs`, `cap_drop: [ALL]`, `security_opt: [no-new-privileges:true]`, memory limits (`auth-service`: `768m`, `gateway`: `128m`, `redis`: `128m`).
- **Blocked externally at Gateway:** `/actuator/**`, `/swagger-ui/**`, `/swagger-ui.html`, `/v3/api-docs/**` → JSON `404 RESOURCE_NOT_FOUND`.

---

## 2. Database Schema (PostgreSQL `circleup`, Schema `auth`)

Managed by Flyway migrations `V1`–`V8` (`spring.flyway.create-schemas=false`, Hibernate `ddl-auto=validate`):

| Migration | Table / Change | Purpose |
| :--- | :--- | :--- |
| `V1__create_auth_users.sql` | `auth.users` | Core user table (UUID PK, unique email, BCrypt `password_hash`, `role`, `enabled`, timestamps) |
| `V2__add_email_verification.sql` | `auth.users.email_verified`, `auth.email_verification_tokens` | Single-use SHA-256 hashed verification tokens |
| `V3__add_password_reset_tokens.sql` | `auth.password_reset_tokens` | Single-use SHA-256 hashed password-reset tokens |
| `V4__add_auth_audit_logs.sql` | `auth.audit_logs` | Persistent security audit trail (UUID PK, event type, outcome, metadata) |
| `V5__add_token_version.sql` | `auth.users.token_version` | Monotonic per-user version for immediate access-JWT revocation |
| `V6__add_email_outbox.sql` | `auth.email_outbox` | Transactional email outbox with AES-256-GCM encrypted payload |
| `V7__add_email_outbox_claim_token.sql` | `auth.email_outbox.claim_token` | Fencing UUID token preventing stale workers from overwriting newer claims |
| `V8__add_email_outbox_constraints.sql` | `CHECK` constraints on `auth.email_outbox` | Enforces valid `status`, `email_type`, `attempt_count >= 0`, `max_attempts >= 1` |

---

## 3. Redis Keyspace

All client identifiers (IPs, emails) and tokens are SHA-256 hashed before storage. Redis failures **fail closed** (`503`).

| Prefix | Purpose |
| :--- | :--- |
| `circleup:auth:rl:<endpoint>:<ipHash>` | Sliding-window rate-limit counter |
| `circleup:auth:bf:fail:<hash>` | Failed login brute-force counter & cooldown |
| `circleup:auth:rt:<tokenHash>` | Opaque refresh token record (user, family ID, expiry) |
| `circleup:auth:rtf:<familyId>` | Refresh token family membership set |
| `circleup:auth:rtu:<userId>` | Active refresh token families for a user |
| `circleup:auth:tv:<userId>` | Cached access-token version & `enabled` status |

---

## 4. API Endpoint Reference

### Public & Authenticated Auth Endpoints (`AuthController` — `/api/auth`)

| Method | Path | Auth | Request DTO | Success Status | Response |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `POST` | `/api/auth/register` | Public | `RegisterRequest` | `201 Created` | `AuthResponse` + `Set-Cookie: circleup_refresh_token` |
| `POST` | `/api/auth/login` | Public | `LoginRequest` | `200 OK` | `AuthResponse` + `Set-Cookie: circleup_refresh_token` |
| `POST` | `/api/auth/refresh` | Cookie + Origin | — | `200 OK` | `AuthResponse` + rotated `Set-Cookie` |
| `POST` | `/api/auth/logout` | Cookie + Origin | — | `204 No Content` | Clears `circleup_refresh_token` |
| `POST` | `/api/auth/change-password` | Bearer JWT + Origin | `ChangePasswordRequest` | `200 OK` | `ChangePasswordResponse` + clears refresh cookie |
| `POST` | `/api/auth/verify-email` | Public | `VerifyEmailRequest` | `200 OK` | `MessageResponse` |
| `POST` | `/api/auth/resend-verification` | Public | `ResendVerificationRequest` | `202 Accepted` | Uniform `MessageResponse` |
| `POST` | `/api/auth/forgot-password` | Public | `ForgotPasswordRequest` | `202 Accepted` | Uniform `MessageResponse` |
| `POST` | `/api/auth/reset-password` | Public | `ResetPasswordRequest` | `200 OK` | `MessageResponse` + clears refresh cookie |
| `GET` | `/api/auth/me` | Bearer JWT | — | `200 OK` | `CurrentUserResponse` (`id`, `roles`) |

### Admin Endpoints (`AdminUserController` — `/api/admin/users`, requires `ROLE_ADMIN`)

| Method | Path | Request / Params | Success Status | Response |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/api/admin/users` | `email`, `enabled`, `role`, `page`, `size`, `sort` | `200 OK` | `AdminUserPageResponse` |
| `GET` | `/api/admin/users/{id}` | Path UUID `id` | `200 OK` | `AdminUserResponse` |
| `PATCH` | `/api/admin/users/{id}/status` | `UpdateUserStatusRequest` | `200 OK` | `AdminUserResponse` |
| `PATCH` | `/api/admin/users/{id}/role` | `UpdateUserRoleRequest` | `200 OK` | `AdminUserResponse` |

---

## 5. Complete Workflows

### 5.1 User Registration (`POST /api/auth/register`)
- **Validation (`RegisterRequest`):** `email` (`@NotBlank`, `@Email`, `@Size(max=255)`), `password` (`@NotBlank`, `@Size(min=8, max=72)`, `@MaxUtf8Bytes(72)`).
- **Service (`AuthService.register`):** Normalizes email lowercase, rejects duplicates (`409`), hashes password with BCrypt, saves `ROLE_USER` (`emailVerified=false`, `tokenVersion=0`), calls `EmailVerificationService.issueAfterRegistration(savedUser)` inside the same DB transaction (creates SHA-256 hashed verification token + enqueues encrypted outbox message; zero SMTP I/O in transaction).
- **Tokens & Cookies:** Returns `AuthResponse` (`Bearer`, `expiresInSeconds`, `user{id,email,roles}`), issues opaque refresh token in Redis, sets `HttpOnly`, `SameSite=Lax`, `Path=/api/auth`, `Secure` (prod) cookie.
- **Audit:** Records `USER_REGISTERED` (`SUCCESS`).
- **Failures:** `400 VALIDATION_ERROR`, `409 DUPLICATE_EMAIL`, `429 RATE_LIMIT_EXCEEDED`, `503` (Redis unavailable).

### 5.2 Login (`POST /api/auth/login`)
- **Validation (`LoginRequest`):** `email` (`@NotBlank`, `@Email`, `@Size(max=255)`), `password` (`@NotBlank`, `@Size(max=72)`, `@MaxUtf8Bytes(72)`).
- **Service (`AuthService.login`):** Checks brute-force lockout (`LoginAttemptTracker`), verifies BCrypt hash, checks `user.isEnabled()` (`403` if disabled), clears failure counter on success, issues access JWT + opaque refresh token cookie.
- **Audit:** `LOGIN_SUCCESS`, `LOGIN_FAILURE`, or `ACCOUNT_DISABLED_LOGIN_ATTEMPT`.
- **Rate limit (default):** `20/1m` per IP; brute-force lockout after `5` failures in `5m` (`5m` cooldown).

### 5.3 Access JWT Validation (`JwtService` + `JwtAuthenticationFilter`)
- **Algorithm & Claims:** HS256 signed with `CIRCLEUP_JWT_SECRET` (min 32 bytes). Claims: `jti`, `iss`, `sub` (user UUID), `tokenType="ACCESS"`, `roles`, `ver` (`token_version`), `iat`, `exp` (default `15m`).
- **Revocation:** Validates `ver` against Redis/DB `token_version` and `enabled` flag so password changes, resets, role changes, and account disables take effect immediately without waiting for JWT expiry.

### 5.4 Refresh Token Rotation & Reuse Detection (`POST /api/auth/refresh`)
```mermaid
sequenceDiagram
    participant C as Client
    participant G as NGINX Gateway
    participant A as Auth Service
    participant R as Redis
    participant P as PostgreSQL

    C->>G: POST /api/auth/refresh (Cookie + Origin)
    G->>A: Forward Cookie + Origin + X-Real-IP
    A->>A: assertAllowedOrigin() (403 if invalid/missing in prod)
    A->>R: Atomic Lua rotation (SHA-256 token hash)
    alt Token valid & active
        R-->>A: Rotate old -> new token in same family
        A->>P: Reload user enabled, role, tokenVersion
        A-->>C: 200 AuthResponse + Set-Cookie (new refresh token)
    else Token already rotated / reused
        R-->>A: Revoke entire token family
        A-->>C: 401 + Clear cookie (audit REFRESH_TOKEN_REUSE_DETECTED)
    end
```

### 5.5 Logout (`POST /api/auth/logout`)
- Validates `Origin`/`Referer`, revokes refresh token family in Redis (if cookie present), clears cookie (`Max-Age=0`), records `LOGOUT_SUCCESS`, returns `204 No Content`.

### 5.6 Change Password (`POST /api/auth/change-password`)
- Requires Bearer JWT + allowed `Origin`/`Referer`.
- **Validation (`ChangePasswordRequest`):** `currentPassword` (max 72 UTF-8 bytes), `newPassword` (`8`–`72` chars & UTF-8 bytes). `toString()` redacts both fields.
- Verifies current password, rejects identical password, updates BCrypt hash, increments `token_version`, revokes all refresh families in Redis, clears refresh cookie, records `PASSWORD_CHANGED`.

### 5.7 Email Verification & Resend (`POST /api/auth/verify-email`, `/resend-verification`)
- Tokens are 32 random bytes (Base64URL), stored strictly as SHA-256 hashes with `24h` expiry.
- `verify-email` atomically consumes active token (`consumeActiveToken`) and sets `email_verified=true`. Reused/expired/invalid tokens return `400 INVALID_VERIFICATION_TOKEN`.
- `resend-verification` locks the user row (`findByIdForUpdate`), invalidates prior active tokens, inserts a new token + outbox row atomically (`REQUIRES_NEW`), and always returns a uniform `202` response regardless of account existence or status.

### 5.8 Forgot Password & Password Reset (`POST /api/auth/forgot-password`, `/reset-password`)
- `forgot-password` always returns uniform `202` (unknown, disabled, and active accounts). For enabled accounts, invalidates active reset tokens, persists a SHA-256 hashed token (`30m` expiry), and enqueues an encrypted outbox record.
- `reset-password` (`ResetPasswordRequest`: `toString()` redacted) atomically consumes active token, re-checks `user.isEnabled()`, updates BCrypt hash, increments `token_version`, revokes all refresh families, preserves `email_verified`, clears refresh cookie, and records `PASSWORD_RESET_SUCCESS`.

### 5.9 Admin User Management (`/api/admin/users/**`)
- Requires `ROLE_ADMIN` (enforced by both `SecurityConfig` and `@PreAuthorize("hasRole('ADMIN')")`).
- Prevents self-disable/self-demotion and last-active-admin removal using concurrency-safe locking (`409` on violation, audited as `ADMIN_ACTION_DENIED`).
- Status/role changes increment `token_version` and revoke refresh families on disable.

### 5.10 Transactional Email Outbox (`EmailOutboxService` + `EmailOutboxWorker`)
```mermaid
stateDiagram-v2
    [*] --> PENDING : Enqueued in DB tx\n(AES-256-GCM encrypted payload)
    PENDING --> PROCESSING : Atomic claim + UUID claimToken\n+ locked_until lease
    PROCESSING --> DEAD_LETTER : expires_at <= now\n(TOKEN_EXPIRED, payload & claim wiped)
    PROCESSING --> SENT : Dispatch succeeded outside DB tx\n(payload & claim wiped)
    PROCESSING --> PENDING : Transient failure < maxAttempts\n(bounded exp. backoff, claim wiped)
    PROCESSING --> DEAD_LETTER : Permanent failure\n(OutboxPayloadException / UnsupportedOutboxMessageException)\nor maxAttempts reached\n(payload & claim wiped)
    PROCESSING --> PENDING : recoverStaleLocks()\n(locked_until <= now, claim wiped)
```
- **Encryption:** AES-256-GCM (12-byte random IV, 128-bit tag). In `prod`, `AUTH_EMAIL_OUTBOX_ENCRYPTION_KEY` (≥32 bytes, distinct from trimmed `JWT_SECRET`) is required at startup by `ProductionConfigValidator` and `EmailOutboxCryptoService`.
- **Key Rotation:** Drain pending outbox rows before rotating `AUTH_EMAIL_OUTBOX_ENCRYPTION_KEY`; rotating invalidates decryption of previously encrypted in-flight rows.
- **Retention Cleanup:** `@Scheduled` `purgeOldTerminalMessages()` deletes only `SENT` (> `30d`) and `DEAD_LETTER` (> `90d`) rows; never touches `PENDING` or `PROCESSING`.

---

## 6. Default Rate Limits (`RateLimitProperties` / `application.properties`)

| Endpoint | Max Requests | Window |
| :--- | :--- | :--- |
| `/api/auth/login` | `20` | `1m` |
| `/api/auth/register` | `5` | `5m` |
| `/api/auth/refresh` | `30` | `1m` |
| `/api/auth/resend-verification` | `3` | `5m` |
| `/api/auth/forgot-password` | `3` | `15m` |
| `/api/auth/verify-email` | `10` | `5m` |
| `/api/auth/reset-password` | `5` | `15m` |
| `/api/auth/change-password` | `10` | `5m` |
| `/api/admin/**` | `60` | `1m` |

---

## 7. Verification Status & Known Limitations

### Verified
- **Automated Maven Suite (Phase 3.2 / Phase 4):** `mvn -f services/auth-service/pom.xml test` → `168` run, `0` failures, `0` errors, `0` skipped (`BUILD SUCCESS`).
- **Live Docker Runtime E2E (Phase 5, PostgreSQL `17.12` + Redis `7` + Auth Service `prod` + NGINX `1.27`):**
  - Flyway `V1`–`V8` applied cleanly in `circleup.auth`; `V8` `CHECK` constraints enforced live.
  - Register (`201`), Login valid (`200`) / invalid (`401`), `/api/auth/me` valid (`200`) / missing (`401`) / invalid (`401`), Refresh missing-origin (`403`), Refresh rotation (`200`), Reuse detection + family revocation (`401`), Logout (`204`) + post-logout refresh (`401`), Uniform `202` forgot/resend, Redis rate limit (`429`), Gateway security headers & blocked routes (`404`/`503`), Audit log recording (`9` event types).
  - Outbox `@Scheduled` worker retried, moved rows to `DEAD_LETTER` after `max_attempts`, wiped `encrypted_payload` and `claim_token`, and logged zero secrets/tokens.

### Known Limitations
- **Live SMTP delivery:** Not verified against an external SMTP relay (`AUTH_MAIL_ENABLED=false` in isolated Docker tests).
- **Multi-replica PostgreSQL contention:** Verified single-replica against PostgreSQL `17.12`; multi-replica concurrency verified on H2 (`MODE=PostgreSQL`).
- **At-least-once delivery window:** A worker crash after SMTP accepts a message and before `markSentIfOwned()` commits can re-send after lease recovery.
- **Unbounded retention `DELETE`:** `deleteTerminalMessagesOlderThan` deletes all matching terminal rows per status in one transaction.
