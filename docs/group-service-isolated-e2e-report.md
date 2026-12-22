# CircleUp — Isolated Authenticated E2E Environment & Final Verification Report

**Date:** 2026-12-22  
**Project Root:** `D:\FSD_Group_Project\CircleUp`  
**Branch / HEAD:** `nirmal` (`0987d55 Merge pull request #15 from SNirmal5498/nirmal`)  
**Mode:** Fully isolated disposable E2E stack (`circleup-e2e`) — zero connections to Render PostgreSQL, `circleup-redis`, `circleup-net`, or existing CircleUp containers. Zero secrets/JWTs/passwords/cookies printed or stored.

---

## 1. Executive Summary

The authenticated live E2E blocker is **RESOLVED** using a fully isolated, disposable Docker Compose test environment (`tests/e2e/compose.e2e.yml` + `tests/e2e/run-e2e.ps1`). All **57/57** authenticated E2E assertions covering Auth Service, NGINX API Gateway, Redis token-version revocation, Group Service CRUD/lifecycle, Invitation accept/reject/archive-cascade, Membership authorization, Logout/Refresh revocation, and immediate `change-password` JWT revocation **PASSED**.

In addition, **Auth Service Maven tests (`169/169`)** passed cleanly (`BUILD SUCCESS`), bringing the combined verified session total to **`498/498`** tests and assertions (`0` failures, `0` errors).

Two real minor defects were uncovered during the initial E2E run (documented in Section 9, **not** auto-fixed per safety rules):
1. **`E2E-DEF-001` (Low):** `POST /api/invitations/{id}/accept` and `/reject` return **`500 INTERNAL_ERROR`** instead of `415 Unsupported Media Type` (or accepting an empty `POST`) when called without `Content-Type: application/json`, because `GlobalExceptionHandler` has no `@ExceptionHandler(HttpMediaTypeNotSupportedException.class)`.
2. **`E2E-CONTRACT-001` (Informational / Contract Clarification):** `POST /api/auth/logout` revokes only the **refresh-token family** (returning `401` on subsequent `/api/auth/refresh`); existing access JWTs remain valid until TTL (`15m`) until `tokenVersion` (`ver`) is incremented (e.g., via `POST /api/auth/change-password`, which immediately causes Group Service to return **`401 TOKEN_REVOKED`**).

**Final Verdict:** **`READY`** *(with minor non-blocking follow-up `E2E-DEF-001` and optional future User Service / Option A DBA tasks noted separately)*

---

## 2. Test Architecture & Isolation Verification

- **Files created:**
  - `tests/e2e/compose.e2e.yml` — Compose project `circleup-e2e`, isolated bridge network `circleup-e2e-net`
  - `tests/e2e/init-schemas.sql` — creates empty `auth` and `group_service` schemas in disposable PostgreSQL
  - `tests/e2e/.env.example` — variable names only (no secrets)
  - `tests/e2e/README.md` — usage and isolation guarantees
  - `tests/e2e/run-e2e.ps1` — generates ephemeral cryptographic secrets in memory per run, runs 57 assertions, tears down `circleup-e2e` in `finally`
- **Services (reusing existing local images):**
  - `circleup-e2e-postgres` (`postgres:17.12-alpine3.24`, `tmpfs` data dir, DB `circleup_e2e`)
  - `circleup-e2e-redis` (`redis:7-alpine`, `tmpfs`, read-only rootfs)
  - `circleup-e2e-auth` (`circleup-auth-service:1.0`, `SPRING_PROFILES_ACTIVE=prod`, `sslmode=disable` on internal bridge only)
  - `circleup-e2e-group` (`circleup-group-service:1.0`, `SPRING_FLYWAY_ENABLED=true` for empty disposable DB bootstrap, `GROUP_VERIFY_INVITEE_EXISTS=false`)
  - `circleup-e2e-gateway` (`circleup-gateway:1.0`, host port **`127.0.0.1:18085:8080`** — zero collision with `:8085`)
- **Zero shared resources touched:** Did not connect to Render PostgreSQL, `circleup-redis`, `circleup-net`, existing `.env`, or any running CircleUp container.

---

## 3. Test Account Roles

Three temporary accounts were registered dynamically via `POST /api/auth/register` inside the disposable database only (random email suffixes, random passwords generated in memory, never printed or persisted):
- **Owner:** creates groups, updates/archives groups, invites members, tests logout & `change-password` revocation.
- **Invitee:** views, accepts, and rejects invitations; verifies membership access.
- **Outsider:** verifies `403` isolation on groups, members, and invitations.

---

## 4. Authenticated E2E Results (`57/57 PASSED`)

### Gateway & Unauthenticated Checks (`5/5`)
- `GET /health` → **`200`**
- `GET /actuator/health` → **`404`** (blocked externally)
- `GET /api/groups` (no JWT) → **`401`**
- `GET /api/invitations` (no JWT) → **`401`**
- `GET /api/groups` (malformed JWT) → **`401`**

### Authentication (`6/6`)
- Register `owner`, `invitee`, `outsider` → **`201`** (3/3)
- Login `owner`, `invitee`, `outsider` → **`200`** (3/3)

### Group CRUD & Authorization (`12/12`)
- Create group (owner) → **`201`**; `createdByUserId` derived from JWT; creator assigned `OWNER`
- Get group (owner) → **`200`**; outsider → **`403`**; missing group → **`404`**
- Update group (owner) → **`200`** (updated name persisted); outsider → **`403`**
- Blank group name → **`400`**
- List members (owner) → **`200`**; outsider → **`403`**

### Invitation & Membership Lifecycle (`23/23`)
- Invalid UUID `inviteeUserId` → **`400`**
- Create invitation (owner) → **`201`**, `status=PENDING`, `expiresAt` populated
- Duplicate pending invitation → **`409`**
- Get invitation: invitee **`200`**, owner **`200`**, outsider **`403`**
- Outsider cancel invitation → **`403`**; outsider accept invitation → **`403`**
- Accept invitation (invitee, JSON `{}` body) → **`200`**, `status=ACCEPTED`
- Double accept → **`409`**
- List members as new member → **`200`**, group has **2** members
- Last owner cannot leave → **`409`**
- Reject invitation (separate group, invitee, JSON `{}` body) → **`200`**, `status=DECLINED`, rejected invitee still **`403`** on group
- Archive group (owner) → **`200`**, `status=ARCHIVED`, pending invite auto-**`CANCELLED`**, update archived group → **`409`**

### Auth Logout & Refresh-Token Revocation (`4/4`)
- Access JWT works before logout → **`200`**
- `POST /api/auth/logout` (with refresh cookie + `Origin`) → **`204`**
- `POST /api/auth/refresh` after logout → **`401`** (refresh family revoked)
- Existing access JWT after logout → **`200`** (matches actual `AuthService.logout` contract: does not increment `ver`)

### Immediate Access JWT Revocation via `change-password` (`7/7`)
- Re-login owner → **`200`**; fresh JWT works on `/api/groups` → **`200`**
- `POST /api/auth/change-password` → **`200`**
- Same old JWT immediately rejected by Group Service → **`401`**, error code **`TOKEN_REVOKED`**
- Login with new password → **`200`**; new JWT works on `/api/groups` → **`200`**

---

## 5. Automated Maven Test Totals

| Suite | Executed | Passed | Failed | Errors | Skipped | Result |
| --- | ---: | ---: | ---: | ---: | ---: | --- |
| Isolated Authenticated E2E (`tests/e2e/run-e2e.ps1`) | 57 | 57 | 0 | 0 | 0 | **PASS** |
| Auth Service (`mvn -B -f services/auth-service/pom.xml test`) | 169 | 169 | 0 | 0 | 0 | **BUILD SUCCESS** |
| Group Service (`mvn -B -f services/group-service/pom.xml test`, incl. `F-001` fix) | 47 | 47 | 0 | 0 | 0 | **BUILD SUCCESS** |
| Expense Service (`mvn -B -f services/expense-service/pom.xml test`) | 75 | 75 | 0 | 0 | 0 | **BUILD SUCCESS** |
| Media Service (`mvn -B -f services/media-service/pom.xml test`) | 150 | 150 | 0 | 0 | 0 | **BUILD SUCCESS** |
| **Combined Session Total** | **498** | **498** | **0** | **0** | **0** | **PASS** |

---

## 6. Database Consistency & Cleanup Results

- **Isolated stack teardown:** `docker compose -p circleup-e2e down -v --remove-orphans` removed all 5 containers (`circleup-e2e-gateway`, `circleup-e2e-auth`, `circleup-e2e-group`, `circleup-e2e-postgres`, `circleup-e2e-redis`) and network `circleup-e2e-net`.
- **Disposable data:** Both `tmpfs` PostgreSQL and `tmpfs` Redis data vanished automatically on container removal.
- **Shared infrastructure:** All 9 existing CircleUp containers remained running and healthy; zero real team records were touched.
- **Ephemeral env vars:** Cleared from process memory in `finally`.

---

## 7. Git Integrity Results

- `git diff --check` → exit `0`.
- Existing modified/untracked files preserved untouched; **no** application source code modified in this task.
- **Newly added files (test harness & report only):**
  - `tests/e2e/compose.e2e.yml`
  - `tests/e2e/init-schemas.sql`
  - `tests/e2e/.env.example`
  - `tests/e2e/README.md`
  - `tests/e2e/run-e2e.ps1`
  - `docs/group-service-isolated-e2e-report.md`
- No Git staging, committing, pushing, merging, resetting, or branch switching performed.

---

## 8. Defects & Limitations Discovered

1. **`E2E-DEF-001` (Low — Group Service Error Handling):**
   - **Location:** `InvitationController.acceptInvitation` / `rejectInvitation` + `GlobalExceptionHandler`
   - **Evidence:** On the initial E2E run, sending `POST /api/invitations/{id}/accept` or `/reject` **without** `Content-Type: application/json` (empty body) returned **`500 INTERNAL_ERROR`** instead of `415 Unsupported Media Type` (sending `{}` with `Content-Type: application/json` returned `200`/`403`/`409` cleanly).
   - **Recommended fix:** Add `@ExceptionHandler(HttpMediaTypeNotSupportedException.class)` returning `415` in `GlobalExceptionHandler` (or remove `@RequestBody` requirement since `InvitationActionRequestDTO` is ignored for identity).
   - **Fix applied:** No (reported separately per safety rules).
2. **`E2E-CONTRACT-001` (Informational):** `POST /api/auth/logout` revokes the refresh-token family only; immediate access-JWT revocation (`401 TOKEN_REVOKED`) happens on `change-password` / password reset / admin status-role changes.
3. **User Service not included in isolated stack:** `services/user-service/` has no `Dockerfile`, so `GROUP_VERIFY_INVITEE_EXISTS` remained `false`.

---

## 9. Final Verdict

# **`READY`**

The complete Auth → Gateway → Redis → Group Service authenticated end-to-end flow is verified **57/57** in a fully isolated disposable environment, with **`169/169`** Auth tests, **`47/47`** Group tests, **`75/75`** Expense tests, and **`150/150`** Media tests passing (**`498/498`** total), zero shared-data impact, and clean teardown.
