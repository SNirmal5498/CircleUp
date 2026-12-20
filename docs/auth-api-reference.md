# CircleUp Auth Service — API Reference

This reference documents every endpoint implemented in `services/auth-service` (`AuthController`, `AdminUserController`), along with Bootstrap Admin provisioning and Audit Logging. All payloads and error codes match the actual source code.

- **Base URL (via NGINX Gateway):** `http://localhost:8085`
- **Service internal port:** `8081`
- **Refresh cookie name:** `circleup_refresh_token` (`HttpOnly`, `SameSite=Lax`, `Path=/api/auth`, `Secure=true` in production / `false` in local HTTP dev)
- **Standard error envelope (`ApiErrorResponse`, ADR 0001):**

```json
{
  "timestamp": "2026-12-20T12:00:00Z",
  "status": 401,
  "error": "Unauthorized",
  "code": "INVALID_CREDENTIALS",
  "message": "Invalid email or password.",
  "path": "/api/auth/login",
  "details": [],
  "correlationId": "optional-x-request-id"
}
```

Field validation errors (`400`) populate `details` with `[{"field": "...", "message": "..."}]`.

---

## 1. Public Authentication Endpoints

### 1.1 Register User
- **Method & URL:** `POST /api/auth/register`
- **Purpose:** Creates a new `ROLE_USER` account (`emailVerified=false`, `tokenVersion=0`), queues an encrypted verification email in `auth.email_outbox` inside the same DB transaction, returns a Bearer access JWT, and sets the `circleup_refresh_token` cookie.
- **Auth:** Public (ignores client-supplied roles; always assigns `ROLE_USER`).
- **Headers:** `Content-Type: application/json`
- **Validation:** `email` required, valid email, max 255 chars; `password` required, 8–72 chars, max 72 UTF-8 bytes.
- **Request:**

```json
{
  "email": "member@example.com",
  "password": "StrongPassword!123"
}
```

- **Response (`201 Created`) + `Set-Cookie: circleup_refresh_token=...; Path=/api/auth; HttpOnly; SameSite=Lax; Secure`:**

```json
{
  "accessToken": "<jwt-access-token>",
  "tokenType": "Bearer",
  "expiresInSeconds": 900,
  "user": {
    "id": "11111111-1111-1111-1111-111111111111",
    "email": "member@example.com",
    "roles": ["ROLE_USER"]
  }
}
```

- **Errors:** `400` (validation error), `409` (email already registered), `429` (rate limit exceeded), `503` (Redis/rate-limiter or refresh store unavailable).

### 1.2 Login
- **Method & URL:** `POST /api/auth/login`
- **Purpose:** Authenticates credentials using BCrypt, checks brute-force lockout and `enabled` flag, returns a Bearer access JWT, and sets `circleup_refresh_token`.
- **Auth:** Public.
- **Headers:** `Content-Type: application/json`
- **Validation:** `email` required, valid email, max 255 chars; `password` required, max 72 chars / 72 UTF-8 bytes.
- **Request:**

```json
{
  "email": "member@example.com",
  "password": "StrongPassword!123"
}
```

- **Response (`200 OK`) + `Set-Cookie: circleup_refresh_token=...`:** Same `AuthResponse` JSON structure as `/register`.
- **Errors:** `400` (validation error), `401` (`INVALID_CREDENTIALS`), `403` (account disabled), `429` (rate limit or brute-force cooldown), `503` (Redis unavailable).

### 1.3 Get Current User
- **Method & URL:** `GET /api/auth/me`
- **Purpose:** Returns the authenticated caller's UUID and roles derived strictly from the validated JWT `SecurityContext`.
- **Auth:** `Authorization: Bearer <accessToken>` required.
- **Response (`200 OK`):**

```json
{
  "id": "11111111-1111-1111-1111-111111111111",
  "roles": ["ROLE_USER"]
}
```

- **Errors:** `401` (`UNAUTHORIZED`, `TOKEN_EXPIRED`, `INVALID_TOKEN`, `TOKEN_REVOKED`), `503` (`AUTH_REVOCATION_UNAVAILABLE`).

### 1.4 Refresh Token
- **Method & URL:** `POST /api/auth/refresh`
- **Purpose:** Atomically rotates the opaque refresh token in Redis (Lua script) within its token family, reloads authoritative user `enabled`/`role`/`tokenVersion` from PostgreSQL, returns a new access JWT, and replaces the cookie. Reusing an already-rotated token revokes the entire token family (`REFRESH_TOKEN_REUSE_DETECTED`).
- **Auth:** `Cookie: circleup_refresh_token=<opaque-token>` (no Bearer JWT required).
- **Required Headers:** `Origin` (or `Referer`) matching `AUTH_ALLOWED_ORIGINS` (required in production when `AUTH_REQUIRE_ORIGIN_HEADER=true`).
- **Request Body:** None.
- **Response (`200 OK`) + rotated `Set-Cookie: circleup_refresh_token=...`:** `AuthResponse` JSON.
- **Errors:** `401` (`INVALID_REFRESH_TOKEN`, clears cookie), `403` (`FORBIDDEN_ORIGIN`), `429` (rate limit), `503` (Redis unavailable — fail closed).

### 1.5 Logout
- **Method & URL:** `POST /api/auth/logout`
- **Purpose:** Revokes the refresh-token family associated with the cookie in Redis and clears `circleup_refresh_token` (`Max-Age=0`). Does **not** increment `token_version` or invalidate unrelated access tokens.
- **Auth:** Cookie-based (succeeds safely even if cookie is already absent/expired).
- **Required Headers:** `Origin` (or `Referer`) matching `AUTH_ALLOWED_ORIGINS`.
- **Response (`204 No Content`) + cleared `Set-Cookie: circleup_refresh_token=; Max-Age=0; ...`**
- **Errors:** `403` (`FORBIDDEN_ORIGIN`), `503` (Redis unavailable).

---

## 2. Email Verification & Password Management

### 2.1 Verify Email
- **Method & URL:** `POST /api/auth/verify-email`
- **Purpose:** Atomically consumes a single-use SHA-256 hashed verification token (24h expiry) and marks `auth.users.email_verified = true`.
- **Auth:** Public.
- **Request:**

```json
{
  "token": "<raw-verification-token>"
}
```

- **Response (`200 OK`):** `MessageResponse` JSON (`{"message": "..."}`).
- **Errors:** `400` (`INVALID_VERIFICATION_TOKEN` for invalid/expired/reused token, or validation error), `429` (rate limit).

### 2.2 Resend Verification Email
- **Method & URL:** `POST /api/auth/resend-verification`
- **Purpose:** Under a pessimistic row lock (`findByIdForUpdate`), invalidates prior active verification tokens and enqueues a new token + encrypted outbox email in the same transaction.
- **Auth:** Public.
- **Request:**

```json
{
  "email": "member@example.com"
}
```

- **Response (`202 Accepted`):** Always uniform regardless of whether the email exists, is verified, or is unverified:

```json
{
  "message": "If an unverified account exists for this email, a verification link has been sent."
}
```

- **Errors:** `400` (validation error), `429` (rate limit exceeded), `503` (rate limiter or email delivery/enqueue unavailable).

### 2.3 Forgot Password
- **Method & URL:** `POST /api/auth/forgot-password`
- **Purpose:** Queues a single-use SHA-256 hashed password reset token (30m expiry) via the encrypted outbox for eligible active accounts.
- **Auth:** Public.
- **Request:**

```json
{
  "email": "member@example.com"
}
```

- **Response (`202 Accepted`):** Always uniform to prevent account enumeration:

```json
{
  "message": "If an eligible account exists for this email, a password reset link has been sent."
}
```

- **Errors:** `400` (validation error), `429` (rate limit exceeded), `503` (rate limiter unavailable).

### 2.4 Reset Password
- **Method & URL:** `POST /api/auth/reset-password`
- **Purpose:** Atomically consumes the reset token (re-checking `user.isEnabled()`), updates the BCrypt password hash, increments `token_version`, revokes all refresh-token families, syncs Redis, and clears the refresh cookie. Does not alter `email_verified`.
- **Auth:** Public (token-based).
- **Request:**

```json
{
  "token": "<raw-reset-token>",
  "newPassword": "NewStrongPassword!456"
}
```

- **Response (`200 OK`) + cleared `Set-Cookie`:**

```json
{
  "message": "Password has been reset successfully. Please sign in with your new password."
}
```

- **Errors:** `400` (`INVALID_RESET_TOKEN` or validation error), `429` (rate limit), `503` (Redis unavailable).

### 2.5 Change Password
- **Method & URL:** `POST /api/auth/change-password`
- **Purpose:** Verifies `currentPassword`, rejects identical password, updates BCrypt hash, increments `token_version`, revokes all refresh-token families, syncs Redis, and clears the refresh cookie. User ID comes strictly from the JWT `SecurityContext`.
- **Auth:** `Authorization: Bearer <accessToken>` required.
- **Required Headers:** `Content-Type: application/json`, `Origin` (or `Referer`) matching `AUTH_ALLOWED_ORIGINS`.
- **Request:**

```json
{
  "currentPassword": "OldPassword!123",
  "newPassword": "NewStrongPassword!456"
}
```

- **Response (`200 OK`):** `ChangePasswordResponse` (`{"message": "..."}`).
- **Errors:** `400` (validation error or same password), `401` (`INVALID_CREDENTIALS`, `UNAUTHORIZED`, `TOKEN_EXPIRED`, `TOKEN_REVOKED`), `403` (`FORBIDDEN_ORIGIN`), `429` (rate limit), `503` (`AUTH_REVOCATION_UNAVAILABLE` or Redis unavailable).

---

## 3. Admin User Management (`ROLE_ADMIN` Only)

All `/api/admin/users/**` endpoints require `Authorization: Bearer <accessToken>` with `ROLE_ADMIN` (`@PreAuthorize("hasRole('ADMIN')")`). Unauthenticated requests return `401`; non-admin callers return `403`.

### 3.1 List Users
- **Method & URL:** `GET /api/admin/users`
- **Query Params:** `email` (optional), `enabled` (optional boolean), `role` (optional: `ROLE_USER` or `ROLE_ADMIN`), `page` (default `0`), `size` (default `20`), `sort` (default `desc`, sorts by `createdAt`).
- **Response (`200 OK`):**

```json
{
  "items": [
    {
      "id": "11111111-1111-1111-1111-111111111111",
      "email": "member@example.com",
      "role": "ROLE_USER",
      "enabled": true,
      "emailVerified": true,
      "createdAt": "2026-12-20T10:00:00Z",
      "updatedAt": "2026-12-20T10:05:00Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1,
  "hasNext": false,
  "hasPrevious": false
}
```

- **Errors:** `400` (invalid filter/pagination), `401`, `403`, `429`, `503`.

### 3.2 Get User Details
- **Method & URL:** `GET /api/admin/users/{id}`
- **Response (`200 OK`):** Single `AdminUserResponse` object (never exposes password hashes or tokens).
- **Errors:** `401`, `403`, `404` (`USER_NOT_FOUND`), `429`, `503`.

### 3.3 Update User Status
- **Method & URL:** `PATCH /api/admin/users/{id}/status`
- **Purpose:** Enables or disables an account. Disabling revokes all refresh-token families, increments `token_version`, and syncs `"DISABLED"` to Redis immediately. Protects against self-lockout and disabling the last active admin (concurrency-safe).
- **Request:** `{"enabled": false}`
- **Response (`200 OK`):** Updated `AdminUserResponse`.
- **Errors:** `400`, `401`, `403`, `404`, `409` (admin safety guard violated), `429`, `503`.

### 3.4 Update User Role
- **Method & URL:** `PATCH /api/admin/users/{id}/role`
- **Purpose:** Changes a user's platform role (`ROLE_USER` ↔ `ROLE_ADMIN`), increments `token_version`, and syncs Redis. Prevents self-demotion and last-active-admin removal.
- **Request:** `{"role": "ROLE_ADMIN"}`
- **Response (`200 OK`):** Updated `AdminUserResponse`.
- **Errors:** `400` (invalid role), `401`, `403`, `404`, `409` (safety guard violated), `429`, `503`.

---

## 4. Bootstrap Admin (Non-HTTP Startup Mechanism)

There is **no** public admin registration or role-promotion HTTP endpoint. Initial `ROLE_ADMIN` provisioning is handled exclusively by `AdminBootstrapService` at application startup:

- Disabled by default (`AUTH_BOOTSTRAP_ADMIN_ENABLED=false`).
- Credentials come solely from `AUTH_BOOTSTRAP_ADMIN_EMAIL` and `AUTH_BOOTSTRAP_ADMIN_PASSWORD`.
- Idempotent and safe against concurrent startup; BCrypt-hashes password; records `ADMIN_BOOTSTRAP_COMPLETED` audit event; never logs credentials.
- Disable `AUTH_BOOTSTRAP_ADMIN_ENABLED` immediately after initial provisioning.

---

## 5. Audit Logs (Internal Persistence — No HTTP Endpoint)

There is currently **no REST API endpoint** for querying audit logs. Security events are persisted internally to `auth.audit_logs` by `AuthAuditService` (`V4__add_auth_audit_logs.sql`).

Recorded `AuthAuditEventType` values:
`USER_REGISTERED`, `LOGIN_SUCCESS`, `LOGIN_FAILURE`, `LOGOUT_SUCCESS`, `REFRESH_TOKEN_SUCCESS`, `REFRESH_TOKEN_REUSE_DETECTED`, `PASSWORD_CHANGED`, `PASSWORD_RESET_REQUESTED`, `PASSWORD_RESET_SUCCESS`, `EMAIL_VERIFICATION_SUCCESS`, `EMAIL_VERIFICATION_FAILURE`, `EMAIL_VERIFICATION_RESENT`, `ACCOUNT_DISABLED_LOGIN_ATTEMPT`, `RATE_LIMIT_EXCEEDED`, `ADMIN_USER_LISTED`, `ADMIN_USER_DETAILS_VIEWED`, `ADMIN_USER_ENABLED`, `ADMIN_USER_DISABLED`, `ADMIN_USER_ROLE_CHANGED`, `ADMIN_ACTION_DENIED`, `ADMIN_BOOTSTRAP_COMPLETED`, `TOKEN_VERSION_INCREMENTED`.

Columns stored: `id`, `user_id`, `event_type`, `outcome`, `event_timestamp`, `correlation_id`, `source_ip`, `user_agent`, `metadata` (no plaintext passwords, JWTs, or tokens).
