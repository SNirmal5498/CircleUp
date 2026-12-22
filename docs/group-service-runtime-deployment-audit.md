# CircleUp Group Service — Runtime Flyway & User Service Deployment Audit

**Date:** 2026-12-22  
**Auditor:** Agent 1 (DevOps & Microservices Integration Audit)  
**Mode:** Strictly read-only (no source, Compose, `.env`, DB, container, or Git changes)  
**Focus:** `SEC-002` (`SPRING_FLYWAY_ENABLED` absent on running `circleup-group`) and User Service deployment dependency

---

## 1. Executive Summary

- **`SEC-002` (Flyway on running `circleup-group`) is a real configuration-drift risk**, not merely a cosmetic omission. The running `circleup-group` container was created on `2026-12-21T18:29:54Z` — **before** `SPRING_FLYWAY_ENABLED: ${SPRING_FLYWAY_ENABLED:-false}` was added to `docker-compose.yml`. Container logs confirm that Flyway **did execute** on both startups (`V3` applied on `2026-12-21T18:30:10Z`; `DbValidate`/`DbMigrate` ran again on `2026-12-22T03:11:07Z`). Once the DBA executes Option A isolation (revoking `CREATE` and Flyway history writes from `circleup_agent2`), the stale container must be recreated (`docker compose up -d --no-deps group-service`) so `SPRING_FLYWAY_ENABLED=false` takes effect.
- **User Service absence is an intentional, non-blocking optional dependency** for current Group Service operations. `GROUP_VERIFY_INVITEE_EXISTS` defaults to `false` in both `application.properties` and `docker-compose.yml`. All 15 Group Service endpoints work without User Service; only live invitee existence verification is disabled until User Service is containerized and deployed.

**Final Verdict:** **`READY WITH BLOCKERS`** *(pending Option A DBA execution + recreating `circleup-group` with `SPRING_FLYWAY_ENABLED=false`; User Service itself is **not** a blocker for core Group Service operation)*

---

## 2. Git State

| Item | Value |
| --- | --- |
| Branch | `nirmal` |
| HEAD | `0987d55 Merge pull request #15 from SNirmal5498/nirmal` |
| Working tree | Preserved unchanged (existing uncommitted Agent 1–4 edits + pre-existing untracked docs/source files + `docs/group-service-full-integration-test-report.md`). |
| Report created | `docs/group-service-runtime-deployment-audit.md` |

No Git staging, committing, pushing, merging, resetting, or branch switching was performed.

---

## 3. Flyway Configuration Findings

| Question | Verified Finding | Evidence |
| --- | --- | --- |
| Is Flyway enabled in `application.properties`? | **Yes** (`spring.flyway.enabled=true`) | `services/group-service/src/main/resources/application.properties` line 37 |
| Is `SPRING_FLYWAY_ENABLED=false` configured in `docker-compose.yml`? | **Yes** (`SPRING_FLYWAY_ENABLED: ${SPRING_FLYWAY_ENABLED:-false}`) | `docker-compose.yml` line 237 |
| Is `SPRING_FLYWAY_ENABLED=false` in `.env.example`? | **Yes** | `.env.example` line 91 |
| Does the running `circleup-group` container have `SPRING_FLYWAY_ENABLED`? | **No** (stale container created `2026-12-21T18:29:54Z`) | `docker inspect circleup-group` env-name list |
| Does `circleup-group` run Flyway at startup? | **Yes — verified in live logs** | `2026-12-21T18:30:04Z` applied `V3`; `2026-12-22T03:11:07Z` ran `DbValidate` + `DbMigrate` (`version 3, up to date`) |
| Is schema `group_service` migrated and validated? | **Yes** | Flyway reports `version 3`, Hibernate `ddl-auto=validate` passed on both startups (`circleup_wxgv/group_service`) |
| Actual risk vs clarity issue? | **Actual runtime/deployment risk under Option A** | Once the DBA revokes `CREATE` / Flyway write grants from `circleup_agent2`, running with `spring.flyway.enabled=true` is incompatible with the runtime-only role policy and may fail if any new migration is present |

---

## 4. Runtime Database Configuration Findings

- **Runtime credentials configured:** `GROUP_DB_USERNAME` / `USER_DB_USERNAME` and `GROUP_DB_PASSWORD` / `USER_DB_PASSWORD` are present in `circleup-group` (values NOT inspected or printed).
- **No migration-owner credentials in runtime container:** Confirmed no DBA/migration-owner env vars exist in `circleup-group`.
- **Schema selection:** JDBC URL uses `currentSchema=group_service&sslmode=require`; Hibernate `default_schema=group_service`; `spring.flyway.create-schemas=${GROUP_FLYWAY_CREATE_SCHEMAS:false}`.
- **Option A separation:** Designed so migrations run strictly at release time under `circleup_wxgv_user` with `spring.flyway.enabled=true`, while runtime containers use `circleup_agent2` with `SPRING_FLYWAY_ENABLED=false` and Hibernate `ddl-auto=validate`.

---

## 5. User Service Dependency Findings

| Question | Verified Finding | Evidence |
| --- | --- | --- |
| Is User Service implemented? | **Yes** (`UserController` exposes `POST /api/users`, `GET /api/users/{userId}`, `PUT /api/users/{userId}`) | `services/user-service/src/main/java/com/circleup/user_service/controller/UserController.java` |
| Does User Service have a `Dockerfile`? | **No** (only `pom.xml`, `mvnw`, `mvnw.cmd`, `run-local.ps1`, `run-local-db.ps1`) | `services/user-service/` directory listing |
| Is User Service in `docker-compose.yml`? | **No** (NGINX Gateway reserves `/api/users` → `http://${USER_UPSTREAM_HOST}:8081`) | `docker-compose.yml`, `gateway/nginx/conf.d/default.conf.template` |
| Is invitee existence check enabled by default? | **No** (`circleup.invitations.verify-invitee-exists=${GROUP_VERIFY_INVITEE_EXISTS:false}`) | `application.properties` line 71, `docker-compose.yml` line 240 |
| What happens if enabled while User Service is down? | Fails closed with `503 USER_SERVICE_UNAVAILABLE` (HTTP `2s` connect / `3s` read timeout); after `F-001` fix, no DB lock is held across the HTTP call | `HttpUserDirectoryClient.java`, `InvitationService.java` |
| Does Group Service work with User Service absent? | **Yes** — all 15 endpoints work normally; `inviteeUserId` is still UUID-validated on input | `InvitationService.java`, `InvitationCreateRequestDTO.java` |
| Required or optional? | **Optional** (only needed for live invitee existence verification) | `GROUP_VERIFY_INVITEE_EXISTS=false` |

---

## 6. Docker Compose Findings

- `docker-compose.yml` already defines the correct target state for `group-service`:
  - `SPRING_FLYWAY_ENABLED: ${SPRING_FLYWAY_ENABLED:-false}`
  - `GROUP_FLYWAY_CREATE_SCHEMAS: ${GROUP_FLYWAY_CREATE_SCHEMAS:-false}`
  - `GROUP_VERIFY_INVITEE_EXISTS: ${GROUP_VERIFY_INVITEE_EXISTS:-false}`
  - `USER_SERVICE_URL: ${USER_SERVICE_URL:-http://circleup-user:8081}`
  - `depends_on: redis: condition: service_healthy`
  - Read-only rootfs, `cap_drop: [ALL]`, `no-new-privileges:true`, `mem_limit: 512m`, internal port `8083`.
- **Gap:** Running `circleup-group` predates the Compose `SPRING_FLYWAY_ENABLED` addition and therefore runs stale container config (`spring.flyway.enabled=true`).

---

## 7. Startup and Health Check Findings

- `circleup-group` health status: **`healthy`** (`StartedAt=2026-12-22T03:10:29Z`, started Spring Boot in `65.334 s` on latest restart; `24.248 s` on initial boot).
- Active Spring profile: **`default`** (no `SPRING_PROFILES_ACTIVE` set on `circleup-group`).
- Hibernate ORM `7.4.15.Final` validated cleanly against `circleup_wxgv/group_service`.
- Recommended startup order for future full-stack deployments:
  1. `redis` (healthy)
  2. `auth-service` (healthy)
  3. `user-service` (once containerized & healthy)
  4. `group-service` (healthy, `SPRING_FLYWAY_ENABLED=false`)
  5. `expense-service` & `media-service` (healthy)
  6. `gateway` (healthy)

---

## 8. Actual Risks

1. **Stale `circleup-group` container with Flyway enabled (`SEC-002`, Medium):** Must be recreated after Option A DBA isolation commits so `SPRING_FLYWAY_ENABLED=false` is active in the running container.
2. **Option A DB isolation still pending DBA execution (`SEC-001`, High):** Until committed, `circleup_agent2` retains table ownership, `CREATE`, and Flyway write privileges.
3. **No live invitee existence check (Low / Intentional):** Malformed UUIDs are rejected (`400`), while syntactically valid but nonexistent UUIDs can receive pending invitations until User Service is containerized and `GROUP_VERIFY_INVITEE_EXISTS=true` is enabled.

---

## 9. Optional vs Required Dependencies

| Dependency | Classification | Current State |
| --- | --- | --- |
| PostgreSQL (`circleup_wxgv.group_service`) | **Required** | Healthy (at Flyway `V3`; Option A DBA isolation pending) |
| Redis (`circleup-redis:6379`) | **Required** (fail-closed `503` on outage) | Healthy |
| Auth Service (shared HS256 JWT contract) | **Required** (indirect via JWT/Redis) | Healthy |
| User Service (`circleup-user:8081`) | **Optional** (invitee existence check only) | Not yet containerized; safely disabled (`false`) |

---

## 10. Recommended Next Steps

1. **No change needed to `docker-compose.yml` for Flyway** — `SPRING_FLYWAY_ENABLED: ${SPRING_FLYWAY_ENABLED:-false}` is already present.
2. **Do NOT enable `GROUP_VERIFY_INVITEE_EXISTS=true`** until User Service has a `Dockerfile`, is added to `docker-compose.yml` on `circleup-net` as `circleup-user:8081`, and passes `/actuator/health`.
3. **After DBA commits Option A (`group-db-user-provisioning.sql` Section 2) and Section 3 passes:**
   - Recreate only `circleup-group`: `docker compose up -d --no-deps group-service`
   - Verify `SPRING_FLYWAY_ENABLED` is present in `docker inspect` (env-name check only).
   - Verify startup logs show **no** `FlywayExecutor` / `DbMigrate` execution and Hibernate `validate` succeeds.
4. **Future User Service enablement:** Add `services/user-service/Dockerfile`, add `user-service` to Compose with `SPRING_FLYWAY_ENABLED=false` and `circleup_agent2` credentials, then switch `GROUP_VERIFY_INVITEE_EXISTS=true` and run E2E invitee verification.

---

## 11. Final Verdict

# **`READY`** *(for `SEC-002` runtime config drift — see Resolution section below)*

- **`SEC-002` (Flyway on running `circleup-group`):** **`RESOLVED`** — recreated `circleup-group` via `docker compose up -d --no-deps group-service`. `SPRING_FLYWAY_ENABLED` is active, Flyway does not execute at startup, Hibernate `ddl-auto=validate` succeeds, health is `UP` (`healthy`), and Gateway returns `401` on unauthenticated `/api/groups` and `/api/invitations`.
- **User Service absence:** **NOT a blocker** for current Group Service operations (intentional, optional, safely disabled via `GROUP_VERIFY_INVITEE_EXISTS=false`).

---

## 12. SEC-002 Resolution & Post-Recreation Verification (2026-12-22)

- **Exact action taken:** `docker compose up -d --no-deps group-service` (after `docker compose config --quiet` exited `0`). No other service was rebuilt or restarted; no source, `.env`, DB schema, or Git changes were made.
- **Container status:**
  - `circleup-group`: `Created=2026-12-22T05:12:18.92582431Z`, `StartedAt=2026-12-22T05:12:20.22441746Z`, **`Health=healthy`**.
  - `SPRING_FLYWAY_ENABLED` environment variable key confirmed present via `docker inspect` (values not printed).
  - All 8 other containers remained untouched (`Up 2 hours (healthy)`).
- **Flyway startup behavior:** **ZERO** `FlywayExecutor`, `DbValidate`, or `DbMigrate` log entries — Flyway did **not** execute at startup.
- **Hibernate validation result:** Passed cleanly (`Hibernate ORM core version 7.4.15.Final`; `Started GroupServiceApplication in 16.889 seconds`). No errors or exceptions.
- **Health & Gateway verification:**
  - `docker exec circleup-group curl -fsS http://localhost:8083/actuator/health` → `{"groups":["liveness","readiness"],"status":"UP"}`
  - `GET http://localhost:8085/api/groups` (no auth) → **`401`**
  - `GET http://localhost:8085/api/invitations` (no auth) → **`401`**
- **Downtime / errors:** Brief single-container recreation downtime only (~18 seconds startup for `circleup-group`). Zero errors.
- **Git verification:** `git diff --check` exited `0`; `git status --short` count remains **`48`** (unchanged).
- **Final `SEC-002` status:** **`RESOLVED`**
