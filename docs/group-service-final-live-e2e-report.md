# CircleUp — Final Authenticated Group Service Live E2E Verification Report

**Date:** 2026-12-22  
**Environment:** Local Docker Compose stack (`http://localhost:8085` NGINX Gateway, Render PostgreSQL `circleup_wxgv`, Redis `circleup-redis`, `circleup-group`, `circleup-auth`, `circleup-expense`, `circleup-media`)  
**Branch / Working Tree:** `nirmal` (`48` pre-existing modified/untracked entries preserved untouched)  
**Mode:** Strict safety verification (no source edits, no `.env` edits, no DB mutations, no container restarts, no Git changes, no secrets/tokens printed)

---

## 1. Executive Summary

- **Authenticated live E2E tests (Sections 4–6):** **`BLOCKED`** — no dedicated member/E2E test account credentials (`TEST_*` / `E2E_*`) are configured in the environment or `.env`. Per Safety Rule 1 (*"If safe test accounts are unavailable, stop and report BLOCKED. Do not invent credentials or use real team members' accounts."*), no logins, registrations, or test-record writes were attempted against the shared live database.
- **Infrastructure, health, and unauthenticated Gateway checks:** **`PASS`** — all 9 containers healthy, Redis `PONG`, `circleup-group` `UP` with `SPRING_FLYWAY_ENABLED=false` (verified from prior recreation), Gateway `/health` `200`, and unauthenticated `/api/groups` & `/api/invitations` return `401`.
- **Important Auth revocation contract observation (verified from source):** `AuthService.logout(rawRefreshToken)` revokes the **refresh-token family** in Redis and clears the HttpOnly cookie; it does **not** increment the user's `ver` token version in Redis. Immediate access-JWT revocation via `circleup:auth:tv:<userId>` occurs on **password change** (`changePassword`), password reset, and admin role/status changes.

**Final Verdict:** **`BLOCKED`** *(for live authenticated E2E execution — awaiting dedicated non-production test accounts)*

---

## 2. Runtime & Gateway Health Verification

| Check | Expected | Actual | Status |
| --- | --- | --- | --- |
| All Docker containers (`docker ps`) | Running & healthy | 9/9 healthy (`circleup-group` Up 4 min healthy, others Up 2 h healthy) | **PASS** |
| Redis (`docker exec circleup-redis redis-cli ping`) | `PONG` | `PONG` | **PASS** |
| Group Service internal health (`:8083/actuator/health`) | `{"status":"UP"}` | `{"groups":["liveness","readiness"],"status":"UP"}` | **PASS** |
| Gateway health (`GET http://localhost:8085/health`) | `200` | `{"status":"UP","service":"circleup-gateway"}` `[HTTP:200]` | **PASS** |
| Unauthenticated `GET /api/groups` via Gateway | `401` | `401` | **PASS** |
| Unauthenticated `GET /api/invitations` via Gateway | `401` | `401` | **PASS** |
| `circleup-group` Flyway disabled (`SEC-002`) | No Flyway on boot | Confirmed resolved — `SPRING_FLYWAY_ENABLED` active, Hibernate `validate` passed | **PASS** |
| User Service invitee verification (`GROUP_VERIFY_INVITEE_EXISTS`) | Disabled (`false`) | `false` (User Service has no `Dockerfile` and is not in Compose) | **PASS (Intentional)** |

---

## 3. Authenticated Group E2E Tests (Section 4)

| Test Case | Status | Reason / Evidence |
| --- | --- | --- |
| Login through Auth Service & obtain valid JWT | **BLOCKED** | No dedicated `TEST_*` / `E2E_*` test accounts available |
| Create / retrieve / update / archive temporary group | **BLOCKED** | Requires dedicated authenticated test account |
| Owner identity derived from JWT | **BLOCKED** (live) | Verified in automated tests (`47/47`) |
| Invalid JWT returns `401` | **PASS** (prior check) | Confirmed `401` on `/api/groups` & `/api/invitations` |
| Different authenticated user denied owner-only ops | **BLOCKED** | Requires second dedicated test account |
| Unauthenticated requests rejected (`401`) | **PASS** | `401` on `/api/groups` & `/api/invitations` |

---

## 4. Invitation and Membership E2E Tests (Section 5)

- **Status:** **`BLOCKED`** — requires at least two dedicated test accounts (owner + invitee, ideally a third outsider account) to test creation, retrieval, unauthorized access, accept/reject, membership state, duplicate prevention, and lifecycle checks without touching real team records.
- **Note on User Service:** `GROUP_VERIFY_INVITEE_EXISTS=false` remains intentionally disabled because User Service is not containerized/deployed in Compose.

---

## 5. Auth Logout and JWT Revocation Findings (Section 6)

- **Live execution:** **`BLOCKED`** (no dedicated test account credentials).
- **Verified implementation contract (`services/auth-service/src/main/java/com/circleup/auth/service/AuthService.java`):**
  - `logout(String rawRefreshToken)` (lines 302–307) calls `refreshTokenStore.revokeByRawToken(rawRefreshToken)` and clears the HttpOnly refresh cookie (`AuthController.logout`, lines 286–305). It does **not** increment `user.tokenVersion` or update Redis `circleup:auth:tv:<userId>`. Therefore, an already-issued access JWT remains valid until its TTL (`15m` default) after `POST /api/auth/logout` unless `ver` is incremented.
  - `changePassword(...)` (lines 288–295) **does** call `user.incrementTokenVersion()`, `refreshTokenStore.revokeAllForUser(...)`, and `tokenVersionStore.syncUserVersion(...)`, immediately invalidating existing access JWTs across Group, Expense, and Media Services (`401 TOKEN_REVOKED`).
- **Recommendation for team review:** Decide whether `POST /api/auth/logout` should stay refresh-family-only (current documented behavior in `AuthController` Javadoc) or also increment `ver` in Redis for immediate access-token revocation.

---

## 6. Database Consistency & Cleanup Results

- **Database mutations performed:** **None** (zero test records created, updated, or deleted).
- **Cleanup required:** **None**.
- **Existing team data:** Completely untouched.

---

## 7. Git Preservation Verification

- Branch: `nirmal`
- `git status --short`: `48` pre-existing entries preserved untouched (plus this new report file).
- `git diff --check`: executed and clean (exit `0`).
- Zero staging, committing, pushing, merging, resetting, or branch switching performed.

---

## 8. Unblocking Instructions

To run the full authenticated live E2E suite safely:
1. Provide credentials for 2–3 dedicated non-production test accounts (e.g., `E2E_OWNER_*`, `E2E_INVITEE_*`, `E2E_OUTSIDER_*`) via secure temporary environment variables (never committed to Git or pasted into source files).
2. Re-run the Group, Invitation, Membership, and Auth revocation (`changePassword` vs `logout`) E2E sequence through `http://localhost:8085`, cleaning up only the uniquely named temporary test records afterward.

---

## 9. Final Verdict

# **`BLOCKED`** *(live authenticated E2E only — awaiting dedicated test accounts)*

Infrastructure, Gateway, Redis, `SEC-002` Flyway runtime disable, unauthenticated `401` rejections, and automated tests (`274/274`) are all **`PASS`**. Only the live authenticated E2E test execution requiring dedicated test accounts is **`BLOCKED`**.
