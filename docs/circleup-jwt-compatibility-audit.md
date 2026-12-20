# CircleUp — Cross-Microservice JWT Compatibility Audit

**Audit Type:** Read-Only Architecture & Security Compatibility Audit
**Branch Audited:** `nirmal` (`c650157`) — *note: `develop` (`3106694`) additionally contains the reconciled Gateway routes (`/api/admin/`, `/api/media`) and Compose definitions for `minio` + `media-service`.*
**Authoritative Contract:** `services/auth-service` (`HS256`, `iss=circleup-auth-service`, `tokenType="ACCESS"`, `sub` UUID, `roles`, `jti`, `iat`, `exp`, `ver`, Redis key `circleup:auth:tv:<userId>`).

---

## A. Executive Summary

- **Overall JWT Integration Status:** **PARTIAL (Not Ready for Production)**
- **Total Services Audited:** `11`
- **Fully Compatible (`PASS`):** `1` (`auth-service`)
- **Partially Compatible (`PARTIAL`):** `1` (`media-service`)
- **With Critical/Blocking Issues (`FAIL`):** `3` (`user-service`, `group-service`, `expense-service`)
- **Not Implemented (`NOT IMPLEMENTED`):** `6` (`event-service`, `rule-service`, `location-service`, `notification-service`, `report-service`, `call-service`)

---

## B. Service-by-Service Audit Table

| Service | Implementation Status | JWT Validation | Claim Compatibility | Token Revocation | Role Authorization | Gateway Integration | Tests | Overall Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Auth Service** | PASS | PASS | PASS (`tokenType`, `iss`, `sub`, `roles`, `ver`, `jti`, `iat`, `exp`) | PASS (`circleup:auth:tv:<userId>`, PG backfill, `503`) | PASS (`@PreAuthorize("hasRole('ADMIN')")`) | PASS (on `develop`; `/api/admin/` missing on `nirmal`) | PASS (`169/169`) | **PASS** |
| **Media Service** | PASS | PARTIAL (validates HS256, `iss`, `exp`, `tokenType="ACCESS"`, `sub` non-blank) | PARTIAL (ignores `ver` claim; does not enforce UUID format on `sub`) | **FAIL** (no Redis / no `ver` check) | PARTIAL (requires authenticated JWT; group membership check pending Group API) | PASS (on `develop`; `503` placeholder on `nirmal`) | NOT VERIFIED (not re-run in this audit) | **PARTIAL** |
| **User Service** | PASS | **FAIL** (`permitAll()` on `/api/users/**`) | **FAIL** (no JWT parser) | **FAIL** (no Redis) | **FAIL** (no subject-ownership check) | PARTIAL (`/api/users` wired; no Compose service yet) | NOT VERIFIED | **FAIL** |
| **Group Service** | PASS | **FAIL** (`permitAll()` on `/api/groups/**`, `/api/invitations/**`) | **FAIL** (no JWT parser) | **FAIL** (no Redis) | **FAIL** (caller identity unverified) | PARTIAL (`/api/groups`, `/api/invitations` wired; no Compose service yet) | NOT VERIFIED | **FAIL** |
| **Expense Service** | PARTIAL | **FAIL** (no `spring-boot-starter-security` in `pom.xml`) | **FAIL** (no JWT parser) | **FAIL** (no Redis) | **FAIL** (all `/api/expenses/**` unprotected) | **FAIL** (no Gateway route) | NOT VERIFIED | **FAIL** |
| **Event Service** | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | **NOT IMPLEMENTED** |
| **Rule Service** | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | **NOT IMPLEMENTED** |
| **Location Service** | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | **NOT IMPLEMENTED** |
| **Notification Service** | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | **NOT IMPLEMENTED** |
| **Report Service** | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | **NOT IMPLEMENTED** |
| **Call Service** | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | NOT IMPLEMENTED | **NOT IMPLEMENTED** |

---

## C. Critical Findings

### 1. **Critical** — User Service Allows Unauthenticated Access to All Profile Endpoints
- **Service:** `user-service` (Agent 2)
- **Location:** `services/user-service/src/main/java/com/circleup/user_service/config/SecurityConfig.java:53`
- **Problem:** `.requestMatchers("/api/users/**").permitAll()` with no JWT filter and no `jjwt` or Redis dependency in `pom.xml`.
- **Impact:** Any client (via Gateway or directly) can read/create/update any user profile without a JWT or ownership check.
- **Recommended Fix:** Implement HS256 JWT validation per `docs/shared-jwt-integration.md`, remove `permitAll()` on `/api/users/**`, enforce `sub == path userId` on writes, and check `circleup:auth:tv:<userId>` (read-only).

### 2. **Critical** — Group Service Allows Unauthenticated Access & Unverified Caller Identity
- **Service:** `group-service` (Agent 2)
- **Location:** `services/group-service/src/main/java/com/circleup/group_service/config/SecurityConfig.java:45`
- **Problem:** `.requestMatchers("/api/groups/**", "/api/invitations/**").permitAll()` with no JWT filter and no `jjwt` or Redis dependency.
- **Impact:** Caller identities are unverified; ownership and invitation checks are structural, not cryptographic.
- **Recommended Fix:** Implement HS256 JWT validation, remove both `permitAll()` rules, derive acting/owner user ID strictly from validated JWT `sub`, and add read-only Redis `ver` check.

### 3. **Critical** — Expense Service Has Zero Authentication or Security Dependency
- **Service:** `expense-service` (Agent 3)
- **Location:** `services/expense-service/pom.xml` & `services/expense-service/src/main/java/com/circleup/expense/api/ExpenseController.java:18-60`
- **Problem:** No `spring-boot-starter-security`, no JWT validation, no Redis, and no Gateway route.
- **Impact:** If deployed or reached directly, all `/api/expenses/**` endpoints are completely open.
- **Recommended Fix:** Add Spring Security + stateless HS256 JWT validation + read-only `circleup:auth:tv:<userId>` revocation check + group membership authorization before exposing via Gateway.

### 4. **High** — Media Service Does Not Validate JWT `ver` Claim (Revocation Bypass)
- **Service:** `media-service` (Agent 4)
- **Location:** `services/media-service/src/main/java/com/circleup/media/security/JwtValidationService.java:24-116` & `services/media-service/pom.xml`
- **Problem:** Validates HS256, `iss`, `exp`, `tokenType="ACCESS"`, `sub`, and `roles`, but never checks the `ver` claim against Redis `circleup:auth:tv:<userId>`.
- **Impact:** Access tokens revoked by password change, password reset, role change, or admin disable remain accepted by Media Service for up to 15 minutes.
- **Recommended Fix:** Add read-only Redis token-version validation (`circleup:auth:tv:<userId>`) returning `401 TOKEN_REVOKED` on mismatch/`DISABLED` and `503 AUTH_REVOCATION_UNAVAILABLE` on Redis failure.

### 5. **Medium** — Media Service Collapses All JWT Errors to Generic `401 UNAUTHORIZED`
- **Service:** `media-service` (Agent 4)
- **Location:** `services/media-service/src/main/java/com/circleup/media/security/JwtAuthenticationFilter.java:68-70` & `SecurityConfig.java:46-54`
- **Problem:** Expired, malformed, invalid-signature, and wrong-`tokenType` tokens all return `UNAUTHORIZED` instead of `TOKEN_EXPIRED` / `INVALID_TOKEN`. Also does not enforce UUID format on `sub`.
- **Impact:** Clients cannot reliably distinguish expired tokens (eligible for refresh) from invalid/revoked tokens.
- **Recommended Fix:** Propagate distinct ADR 0001 error codes (`TOKEN_EXPIRED`, `INVALID_TOKEN`, `TOKEN_REVOKED`, `AUTH_REVOCATION_UNAVAILABLE`) matching Auth Service.

### 6. **Low** — Deprecated `@NonNull` in Media Service
- **Service:** `media-service` (Agent 4)
- **Location:** `services/media-service/src/main/java/com/circleup/media/security/JwtAuthenticationFilter.java:10`
- **Problem:** Uses `org.springframework.lang.NonNull` instead of `org.jspecify.annotations.NonNull`.
- **Recommended Fix:** Replace with `org.jspecify.annotations.NonNull` during next Media update.

### 7. **Note (Branch Drift)** — `nirmal` vs `develop` Gateway Config
- On `nirmal` (`c650157`), `gateway/nginx/conf.d/default.conf.template` lacks `/api/admin/` and still has `/api/media` as `return 503;`. Both are already resolved on `develop` (`3106694`).

---

## D. Cross-Service Contract Gaps (Team-Level Decisions)

1. **Cold Redis cache miss in downstream services:** Only Auth Service can query `auth.users` to backfill `circleup:auth:tv:<userId>` after a Redis flush/restart. The team must decide whether downstream services fail closed (`401`/`503`) on cache miss or call an internal Auth Service endpoint.
2. **Service-to-service (M2M) authentication:** No internal service identity / M2M token standard is defined yet (e.g., for Media → Group membership checks or Auth → User profile sync).
3. **Symmetric HS256 secret distribution:** All services currently share `CIRCLEUP_JWT_SECRET`. Consider rotating to asymmetric RS256/Ed25519 + JWKS in a future hardening phase so downstream services cannot mint tokens.
4. **Shared error-code alignment:** Standardize `TOKEN_EXPIRED`, `INVALID_TOKEN`, `TOKEN_REVOKED`, `FORBIDDEN`, and `AUTH_REVOCATION_UNAVAILABLE` across all services so frontend refresh interceptors work uniformly.

---

## E. Integration Readiness

- **Local integration:** **READY** (Auth + Media JWT parsing work; User/Group/Expense are temporarily open)
- **Docker Compose integration:** **PARTIAL** (Auth, Redis, MinIO, Media, Gateway wired on `develop`; User/Group/Expense lack Compose services/Dockerfiles)
- **Staging deployment:** **NOT READY** until User, Group, and Expense enforce JWT authentication and Media validates `ver`
- **Production deployment:** **NOT READY**

---

## F. Recommended Fix Order

1. **Agent 2 (`user-service`, `group-service`):** Remove `permitAll()`, enforce HS256 JWT validation (`tokenType="ACCESS"`, `iss`, `exp`, UUID `sub`), enforce ownership/role checks from `sub`, add read-only Redis `ver` check.
2. **Agent 3 (`expense-service`):** Add Spring Security + HS256 JWT validation + read-only Redis `ver` check + group authorization; add Gateway route once ready.
3. **Agent 4 (`media-service`):** Add read-only Redis `ver` check (`circleup:auth:tv:<userId>`), UUID check on `sub`, and distinct `TOKEN_EXPIRED` / `INVALID_TOKEN` / `TOKEN_REVOKED` / `503` responses.
4. **Team (Agents 1–4):** Agree on downstream cold-cache miss behavior and internal M2M authentication contract, and add JWT security tests covering expired/bad-signature/wrong-`tokenType`/revoked/`503` cases in every service.
5. **Agent 1 (Shared Infra):** Ensure staging/production deploys from `develop` (`3106694`) where `/api/admin/` and `/api/media` are reconciled.
