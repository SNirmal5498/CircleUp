# CircleUp — Expense Service Agent 1 Integration Assessment

**Scope:** Read-only assessment of remaining Agent 1 infrastructure work to integrate `services/expense-service` (`c62da77`, port `8084`) into Docker Compose and NGINX API Gateway.

---

## 1. Current Integration State

| Component | Current State | Status |
| --- | --- | --- |
| `services/expense-service/Dockerfile` | Hardened non-root multi-stage build, `EXPOSE 8084`, `HEALTHCHECK` | **READY** |
| `gateway/nginx/conf.d/default.conf.template` | Has `/api/auth/`, `/api/admin/`, `/api/users`, `/api/groups`, `/api/invitations`, `/api/media`; **no `/api/expenses`** | **MISSING** |
| `gateway/nginx/Dockerfile` | `NGINX_ENVSUBST_FILTER=^(AUTH\|USER\|GROUP\|MEDIA)_UPSTREAM_HOST$`; **missing `EXPENSE`** | **MISSING** |
| `docker-compose.yml` | Has `redis`, `auth-service`, `minio`, `media-service`, `gateway`; **missing `expense-service` and `EXPENSE_UPSTREAM_HOST`** | **MISSING** |
| `.env.example` | Has `EXPENSE_DB_USERNAME`, `EXPENSE_DB_PASSWORD`; **missing `EXPENSE_UPSTREAM_HOST`, `GROUP_SERVICE_URL`** | **MISSING** |

---

## 2. Exact Files Agent 1 Needs to Modify

1. **`gateway/nginx/Dockerfile`**
   - Update `NGINX_ENVSUBST_FILTER` to `^(AUTH|USER|GROUP|MEDIA|EXPENSE)_UPSTREAM_HOST$`.
   - Default `EXPENSE_UPSTREAM_HOST=circleup-expense` in `05-auth-upstream-default.envsh`.
2. **`gateway/nginx/conf.d/default.conf.template`**
   - Add `location ^~ /api/expenses` proxying to `http://${EXPENSE_UPSTREAM_HOST}:8084` (preserving `Authorization`, `X-Request-Id`, forwarded headers, `proxy_hide_header` deduplication, matching `/api/groups` & `/api/media`).
3. **`docker-compose.yml`**
   - Add `expense-service` (`image: circleup-expense-service:1.0`, `container_name: circleup-expense`, `read_only: true`, `/tmp` tmpfs, `cap_drop: [ALL]`, `no-new-privileges:true`, `mem_limit: 512m`, attached to `circleup-net`, `depends_on: redis: service_healthy`).
   - Add `EXPENSE_UPSTREAM_HOST: ${EXPENSE_UPSTREAM_HOST:-circleup-expense}` to `gateway.environment`.
4. **`.env.example`**
   - Add `EXPENSE_UPSTREAM_HOST=circleup-expense`, `GROUP_SERVICE_URL=http://circleup-group:8083`, and optional `AUTH_TOKEN_VERSION_KEY_PREFIX=circleup:auth`.

---

## 3. Required Upstream Host, Port & Environment Variables

- **Upstream host / internal port:** `circleup-expense:8084`
- **Required `expense-service` environment variables:**
  - `EXPENSE_DB_URL` (or `DB_HOST`, `DB_PORT`, `DB_NAME=circleup_wxgv`, `DB_SSL_MODE=require`)
  - `EXPENSE_DB_USERNAME=circleup_agent3`, `EXPENSE_DB_PASSWORD`
  - `CIRCLEUP_JWT_SECRET`, `JWT_ISSUER=circleup-auth-service`
  - `AUTH_TOKEN_VERSION_KEY_PREFIX=circleup:auth` (matches Auth Service `AUTH_REFRESH_TOKEN_KEY_PREFIX`)
  - `REDIS_HOST=redis`, `REDIS_PORT=6379`, `REDIS_USERNAME`, `REDIS_PASSWORD`, `REDIS_SSL_ENABLED=false`
  - `GROUP_SERVICE_URL=http://circleup-group:8083`

---

## 4. Risks & Dependencies

1. **Group Service dependency:** `expense-service` fails closed (`503`) on every group/expense/balance/settlement endpoint if `circleup-group:8083` is not running on `circleup-net`! Currently `group-service` has no Dockerfile or Compose service yet.
2. **Redis key prefix mismatch risk:** Ensure `AUTH_TOKEN_VERSION_KEY_PREFIX` equals Auth Service's `AUTH_REFRESH_TOKEN_KEY_PREFIX` (`circleup:auth`).
3. **Cold Redis cache miss:** After a Redis flush/restart, valid active JWTs return `401 TOKEN_REVOKED` from `expense-service` until Auth Service refreshes the key.
4. **DB schema permission:** Confirm `circleup_agent3` runs Flyway `V1`–`V3` cleanly on `circleup_wxgv` (`expense_service` schema) when `V1` contains `CREATE SCHEMA IF NOT EXISTS`.

---

## 5. Safe Integration Test Plan (Once Wired)

1. Validate `docker compose config --quiet` and `nginx -t`.
2. Start `expense-service` on `circleup-net` and verify `/actuator/health` (`UP`).
3. Verify unauthenticated `GET http://localhost:8085/api/expenses/group/<uuid>` → `401 UNAUTHORIZED`.
4. Verify malformed/expired/wrong-sig JWT → `401`.
5. Verify revoked JWT (after password change in Auth) → `401 TOKEN_REVOKED`.
6. Verify non-member JWT (with `group-service` running) → `403`.
7. Verify member JWT → `200`/`201`, and spoofed `X-User-Id` header has no effect.
8. Verify isolated Redis outage → `503 AUTH_REVOCATION_UNAVAILABLE`.
9. Verify `/actuator/health` remains blocked (`404`) at the Gateway edge.
