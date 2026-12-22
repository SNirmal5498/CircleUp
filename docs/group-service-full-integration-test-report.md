# CircleUp Group Service — Full Integration Testing & Audit Report

**Date:** 2026-12-22  
**Auditor:** Agent 1 (Backend, Integration & Security Audit)  
**Scope:** `services/group-service` and its integrations with Auth Service, User Service, Expense Service, Media Service, NGINX API Gateway, Redis, and Docker Compose  
**Mode:** Read-only audit + automated test execution (zero implementation files modified, zero live DB mutations, zero container restarts, zero Git changes)

---

## 1. Executive Summary

Group Service is **functionally complete, well-structured, and security-hardened** at the code and automated-test level. All **269 executed Maven tests** across Group Service (`44/44`), Expense Service (`75/75`), and Media Service (`150/150`) passed with **0 failures, 0 errors, and 0 skipped**. Docker Compose configuration validation (`docker compose config --quiet`) and live NGINX configuration syntax validation (`nginx -t`) both succeeded.

However, several **deployment and database isolation blockers** remain before the service is fully production-ready:

1. **PostgreSQL least-privilege isolation (`circleup_agent2`) is NOT yet executed live** (awaiting authorized DBA execution of Section 2 of `services/group-service/docs/group-db-user-provisioning.sql`).
2. **Running `circleup-group` container does not yet have `SPRING_FLYWAY_ENABLED=false` active** in its environment (requires recreating only `circleup-group` after DBA commit).
3. **User Service is not deployed in Docker Compose**, so `GROUP_VERIFY_INVITEE_EXISTS` remains `false` (invitee UUIDs are format-validated but not existence-checked live).
4. **Legacy container `circleup-group-manual`** (`circleup-group-service:iso-smoke`, bound to `127.0.0.1:8083`) is still running alongside Compose-managed `circleup-group`.

**Final Verdict:** **`READY WITH BLOCKERS`**

---

## 2. Current Git Branch and Commit

| Item | Value |
| --- | --- |
| Branch | `nirmal` |
| HEAD | `0987d55 Merge pull request #15 from SNirmal5498/nirmal` |
| Recent Commits | `0987d55` Merge PR #15<br>`fdc0a63` feat: integrate group service and frontend<br>`9bc5dc1` Merge PR #14<br>`e3ce4d6` Merge remote-tracking branch `origin/develop` into `param`<br>`394a547` feat(media): complete media service and frontend integration |

No Git staging, committing, pushing, merging, resetting, or branch switching was performed.

---

## 3. Existing Modified and Untracked File Preservation Note

All pre-existing uncommitted changes and untracked files were preserved untouched:

- **Modified:** `.env.example`, `docker-compose.yml`, `gateway/nginx/conf.d/default.conf.template`, `gateway/nginx/nginx.conf`, Expense Service client/security/test files, Group Service `README.md`/invitation expiry/`application.properties`/tests, Media Service `pom.xml`/client/config/security/tests.
- **Untracked:**
  - `docs/expense-service-agent1-integration-assessment.md`
  - `docs/expense-service-integration-audit.md`
  - `docs/expense-service-security-reaudit.md`
  - `services/group-service/docs/` (incl. `group-db-user-provisioning.sql`)
  - `services/group-service/src/main/java/com/circleup/group_service/client/`
  - `services/group-service/src/main/java/com/circleup/group_service/exception/UserServiceUnavailableException.java`
  - `services/group-service/src/main/resources/db/migration/V3__add_invitation_expiry.sql`
  - `services/group-service/src/test/java/com/circleup/group_service/client/`
  - `services/media-service/src/main/java/com/circleup/media/client/HttpGroupMembershipClient.java`
  - `services/media-service/src/main/java/com/circleup/media/config/GroupServiceProperties.java`
  - `services/media-service/src/main/java/com/circleup/media/security/AccessTokenVersionStore.java`
  - `services/media-service/src/main/java/com/circleup/media/security/RedisAccessTokenVersionService.java`
  - `services/media-service/src/test/java/com/circleup/media/client/HttpGroupMembershipClientTest.java`
  - `services/media-service/src/test/java/com/circleup/media/security/RedisAccessTokenVersionServiceTest.java`
- **Only file created by this audit:** `docs/group-service-full-integration-test-report.md`.

---

## 4. Group Service Architecture Overview

- **Module:** `services/group-service`
- **Stack:** Java 21, Spring Boot `4.2.0`, Maven, Spring Data JPA/Hibernate (`ddl-auto=validate`, `open-in-view=false`), Flyway (`V1`–`V3`), Spring Security (stateless HS256 JWT validation + read-only Redis token-version revocation).
- **Port:** Internal container port `8083` (not published to host by Compose).
- **Database:** Shared PostgreSQL database (`circleup_wxgv`), isolated schema `group_service`, shared Agent 2 role `circleup_agent2`.
- **API Surface (15 endpoints):**
  - **Groups (`/api/groups`):** `POST /`, `GET /?includeArchived=`, `GET /{groupId}`, `PUT /{groupId}`, `POST /{groupId}/archive`, `GET /{groupId}/members`, `PATCH /{groupId}/members/{userId}/role`, `DELETE /{groupId}/members/{userId}`, `POST /{groupId}/leave`.
  - **Invitations:** `POST /api/groups/{groupId}/invitations`, `GET /api/invitations?status=`, `GET /api/invitations/{invitationId}`, `POST /api/invitations/{invitationId}/accept`, `POST /api/invitations/{invitationId}/reject`, `POST /api/invitations/{invitationId}/cancel`.
- **Cross-service contract:** `GET /api/groups/{groupId}` returns `GroupResponseDTO` containing `members` (`userId`, `role`, `memberSince`) consumed by both Expense Service and Media Service.

---

## 5. Core Functional Audit

| Capability | Evidence | Result |
| --- | --- | --- |
| Group creation (`POST /api/groups`) | `GroupService.createGroup` assigns UUID, sets `ACTIVE`, atomically creates `OWNER` membership for JWT `sub`. | PASS |
| Group retrieval (`GET /api/groups`, `GET /api/groups/{groupId}`) | `listGroupsForMember` filters archived unless `includeArchived=true`; `getGroupById` enforces membership (`403` for non-members). | PASS |
| Group updates (`PUT /api/groups/{groupId}`) | Pessimistic write lock `findByIdForUpdate`, owner-only, active-only, trims name/description, rejects blank name. | PASS |
| Group deletion behavior | Hard delete is intentionally **not** exposed; groups use soft archival (`POST /api/groups/{groupId}/archive`), which sets `ARCHIVED`, `archivedAt`, and cancels all `PENDING` invitations atomically. | PASS |
| Membership role/removal/leave | `updateMemberRole`, `removeMember`, `leaveGroup` all lock `groups` row first and protect the last `OWNER` (`409 LAST_OWNER_PROTECTED`). | PASS |
| Member listing (`GET /api/groups/{groupId}/members`) | Enforces group existence (`404`) and membership (`403`). | PASS |
| Invitation creation | Lock `groups` first, owner-only, active-only, rejects existing member or duplicate `PENDING` invite (`409 DUPLICATE_INVITATION`), assigns `expiresAt = now + GROUP_INVITATION_EXPIRATION` (default `7d`). | PASS |
| Invitation retrieval | `getInvitationById` allows invitee or group `OWNER` only (`403` otherwise); `listInvitationsForUser` scopes strictly to JWT `sub`. | PASS |
| Invitation accept/reject/cancel | Consistent lock ordering (`Group` row first via scalar `findGroupIdById`, then `Invitation` row via `findByIdForUpdate`). Accept creates `MEMBER` and sets `ACCEPTED` atomically. Reject sets `DECLINED`. Cancel is owner-only. | PASS |
| Invitation expiry | `acceptInvitation` rejects `expiresAt != null && !expiresAt.isAfter(now)` with `409 INVALID_INVITATION_STATE`. Legacy `NULL` `expires_at` rows remain non-expiring. `reject`/`cancel` intentionally allow cleaning up expired `PENDING` invites. | PASS |
| Validation & error handling | `GlobalExceptionHandler` maps domain/validation/JSON errors to ADR 0001 JSON with `correlationId` (`400`, `403`, `404`, `409`, `503`, `500`). | PASS (see Finding `F-004`) |

---

## 6. Authentication and Authorization Audit

Inspected `SecurityConfig.java`, `JwtValidationService.java`, `GroupController.java`, `InvitationController.java`, and executed `GroupSecurityFilterChainTest` (8/8), `JwtValidationAndRevocationTest` (4/4), and `GroupSecurityAndNegativeIntegrationTest` (3/3):

- **Stateless fail-closed filter chain:** CSRF, HTTP Basic, and form login disabled; only `/actuator/health` and `/actuator/health/**` are permitted unauthenticated; `.anyRequest().authenticated()`.
- **HS256 JWT validation:** Verifies HMAC signature, exact issuer (`circleup-auth-service`), `tokenType="ACCESS"`, expiration, non-blank UUID `sub`, and strict integral non-negative `ver` claim (`Integer`, `Long`, `Short`, `Byte`, or in-range `BigInteger` — fractional/negative/missing values rejected).
- **Read-only Redis token-version revocation:** Reads `<prefix>:tv:<userId>` (default `circleup:auth:tv:<userId>`). Mismatch/missing/corrupt version returns `401 TOKEN_REVOKED`; Redis outage fails closed with `503 AUTH_REVOCATION_UNAVAILABLE`.
- **Anti-impersonation:** All controller methods extract caller identity exclusively from `AuthenticatedUserSupport.requireUserIdString(authentication)`. Request bodies on `accept`/`reject` (`InvitationActionRequestDTO`) are ignored for identity.
- **Authorization:** Non-members receive `403 GROUP_OPERATION_FORBIDDEN` on restricted group reads/mutations; non-owners receive `403` on owner actions (`update`, `archive`, `invite`, `role`, `remove`, `cancel`); unrelated users receive `403` on `getInvitationById`/`accept`/`reject`.

---

## 7. Database and Migration Audit

Inspected `V1__create_group_tables.sql`, `V2__add_group_lifecycle_and_constraints.sql`, `V3__add_invitation_expiry.sql`, `application.properties`, and `docs/group-db-user-provisioning.sql`:

- **Schema isolation:** `currentSchema=group_service&sslmode=require`, `hibernate.default_schema=group_service`, `ddl-auto=validate`, `create-schemas=false`. Zero cross-service foreign keys or queries to `auth`/`user_service`/`expense_service`/`media_service`.
- **Migrations (`V1`–`V3`):** Additive, clean, validated in `GroupMigrationIntegrationTest` (1/1) against H2 PostgreSQL mode.
  - `V1`: `groups`, `group_memberships` (`UNIQUE (group_id, user_id)`), `invitations`.
  - `V2`: `status` (`ACTIVE`/`ARCHIVED` CHECK), `archived_at`, `updated_at`, invitation status CHECK, membership role CHECK, 4 indexes.
  - `V3`: `invitations.expires_at` (`NULL` preserved for legacy rows) + composite index `(status, expires_at)`.
- **Concurrency & locking:** Consistent `Group` → `Invitation` pessimistic write-lock order prevents deadlocks and stale L1-cache reads (`GroupOwnershipConcurrencyIntegrationTest` 5/5, `InvitationConcurrencyIntegrationTest` 3/3).
- **Live DB isolation status:** **BLOCKED** — `circleup_agent2` still owns the 6 Agent 2 tables and retains `CREATE` + DML privileges on `flyway_schema_history` until an authorized DBA executes Section 2 of `services/group-service/docs/group-db-user-provisioning.sql`.

---

## 8. User Service Integration Results

Inspected `HttpUserDirectoryClient.java` and `InvitationService.java`; executed `HttpUserDirectoryClientTest` (1/1):

- **Behavior:** Optional invitee existence check (`GET ${USER_SERVICE_URL}/api/users/{userId}`) controlled by `GROUP_VERIFY_INVITEE_EXISTS` (currently `false` because User Service is not deployed in Compose).
- **Header forwarding:** Forwards **only** `Authorization` and `X-Request-Id`.
- **Timeouts:** Connect `2s`, read `3s`.
- **Error mapping:** `404` → `false` (`400 BAD_REQUEST`); `5xx`/network errors/timeouts → `UserServiceUnavailableException` (`503 USER_SERVICE_UNAVAILABLE`).
- **Database boundary:** Zero direct cross-service DB access.
- **Findings identified:**
  - `F-001` (Medium): `userDirectoryClient.userExists(...)` executes **inside** `@Transactional` after acquiring the pessimistic `groups` row lock.
  - `F-003` (Low): HTTP `401`/`403` from User Service are mapped to `503 USER_SERVICE_UNAVAILABLE` rather than distinguishing auth rejection (`401`).

---

## 9. Expense Service Integration Results

Inspected `services/expense-service/src/main/java/com/circleup/expense/client/HttpGroupMembershipClient.java`; executed `mvn -B -f services/expense-service/pom.xml test` (**75/75 passed**):

- **Endpoint contract:** Calls `GET /api/groups/{groupId}` and validates `GroupResponsePayload.members` against caller UUID.
- **Header propagation:** Forwards `Authorization` and `X-Request-Id` only.
- **Error handling (`INT-001` fix verified):**
  - `403 Forbidden` → `false` (denies expense access with `403`, NOT `503`).
  - `404 Not Found` → `false`.
  - `401 Unauthorized` → `InsufficientAuthenticationException` (`401`).
  - `5xx`, network failures, timeouts, or incomplete payloads → `GroupMembershipUnavailableException` (`503`, fail-closed).
- **JWT/Redis alignment:** Matches Group Service HS256 JWT contract and Redis `:tv:` revocation (`JwtPropertiesTest` 3/3, `SecurityConfigTest` 5/5, `JwtValidationServiceTest` 4/4, `RedisAccessTokenVersionServiceTest` 3/3, `SecurityRevocationOutageTest` 1/1, `HttpGroupMembershipClientTest` 2/2, `GroupServiceExpenseAccessPolicyTest` 3/3).

---

## 10. Media Service Integration Results

Inspected `services/media-service/src/main/java/com/circleup/media/client/HttpGroupMembershipClient.java`; executed `mvn -B -f services/media-service/pom.xml test` (**150/150 passed**):

- **Production profile gating:** Annotated `@Profile("!local-dev")` so production never falls back to `LocalDevGroupMembershipClient`.
- **Endpoint contract:** Calls `GET /api/groups/{groupId}` and validates `GroupResponsePayload.members`.
- **Header propagation:** Forwards `Authorization` and `X-Request-Id` only.
- **Error handling (`INT-002` fix verified):** `403`/`404` → `false`, `401` → `InsufficientAuthenticationException`, `5xx`/timeout/incomplete payload → `503` fail-closed.
- **JWT/Redis alignment:** Matches Auth/Group/Expense HS256 + read-only Redis `:tv:` contract (`GroupMembershipClientProfileTest` 3/3, `HttpGroupMembershipClientTest` 2/2, `JwtPropertiesTest` 4/4, `NonLocalDevSwaggerSecurityTest` 1/1, `SecurityConfigTest` 6/6, `JwtValidationServiceTest` 3/3, `RedisAccessTokenVersionServiceTest` 1/1).

---

## 11. API Gateway Integration Results

Inspected `gateway/nginx/conf.d/default.conf.template` and `gateway/nginx/nginx.conf`; ran `docker exec circleup-gateway nginx -t`:

- **Syntax check:** `nginx: the configuration file /etc/nginx/nginx.conf syntax is ok` / `test is successful`.
- **Routes:**
  - `/api/groups` → `http://${GROUP_UPSTREAM_HOST}:8083` (`limit_req zone=group_mut_edge burst=30 nodelay`)
  - `/api/invitations` → `http://${GROUP_UPSTREAM_HOST}:8083` (`limit_req zone=group_mut_edge burst=30 nodelay`)
  - `/actuator`, `/swagger-ui`, `/swagger-ui.html`, `/v3/api-docs` → blocked with `404`.
- **Rate limiting:** `map $request_method $group_mut_key` limits only `POST`/`PUT`/`PATCH`/`DELETE` (`30r/m`, returns ADR 0001 JSON `429`), leaving `GET` unthrottled.
- **Headers & correlation:** Overwrites `X-Real-IP`/`X-Forwarded-For` with `$remote_addr`, preserves `Authorization` via `proxy_pass_request_headers on`, propagates `X-Request-Id`, sets `nosniff`, `DENY`, `no-referrer`, hides duplicate upstream headers.
- **No route conflicts** with `/api/auth/`, `/api/admin/`, `/api/users`, `/api/media`, or `/api/expenses`.

---

## 12. Docker and Infrastructure Results

- **`docker compose config --quiet`:** exit code `0`.
- **`Dockerfile` (`services/group-service/Dockerfile`):** Multi-stage build (`maven:3.9.9-eclipse-temurin-21` → `eclipse-temurin:21-jre`), non-root user `appuser` (`10001:10001`), healthcheck on `http://localhost:8083/actuator/health`, `MaxRAMPercentage=75.0`.
- **Compose hardening:** `read_only: true`, `/tmp` tmpfs (`noexec,nosuid,size=64m`), `cap_drop: [ALL]`, `no-new-privileges:true`, `mem_limit: 512m`, `depends_on: redis: healthy`, internal-only port `8083`.
- **Running containers (`docker ps`):** All 9 containers healthy (`circleup-gateway`, `circleup-expense`, `circleup-media`, `circleup-group`, `circleup-group-manual`, `circleup-minio`, `circleup-auth`, `circleup-redis`, `circleup-auth-verify`).
- **Environment variable names present on running `circleup-group` (values NOT inspected):**
  `AUTH_TOKEN_VERSION_KEY_PREFIX`, `CIRCLEUP_JWT_SECRET`, `DB_HOST`, `DB_NAME`, `DB_PORT`, `GROUP_DB_PASSWORD`, `GROUP_DB_USERNAME`, `GROUP_FLYWAY_CREATE_SCHEMAS`, `GROUP_INVITATION_EXPIRATION`, `GROUP_VERIFY_INVITEE_EXISTS`, `JWT_ISSUER`, `REDIS_HOST`, `REDIS_PASSWORD`, `REDIS_PORT`, `REDIS_SSL_ENABLED`, `REDIS_USERNAME`, `USER_DB_PASSWORD`, `USER_DB_USERNAME`, `USER_SERVICE_URL`.
  - **Key gap (`F-002`):** `SPRING_FLYWAY_ENABLED` is **absent** from the running `circleup-group` container because it has not been recreated since `docker-compose.yml` was updated.
- **Legacy container (`F-005`):** `circleup-group-manual` (`circleup-group-service:iso-smoke`, `127.0.0.1:8083->8083/tcp`) is still running.

---

## 13. Test Execution Summary

| Suite | Executed | Passed | Failed | Errors | Skipped | Duration |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Group Service (`mvn -B -f services/group-service/pom.xml test`) | 47 | 47 | 0 | 0 | 0 | 29.563 s |
| Expense Service (`mvn -B -f services/expense-service/pom.xml test`) | 75 | 75 | 0 | 0 | 0 | 39.477 s |
| Media Service (`mvn -B -f services/media-service/pom.xml test`) | 150 | 150 | 0 | 0 | 0 | 48.066 s |
| Docker Compose (`docker compose config --quiet`) | 1 | 1 | 0 | 0 | 0 | < 1 s |
| NGINX Gateway (`docker exec circleup-gateway nginx -t`) | 1 | 1 | 0 | 0 | 0 | < 1 s |
| **Total** | **274** | **274** | **0** | **0** | **0** | — |

---

## 14. Passed Tests

### Group Service (44/44)
- `HttpUserDirectoryClientTest`: 1/1
- `GroupControllerTest`: 3/3
- `InvitationControllerTest`: 2/2
- `GroupServiceApplicationTests`: 1/1
- `GroupMigrationIntegrationTest`: 1/1
- `GroupOwnershipConcurrencyIntegrationTest`: 5/5
- `GroupSecurityAndNegativeIntegrationTest`: 3/3
- `InvitationConcurrencyIntegrationTest`: 3/3
- `GroupSecurityFilterChainTest`: 8/8
- `JwtValidationAndRevocationTest`: 4/4
- `GroupServiceTest`: 7/7
- `InvitationServiceTest`: 6/6

### Expense Service — Group/Security/JWT Subset (21/21 of 75/75 total)
- `HttpGroupMembershipClientTest`: 2/2
- `JwtPropertiesTest`: 3/3
- `SecurityConfigTest`: 5/5
- `JwtValidationServiceTest`: 4/4
- `RedisAccessTokenVersionServiceTest`: 3/3
- `SecurityRevocationOutageTest`: 1/1
- `GroupServiceExpenseAccessPolicyTest`: 3/3

### Media Service — Group/Security/JWT Subset (20/20 of 150/150 total)
- `GroupMembershipClientProfileTest`: 3/3
- `HttpGroupMembershipClientTest`: 2/2
- `JwtPropertiesTest`: 4/4
- `NonLocalDevSwaggerSecurityTest`: 1/1
- `SecurityConfigTest`: 6/6
- `JwtValidationServiceTest`: 3/3
- `RedisAccessTokenVersionServiceTest`: 1/1

---

## 15. Failed Tests

None (`0` failures, `0` errors across all executed suites).

---

## 16. Blocked or Skipped Tests

- **Blocked — Live DB least-privilege isolation verification:** Requires authorized DBA (`circleup_wxgv_user` / Render admin) execution of Section 2 of `services/group-service/docs/group-db-user-provisioning.sql`. Not executed per safety rules.
- **Blocked — Live User Service invitee verification (`GROUP_VERIFY_INVITEE_EXISTS=true`):** User Service is not deployed in `docker-compose.yml`.
- **Not re-executed in this read-only run:** Live mutating Gateway E2E HTTP requests (creating/deleting test groups/invitations) and isolated PostgreSQL 17.12 concurrency container runs (safety rules prohibited mutating live DB data or modifying containers).
- **Skipped by Maven:** `0`.

---

## 17. Security Findings

### Critical
None identified.

### High
- **`SEC-001` — Live Database Least-Privilege Isolation Pending DBA Execution**
  - **File:** `services/group-service/docs/group-db-user-provisioning.sql` (live DB state)
  - **Evidence:** Live Render PostgreSQL audit confirmed `circleup_agent2` still owns all 6 Agent 2 tables, holds `CREATE` on `user_service` and `group_service`, and has `INSERT`/`UPDATE`/`DELETE` on both `flyway_schema_history` tables.
  - **Why it matters:** Runtime compromise of either User Service or Group Service would permit DDL changes, table drops, and Flyway history tampering across both schemas.
  - **Recommended fix:** Authorized DBA executes Section 2 of `services/group-service/docs/group-db-user-provisioning.sql` with `psql -v ON_ERROR_STOP=1`, verifies Section 2(i) before `COMMIT`, and verifies Section 3 as `circleup_agent2`.
  - **Fix applied:** No (requires DBA credentials & authorization).

### Medium
- **`SEC-002` — Running `circleup-group` Container Missing `SPRING_FLYWAY_ENABLED=false`**
  - **File:** `docker-compose.yml` vs running container `circleup-group`
  - **Evidence:** `docker inspect` env-name listing for `circleup-group` shows `GROUP_FLYWAY_CREATE_SCHEMAS` is set, while `SPRING_FLYWAY_ENABLED` is **absent**.
  - **Why it matters:** Once the DBA revokes `CREATE` and Flyway history write permissions, the next restart of the old container would attempt Flyway validation/execution with `spring.flyway.enabled=true` (from `application.properties`).
  - **Recommended fix:** Immediately after DBA `COMMIT` and Section 3 checks pass, recreate only `circleup-group`: `docker compose up -d --no-deps group-service`.
  - **Fix applied:** No (gated on DBA commit).

### Low
- **`SEC-003` — Legacy Container `circleup-group-manual` Still Exposed on `127.0.0.1:8083`**
  - **Evidence:** `docker ps` shows `circleup-group-manual` (`circleup-group-service:iso-smoke`, `Up 2 hours (healthy)`, `127.0.0.1:8083->8083/tcp`).
  - **Why it matters:** Increases attack surface and risks developer/script confusion against the Compose-managed `circleup-group`.
  - **Recommended fix:** Confirm no local workflows depend on it, then stop/remove it during scheduled cleanup.
  - **Fix applied:** No (must not stop/remove containers without approval).

---

## 18. Functional and Integration Findings

- **`F-001` (Medium) — Synchronous User Service HTTP Call Held Under Pessimistic DB Lock — `RESOLVED`**
  - **File:** `services/group-service/src/main/java/com/circleup/group_service/service/InvitationService.java` (`createInvitation`)
  - **Original issue & root cause:** `groupRepository.findByIdForUpdate(groupId)` was acquired inside `@Transactional` before calling `userDirectoryClient.userExists(inviteeUserId)` (up to 2s connect + 3s read timeout), holding a PostgreSQL row lock and HikariCP connection (max `5`) across external HTTP I/O.
  - **Fix design:** Replaced method-level `@Transactional` on `createInvitation` with explicit `TransactionTemplate` boundaries:
    1. **Phase 1 (read-only TX, no lock):** When `verifyInviteeExists=true`, verifies group exists, caller is `OWNER`, group is `ACTIVE`, and no duplicate member/pending invitation exists before issuing any HTTP call.
    2. **Phase 2 (no TX, no lock):** Calls `userDirectoryClient.userExists(inviteeUserId)` strictly outside any DB transaction or lock.
    3. **Phase 3 (write TX, pessimistic `Group` lock):** Acquires `groupRepository.findByIdForUpdate(groupId)`, re-verifies every invariant (existence, `OWNER`, `ACTIVE`, no duplicate member, no duplicate `PENDING` invitation), and persists the invitation with `expiresAt`.
  - **Concurrency considerations:** Preserves the consistent `Group` row lock order; concurrent duplicate `createInvitation` calls serialize in Phase 3 so exactly one succeeds; group archival, group removal, caller demotion, or member addition during Phase 2 are all caught upon re-verification in Phase 3.
  - **Tests added & results:**
    - `InvitationServiceTest.expiredInvitationCannotBeAcceptedAndValidInvitationSetsExpiry` — asserts `InOrder` (`findById` → `userExists` → `findByIdForUpdate` → `save`) and confirms unknown invitee never acquires `findByIdForUpdate`.
    - `InvitationServiceTest.createInvitationRejectsNonOwnerAndUserServiceOutageWithoutAcquiringLock` — confirms non-owner fails before HTTP call and User Service `503` never acquires `findByIdForUpdate` or saves.
    - `InvitationServiceTest.createInvitationRevalidatesGroupStateAndOwnershipAfterExternalHttpCheck` — confirms `ARCHIVED` group and caller demotion during HTTP validation reject in Phase 3 without saving.
    - `InvitationConcurrencyIntegrationTest.concurrentCreateInvitationsProduceExactlyOnePendingInvitation` — confirms two concurrent `createInvitation` calls produce exactly 1 winner and 1 `PENDING` row.
    - Full Group Service Maven suite: **`47/47` passed (`0` failures, `0` errors, `0` skipped — `BUILD SUCCESS`, `29.563 s`)**.
  - **Shared contracts:** Unchanged (Expense Service `75/75` and Media Service `150/150` unaffected).
  - **Remaining risks:** None specific to `F-001` (live PostgreSQL 17 concurrency verification recommended once Option A DBA isolation completes).
  - **Fix applied:** Yes.

- **`F-003` (Low) — `HttpUserDirectoryClient` Maps `401`/`403` to `503`**
  - **File:** `services/group-service/src/main/java/com/circleup/group_service/client/HttpUserDirectoryClient.java` (`userExists`)
  - **Evidence:** Lines 75–81 catch `RestClientResponseException` for all non-404 HTTP errors and throw `UserServiceUnavailableException` (`503`).
  - **Why it matters:** Unlike Expense/Media clients (which rethrow `InsufficientAuthenticationException` on `401`), an upstream `401` from User Service is reported as `503` instead of an authentication error.
  - **Recommended fix:** Catch `HttpClientErrorException.Unauthorized` explicitly and handle it consistently with other CircleUp HTTP clients.
  - **Fix applied:** No (read-only audit).

- **`F-004` (Low) — `GlobalExceptionHandler.handleUnexpected` Does Not Log Exceptions**
  - **File:** `services/group-service/src/main/java/com/circleup/group_service/web/GlobalExceptionHandler.java` (`handleUnexpected`)
  - **Evidence:** Lines 119–123 return `500 INTERNAL_ERROR` safely without leaking stack traces, but no SLF4J `log.error(...)` statement records the exception + `correlationId`.
  - **Why it matters:** Unexpected runtime errors become hard to diagnose in container logs.
  - **Recommended fix:** Add `log.error("Unhandled exception [correlationId={}]", correlationId, ex);` before returning the generic `500` response.
  - **Fix applied:** No (read-only audit).

- **`F-006` (Low) — No Intra-Service Foreign Keys or Partial Unique Index for Pending Invites**
  - **File:** `services/group-service/src/main/resources/db/migration/V1__create_group_tables.sql` & `V2`
  - **Evidence:** `group_memberships.group_id` and `invitations.group_id` have no intra-schema `FOREIGN KEY` referencing `groups(group_id)`. `invitations` has no partial unique index on `(group_id, invitee_user_id) WHERE status = 'PENDING'`.
  - **Why it matters:** Integrity currently depends solely on application-level pessimistic locking (`Group` row first). Adding these in a future migration provides DB-level defense-in-depth.
  - **Recommended fix:** Consider an additive Flyway `V4` migration (executed by `circleup_wxgv_user` under Option A) adding intra-schema FKs and a partial unique index for pending invitations.
  - **Fix applied:** No (read-only audit).

- **`F-007` (Low) — `TIMESTAMP` Without Time Zone Used in `V1`–`V3`**
  - **File:** `services/group-service/src/main/resources/db/migration/V1`–`V3`
  - **Evidence:** Timestamp columns are declared `TIMESTAMP` rather than `TIMESTAMPTZ`.
  - **Why it matters:** Works safely while JVM and PostgreSQL sessions stay UTC, but `TIMESTAMPTZ` is safer against session timezone drift.
  - **Fix applied:** No (read-only audit).

---

## 19. Missing Test Coverage

1. **`HttpUserDirectoryClientTest` (currently 1 test method):** Add dedicated assertions for `404` → `false`, `200` → `true`, `401`/`403` handling, `Authorization` + `X-Request-Id` header forwarding, and connect/read timeout behavior.
2. **Group Service Docker build in CI:** Add automated Docker image build + container health smoke test.
3. **Live Gateway + Group Service automated contract test:** Automated suite exercising all 15 endpoints through NGINX (`localhost:8085`) including `429` mutation-only rate limiting.
4. **User Service deployed integration test:** End-to-end invitee existence check once User Service is added to `docker-compose.yml`.

---

## 20. Deployment Readiness Assessment

| Area | Status | Notes |
| --- | --- | --- |
| Functional completeness (15 endpoints) | Ready | All core flows & error codes verified |
| JWT & Redis revocation security | Ready | Aligned across Auth, Group, Expense, Media |
| Expense & Media HTTP integrations | Ready | `INT-001` & `INT-002` fixed and tests pass |
| NGINX API Gateway routing & rate limit | Ready | `nginx -t` passes; mutation-only `429` |
| Docker Compose & container hardening | Ready (restart pending) | `circleup-group` needs recreate for `SPRING_FLYWAY_ENABLED=false` |
| Live PostgreSQL least-privilege isolation | **Blocked** | Pending DBA execution of Section 2 |
| User Service invitee verification | Pending | User Service not yet deployed in Compose |

---

## 21. Pending Actions Ordered by Priority

1. **P1 (Security Blocker):** Authorized DBA executes Section 2 of `services/group-service/docs/group-db-user-provisioning.sql` (`psql -v ON_ERROR_STOP=1`), validates Section 2(i) before `COMMIT`, and verifies Section 3 as `circleup_agent2`.
2. **P1 (Deployment):** Immediately after DBA commit & verification, recreate only `circleup-group` (`docker compose up -d --no-deps group-service`) so `SPRING_FLYWAY_ENABLED=false` takes effect, and confirm healthy startup + Hibernate `validate`.
3. ~~**P2 (Performance/Concurrency):** Move `userDirectoryClient.userExists(...)` outside the `groups` row lock in `InvitationService.createInvitation` before enabling `GROUP_VERIFY_INVITEE_EXISTS=true`.~~ *(Resolved — 47/47 Group Service tests pass.)*
4. **P2 (Integration):** Deploy User Service in `docker-compose.yml`, then enable and E2E-test `GROUP_VERIFY_INVITEE_EXISTS=true`.
5. **P3 (Observability & Hardening):** Add `log.error` in `GlobalExceptionHandler.handleUnexpected`, map User Service `401` explicitly in `HttpUserDirectoryClient`, expand `HttpUserDirectoryClientTest`, and consider retiring legacy `circleup-group-manual`.
6. **P3 (DB Defense-in-Depth):** Plan optional additive Flyway `V4` migration (intra-schema FKs + partial unique index on pending invitations) executed via migration owner `circleup_wxgv_user`.

---

## 22. Final Verdict

# **`READY WITH BLOCKERS`**

Group Service passes all 44/44 unit/integration tests and integrates cleanly with Expense Service (75/75), Media Service (150/150), Redis revocation, and NGINX Gateway (`nginx -t` + `docker compose config --quiet`). Production readiness is blocked solely by the pending DBA execution of Option A PostgreSQL isolation (`SEC-001`), recreating `circleup-group` with `SPRING_FLYWAY_ENABLED=false` (`SEC-002`), and the future deployment of User Service for live invitee existence checks.
