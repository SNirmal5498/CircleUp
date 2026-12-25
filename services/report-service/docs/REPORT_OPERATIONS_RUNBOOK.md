# CircleUp Report Service — Operations Runbook

## 1. Service Overview
- **Service:** `report-service` (`circleup-report`)
- **Internal Port:** `8090` (never exposed directly to host; routed via NGINX Gateway `/api/reports`)
- **Database:** Shared PostgreSQL `circleup_wxgv`, isolated schema `report_service` (Flyway `V1` & `V2`)
- **Shared Dependencies:** PostgreSQL (`report_service`), Valkey (`circleup-valkey:6379` for JWT `:tv:` revocation + distributed rate limiting)
- **Health Endpoints (internal only; Gateway blocks `/actuator` with `404`):**
  - `GET http://localhost:8090/actuator/health` (overall)
  - `GET http://localhost:8090/actuator/health/liveness`
  - `GET http://localhost:8090/actuator/health/readiness`
- **Metrics Endpoint (opt-in, internal and authenticated):**
  - Enable it only for deployments that collect these metrics by setting Spring Boot's `MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE` environment variable to `health,metrics`. The default exposes only health.
  - `GET http://localhost:8090/actuator/metrics`
  - Custom bounded counters:
    - `circleup.report.rate_limit.checks{outcome=allowed|rejected|unavailable|disabled}`
    - `circleup.report.created{target_type=USER|GROUP}`
    - `circleup.report.moderation.decisions{action=START_REVIEW|RESOLVE|REJECT}`

## 2. Startup & Health Verification
```powershell
docker compose up -d --no-deps report-service
docker ps --filter name=circleup-report
docker exec circleup-report wget -qO- http://localhost:8090/actuator/health
```
Expected: `{"groups":["liveness","readiness"],"status":"UP"}` and container status `(healthy)`.

## 3. Distributed Rate Limiter Operations
- **Algorithm:** Atomic Lua sliding-window script over Valkey sorted set.
- **Key prefix:** `circleup:report:rate:<userId>` (`REPORT_RATE_LIMIT_KEY_PREFIX`).
- **Defaults:** `REPORT_RATE_LIMIT_ENABLED=true`, `REPORT_RATE_LIMIT_MAX_REQUESTS=10`, `REPORT_RATE_LIMIT_WINDOW=1m`.
- **Responses:** `429 RATE_LIMIT_EXCEEDED` (quota exhausted); `503 RATE_LIMITER_UNAVAILABLE` (Valkey unreachable — fail-closed).
- **Important:** Never run `FLUSHALL` / `FLUSHDB` on shared Valkey (it holds Auth token-version revocation keys).

## 4. Incident Response Matrix

| Symptom | First Diagnostic | Safe Recovery | Do NOT Do |
|---|---|---|---|
| `circleup-report` unhealthy / `503` | `docker exec circleup-report wget -qO- http://localhost:8090/actuator/health` | Check Valkey (`circleup-valkey`) & PostgreSQL reachability; restart only affected container | Do not restart entire stack blindly |
| `circleup-valkey` crash loop | `docker logs --tail 30 circleup-valkey` | Check `infrastructure/valkey/start-valkey.sh` uses LF endings (`.gitattributes`: `*.sh text eol=lf`) | Do not flush Valkey or disable ACL |
| Unexpected `503 RATE_LIMITER_UNAVAILABLE` | Check `circleup-report` logs & Valkey `ping` | Restore Valkey connectivity; verify `VALKEY_USERNAME` / `VALKEY_PASSWORD` | Do not bypass rate limiter in prod |
| Excessive `429` | Inspect `circleup.report.rate_limit.checks{outcome=rejected}` | Verify client retry loops; adjust `REPORT_RATE_LIMIT_MAX_REQUESTS` only if approved | Do not disable auth or edge limit |
| Unexpected `401` / `403` | Verify JWT `iss`, `alg=HS256`, `exp`, `tokenType=ACCESS`, `ver`, `roles` | Re-authenticate via Auth Service | Do not log or paste raw JWTs |
| Flyway migration failure | `docker logs --tail 50 circleup-report` | Fix migration forward-only; validate checksums | Do not edit applied `V1`/`V2` files |

## 5. Backup & Restore (PostgreSQL `report_service`)
- **Backup scope (schema-only, non-destructive):**
  ```bash
  pg_dump -h "$DB_HOST" -U "$DB_USER" -d circleup_wxgv --schema=report_service --format=custom -f report_service_$(date +%Y%m%d).dump
  ```
- **Restore verification:** Always test restores into an isolated disposable PostgreSQL database first, verify `flyway_schema_history`, `reports`, and `moderation_actions` row counts, and never overwrite live `report_service` without approved maintenance window.
- **Audit preservation:** `moderation_actions` is append-only; preserve its rows across migrations and restores.

## 6. Recommended External Monitoring & Alerts *(requires external stack)*
- **Prometheus/Grafana scraping:** Add `micrometer-registry-prometheus` in a future iteration and scrape `/actuator/prometheus` over internal Docker network only.
- **Suggested alerts:**
  - Service readiness `!= UP` for `> 1m` (Critical)
  - `5xx` ratio `> 2%` over `5m` (High)
  - `circleup.report.rate_limit.checks{outcome="unavailable"} > 0` for `> 1m` (Critical — Valkey outage)
  - Sustained `outcome="rejected"` spike above baseline (Warning — abuse/client loop)
  - p95 latency `> 1s` over `5m` (Warning)
