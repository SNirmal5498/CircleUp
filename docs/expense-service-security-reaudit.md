# CircleUp — Expense Service Security Re-Audit

**Audit Type:** Independent Read-Only Security Re-Audit
**Branch / Commit:** `nirmal` (`a447a8b`, PR #12 — `c62da77 Harden Expense Service authentication and authorization`)
**Auditor:** Agent 1 | **Owner:** Agent 3 (`services/expense-service`)

---

## 1. Summary of Agent 3's Changes (`c62da77`)

Agent 3 implemented full stateless JWT validation, read-only Redis token-version revocation, authenticated-principal identity enforcement (removing `X-User-Id`), Group Service HTTP membership verification, ADR 0001 error responses, bounded Hikari pooling, graceful shutdown, hardened non-root Dockerfile with `HEALTHCHECK`, and **23 new security tests** (`51` → **`74`** passing tests).

## 2. Previous Critical Findings Resolution

| Previous Finding | Status | Evidence |
| --- | --- | --- |
| No Spring Security / JWT / Redis revocation | **RESOLVED** | `SecurityConfig.java`, `JwtValidationService.java`, `JwtAuthenticationFilter.java`, `RedisAccessTokenVersionService.java` |
| Unverified client-supplied `X-User-Id` header | **RESOLVED** | Removed from `BalanceController.java` and `SettlementController.java`; all 3 controllers use `AuthenticatedUserSupport.requireUserId(authentication)` |
| No group membership authorization | **RESOLVED** | `GroupServiceExpenseAccessPolicy.java` + `HttpGroupMembershipClient.java` enforce membership on every expense, balance, and settlement endpoint |
| Unhardened Dockerfile (root, no healthcheck) | **RESOLVED** | `Dockerfile` uses non-root `appuser` (`10001:10001`), `HEALTHCHECK`, and `-XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError` |

## 3. Control-by-Control Verification

- **JWT Validation (`PASS`):** `JwtValidationService.java:25-146` validates HS256 signature (`verifyWith(verificationKey)`), `iss` (`circleup-auth-service`), `exp`, `tokenType="ACCESS"`, non-blank UUID `sub`, `roles`, and non-negative numeric `ver`. Exact match with Auth Service (`JwtService.java`).
- **Redis Token Revocation (`PASS`):** `RedisAccessTokenVersionService.java:19-73` performs read-only `GET <prefix>:tv:<userId>` (default `circleup:auth:tv:<userId>`). Never writes/deletes. Mismatch, `"DISABLED"`, null/blank, or corrupt value → `REVOKED` (`401 TOKEN_REVOKED`). `DataAccessException` → `UNAVAILABLE` (`503 AUTH_REVOCATION_UNAVAILABLE`).
- **Identity Spoofing (`PASS`):** `X-User-Id` completely removed; `ExpenseController`, `BalanceController`, `SettlementController` all derive `actorId` exclusively from validated JWT `Authentication`.
- **Group Membership Authorization (`PASS` with integration dependency):** `GroupServiceExpenseAccessPolicy.java:25-50` checks `isGroupMember(groupId, actorUserId)` on create/get/list/update/delete expenses, balances, simplified debts, and settlements; settlement creation additionally checks actor is `fromUserId` or `toUserId`. `ExpenseService.java:77-79` prevents changing `groupId` on `PUT /api/expenses/{id}`.
- **Group Service API Compatibility (`PASS`):** `HttpGroupMembershipClient.java:70-92` calls `GET /api/groups/{groupId}` forwarding `Authorization` and `X-Request-Id`, parsing `GroupResponsePayload(groupId, members)` — matches `GroupResponseDTO(groupId, ..., members)` in `group-service`. Fails closed (`GroupMembershipUnavailableException`) on timeout/5xx/incomplete payload; returns `false` on `404`.
- **Error Handling (`PASS`):** `SecurityAuthenticationEntryPoint.java:25-51` emits ADR 0001 JSON with exact codes `UNAUTHORIZED`, `TOKEN_EXPIRED`, `INVALID_TOKEN`, `TOKEN_REVOKED`, and `503 AUTH_REVOCATION_UNAVAILABLE`. `server.error.include-*` disabled.

## 4. Test Results (`PASS`)

- **Command:** `mvn -f services/expense-service/pom.xml test`
- **Compilation:** **PASS** (`68` main sources, `23` test sources)
- **Results:** **`Tests run: 74, Failures: 0, Errors: 0, Skipped: 0`** (`BUILD SUCCESS`, H2 + embedded Redis)
- Security test classes present: `JwtPropertiesTest`, `SecurityConfigTest`, `JwtValidationServiceTest`, `RedisAccessTokenVersionServiceTest`, `SecurityRevocationOutageTest`, `GroupServiceExpenseAccessPolicyTest`, `HttpGroupMembershipClientTest`, `ExpenseBalanceSettlementControllerTest`.

## 5. Remaining Findings

| Severity | Finding | Location | Notes |
| --- | --- | --- | --- |
| **Medium** | Cold Redis cache miss returns `401 TOKEN_REVOKED` for valid tokens | `RedisAccessTokenVersionService.java:51-53` | Expected fail-closed behavior because Expense Service has no access to `auth.users`. Team-level contract decision needed if seamless Redis-restart recovery is desired. |
| **Medium** | Group Service target endpoint still lacks JWT enforcement | `services/group-service/.../SecurityConfig.java:45` | `HttpGroupMembershipClient` correctly forwards Bearer JWT, but Agent 2 must remove `permitAll()` on `group-service`. |
| **Low** | Expense/settlement UUID lookup occurs before membership check | `ExpenseController.java:55-56,82-84,94-96`, `SettlementController.java:57-58` | Non-members receive `404` for nonexistent IDs vs `403` for existing IDs (minor UUID enumeration). |
| **Low** | `application.properties` defaults `DB_NAME` to `circleup` (not `circleup_wxgv`) and `V1` has `CREATE SCHEMA IF NOT EXISTS` | `application.properties:9`, `V1__create_expense_tables.sql:1` | Overridden cleanly when `EXPENSE_DB_URL`/`DB_NAME` are supplied via env. |
| **Low** | `AUTH_TOKEN_VERSION_KEY_PREFIX` env var name differs slightly from Auth Service's `AUTH_REFRESH_TOKEN_KEY_PREFIX` | `application.properties:52` | Both default to `circleup:auth`; align if overriding prefix in deployment. |

## 6. Overall Security Status: **PASS**

Agent 3's security hardening in `c62da77` **fully resolves all previous Critical findings** in Expense Service and matches the CircleUp JWT & Redis revocation contract. Staging deployment is now blocked **only** by Agent 1's Gateway/Compose wiring (see `docs/expense-service-agent1-integration-assessment.md`) and Agent 2's Group Service JWT enforcement.
