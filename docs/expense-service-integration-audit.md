# CircleUp — Expense Service Integration Audit (Agent 1)

**Audit Type:** Read-Only Integration & Security Audit
**Branch:** `nirmal` (`edf4939`, merged PR #11 from `Toshika` — matches `develop` `edf4939`)
**Owner:** Agent 3 (`services/expense-service`) | **Auditor:** Agent 1

---

## 1. Architecture Summary

- **Stack:** Java 21, Spring Boot `4.2.0`, Maven, PostgreSQL (`expense_service` schema), Flyway (`V1`–`V3`), JPA (`ddl-auto=validate`, `open-in-view=false`), Actuator (`health,info`).
- **Port:** `8084`
- **Structure:** Clean domain/service/API separation (`52` main sources, `13` test sources):
  - **Expenses:** CRUD + `EQUAL`, `FIXED`, `PERCENTAGE`, `CUSTOM` split calculators.
  - **Balances:** Group balance summaries, participant balance details, and debt simplification (`DebtSimplifier`).
  - **Settlements:** Record/list settlements with pessimistic group balance lock (`GroupBalanceLock`) and idempotency key (`uq_settlements_group_idempotency`).
  - **Access seam:** `ExpenseAccessPolicy` interface with `StandaloneExpenseAccessPolicy` implementation.

---

## 2. Existing Endpoints

| Controller | Method & Path | Purpose |
| --- | --- | --- |
| `ExpenseController` | `POST /api/expenses` | Create expense (`201`) |
| `ExpenseController` | `GET /api/expenses/{id}` | Get expense (`200`) |
| `ExpenseController` | `GET /api/expenses/group/{groupId}` | List group expenses (`200`) |
| `ExpenseController` | `PUT /api/expenses/{id}` | Update expense (`200`) |
| `ExpenseController` | `DELETE /api/expenses/{id}` | Delete expense (`204`) |
| `BalanceController` | `GET /api/expenses/group/{groupId}/balances` | Group balance summary (`200`) |
| `BalanceController` | `GET /api/expenses/group/{groupId}/balances/{userId}` | Participant balance detail (`200`) |
| `BalanceController` | `GET /api/expenses/group/{groupId}/simplified-debts` | Simplified debt transfers (`200`) |
| `SettlementController` | `POST /api/expenses/settlements` | Record settlement (`201`) |
| `SettlementController` | `GET /api/expenses/settlements/{settlementId}` | Get settlement (`200`) |
| `SettlementController` | `GET /api/expenses/group/{groupId}/settlements` | List group settlements (`200`) |
| `SettlementController` | `GET /api/expenses/group/{groupId}/settlements/user/{userId}` | List participant settlements (`200`) |

---

## 3. Auth / JWT Compatibility: **FAIL**

- **Missing dependencies:** `services/expense-service/pom.xml` has **no** `spring-boot-starter-security`, **no** `jjwt-*`, and **no** `spring-boot-starter-data-redis`.
- **No JWT validation:** Does not validate HS256 signature, `iss=circleup-auth-service`, `tokenType="ACCESS"`, `exp`, `sub` UUID, `roles`, or `ver`.
- **No Redis token-version revocation:** Does not read `circleup:auth:tv:<userId>`.
- **No `401` / `403` / `503` auth contract:** Cannot emit `UNAUTHORIZED`, `TOKEN_EXPIRED`, `INVALID_TOKEN`, `TOKEN_REVOKED`, `FORBIDDEN`, or `AUTH_REVOCATION_UNAVAILABLE`.
- **Header spoofing risk:** `BalanceController` and `SettlementController` read an unverified client-supplied `X-User-Id` header (`@RequestHeader(value = "X-User-Id", required = false)`).

---

## 4. Gateway Routing Status: **NOT IMPLEMENTED**

- No `location ^~ /api/expenses` route in `gateway/nginx/conf.d/default.conf.template`.
- No `EXPENSE_UPSTREAM_HOST` in `gateway/nginx/Dockerfile` or `docker-compose.yml`.
- Does **not** conflict with existing `/api/auth/`, `/api/admin/`, `/api/users`, `/api/groups`, `/api/invitations`, or `/api/media` paths once added.

---

## 5. PostgreSQL Schema & Flyway Status: **PARTIAL (PASS on design, Minor risk on V1)**

- **Shared DB & schema:** Uses `currentSchema=expense_service&sslmode=${DB_SSL_MODE:require}` with `spring.jpa.properties.hibernate.default_schema=expense_service` and `spring.flyway.schemas=expense_service`.
- **Default fallback mismatch (Minor):** `application.properties:7` defaults `DB_NAME` to `circleup` instead of `circleup_wxgv`, and `spring.datasource.url` falls back to `localhost:5432` when `DB_HOST` is unset.
- **No destructive migrations:** `V1`–`V3` are strictly additive (except `V2` safely replaces `chk_expenses_split_type` to add `'CUSTOM'`).
- **Schema creation privilege note:** `V1__create_expense_tables.sql:1` runs `CREATE SCHEMA IF NOT EXISTS expense_service;`, while `application.properties:22` sets `spring.flyway.create-schemas=false`. Verify `circleup_agent3` has no permission issue on PostgreSQL `17` when the schema already exists.
- **Live DB connectivity:** **NOT VERIFIED** (read-only audit; did not connect to shared Render DB).

---

## 6. Group Service Integration Status: **NOT IMPLEMENTED**

- `StandaloneExpenseAccessPolicy.assertCanAccessGroup(...)` (`StandaloneExpenseAccessPolicy.java:27-29`) only checks `groupId != null` — **no group membership verification**.
- `GroupController` currently exposes only `GET /api/groups/{groupId}` and `PUT /api/groups/{groupId}` (no internal membership-check endpoint for Expense or Media Service).
- **Impact:** Any caller can read/create/modify/delete expenses, balances, and settlements for any `groupId`, regardless of membership.

---

## 7. Docker Integration Status: **PARTIAL**

- `services/expense-service/Dockerfile` **exists** (`maven:3.9.9-eclipse-temurin-21` → `eclipse-temurin:21-jre`, exposes `8084`).
- **Missing hardening:** Runs as `root` (no non-root `USER`), no `HEALTHCHECK`, no `-XX:MaxRAMPercentage`.
- **Missing from root `docker-compose.yml`:** No `expense-service` service definition, no `EXPENSE_UPSTREAM_HOST` on `gateway`, no `circleup-net` wiring.

---

## 8. Tests Executed & Results: **PASS (Domain/API only)**

- **Command:** `mvn -f services/expense-service/pom.xml test`
- **Compilation:** **PASS** (`52` main sources, `13` test sources)
- **Results:** **`Tests run: 51, Failures: 0, Errors: 0, Skipped: 0`** (`BUILD SUCCESS`, H2 + Flyway `V1`–`V3`)
- **Coverage gaps:**
  - Zero authentication / JWT / `401` / `403` / `503` tests
  - Zero Redis token-version revocation tests
  - Zero cross-group / unauthorized member isolation tests
  - Zero live PostgreSQL `17` test run

---

## 9. Findings by Severity

| Severity | Finding | Location |
| --- | --- | --- |
| **Critical** | No Spring Security, JWT validation, or Redis revocation check; all endpoints publicly accessible | `services/expense-service/pom.xml`, `ExpenseController.java`, `BalanceController.java`, `SettlementController.java` |
| **Critical** | Unverified client-supplied `X-User-Id` header used as actor identity | `BalanceController.java:35,45,56`, `SettlementController.java:41,60,73` |
| **Critical** | No group membership authorization (`assertCanAccessGroup` is a no-op) | `StandaloneExpenseAccessPolicy.java:27-29` |
| **High** | Missing Gateway `/api/expenses` route, `EXPENSE_UPSTREAM_HOST`, and Compose service definition | `gateway/nginx/conf.d/default.conf.template`, `gateway/nginx/Dockerfile`, `docker-compose.yml` |
| **Medium** | `Dockerfile` runs as `root`, lacks `HEALTHCHECK` and JVM memory flags | `services/expense-service/Dockerfile:1-21` |
| **Medium** | `application.properties` defaults `DB_NAME` to `circleup` (not `circleup_wxgv`) and has `localhost` fallback | `services/expense-service/src/main/resources/application.properties:7` |
| **Low** | `V1__create_expense_tables.sql:1` runs `CREATE SCHEMA IF NOT EXISTS` despite `create-schemas=false` | `V1__create_expense_tables.sql:1` |
| **Low** | Historical finding. The default configuration has since been limited to the health endpoint, and the gateway blocks Actuator routes. | `application.properties:25` |

---

## 10. Files Agent 1 Needs to Modify (When Ready to Integrate)

1. `gateway/nginx/Dockerfile` — add `EXPENSE` to `NGINX_ENVSUBST_FILTER` and default `EXPENSE_UPSTREAM_HOST=circleup-expense`.
2. `gateway/nginx/conf.d/default.conf.template` — add `location ^~ /api/expenses` proxying to `http://${EXPENSE_UPSTREAM_HOST}:8084` (after Agent 3 adds JWT security).
3. `docker-compose.yml` — add `expense-service` on `circleup-net` with `CIRCLEUP_JWT_SECRET`, `JWT_ISSUER`, `REDIS_*`, `EXPENSE_DB_*`, `DB_*`, and add `EXPENSE_UPSTREAM_HOST` to `gateway`.
4. `.env.example` — add `EXPENSE_UPSTREAM_HOST=circleup-expense` (keep existing `EXPENSE_DB_*`).

---

## 11. Files Agent 3 Needs to Modify

1. `services/expense-service/pom.xml` — add `spring-boot-starter-security`, `jjwt-api/impl/jackson` (`0.13.0`), `spring-boot-starter-data-redis`, and security test dependency.
2. New security package (`SecurityConfig`, `JwtValidationService`, `JwtAuthenticationFilter`, read-only Redis `ver` validator, ADR 0001 `401`/`403`/`503` error writer).
3. `BalanceController.java`, `SettlementController.java`, `ExpenseController.java` — derive actor user ID strictly from validated JWT `sub`, **remove** reliance on client-supplied `X-User-Id`.
4. Replace/extend `StandaloneExpenseAccessPolicy` to enforce group membership via Group Service once the contract is finalized.
5. `services/expense-service/Dockerfile` — add non-root user, `HEALTHCHECK`, and `-XX:MaxRAMPercentage=75.0`.
6. `application.properties` — align `DB_NAME` default (`circleup_wxgv`) and remove unsafe `localhost` fallback in prod profile.
7. Add JWT, revocation (`401`/`503`), and unauthorized-group (`403`) tests.

---

## 12. Staging Readiness: **NOT READY**

Expense Service has clean business logic and **51/51 passing domain/API tests**, but must **not** be exposed in staging or production until **JWT validation, `X-User-Id` removal, read-only Redis `ver` checking, and group membership authorization** are implemented (and Agent 1 adds the Gateway route + Compose service).
