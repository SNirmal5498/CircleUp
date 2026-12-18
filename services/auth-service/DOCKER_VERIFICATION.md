# CircleUp Auth Service — Docker Verification Report

- **Date:** December 18, 2026
- **Service:** `auth-service` (`services/auth-service/`)
- **Image:** `circleup-auth-service:1.0`
- **Active Profile:** `prod`
- **Container Ports:** Host `8082` → Container `8081`
- **Dependencies:** PostgreSQL 17 (`auth` schema, SSL required) and Redis 7 (`circleup-redis`)

---

## Summary

All Docker production-hardening and runtime verification checks passed after resolving an initial container-level PostgreSQL DNS resolution failure. No secrets, passwords, or JWT signing keys were baked into the image or logged during verification.

| # | Verification Area | Result | Status |
| :--- | :--- | :--- | :--- |
| 1 | Container startup & Docker `HEALTHCHECK` | `Health=healthy`, `/actuator/health` HTTP `200` (`UP`) | PASS |
| 2 | Non-root container execution | `uid=10001(appuser) gid=10001(appgroup)` | PASS |
| 3 | PostgreSQL 17 connectivity & `auth` schema | Connected with SSL; Flyway schema `auth` validated (`v1`) | PASS |
| 4 | Login API invalid credentials | HTTP `401` ADR 0001 `INVALID_CREDENTIALS` | PASS |
| 5 | Redis brute-force protection | 5 × `401`, 6th attempt → HTTP `429` `LOGIN_ATTEMPTS_EXCEEDED` | PASS |
| 6 | Redis hashed-key privacy | Keys use SHA-256 digests (`circleup:auth:*`); no raw PII | PASS |
| 7 | Redis unavailable (`FAIL_CLOSED`) | HTTP `503` `RATE_LIMITER_UNAVAILABLE` when Redis paused | PASS |
| 8 | Graceful Spring Boot shutdown | Tomcat graceful shutdown drained & completed cleanly | PASS |
| 9 | Container restart & final health check | `Restart=unless-stopped`, `Health=healthy` after restart | PASS |

---

## Detailed Verification Tests

### 1. Docker Container Startup and Health Status

* **Test Objective:** Verify that the hardened `circleup-auth-service:1.0` container starts cleanly with the `prod` profile, passes the built-in Docker `HEALTHCHECK`, and exposes only minimal Actuator health status.
* **Command Used:**
  ```powershell
  docker inspect circleup-auth-verify --format "Image={{.Config.Image}} Restart={{.HostConfig.RestartPolicy.Name}} Health={{.State.Health.Status}}"
  curl.exe -i http://localhost:8082/actuator/health
  ```
* **Expected Result:**
  * Container reports `Health=healthy` and `Restart=unless-stopped`.
  * `GET /actuator/health` returns HTTP `200` with `status: "UP"` and no internal database or Redis details.
* **Actual Observed Result:**
  * `Image=circleup-auth-service:1.0 Restart=unless-stopped Health=healthy`.
  * Spring Boot started with `The following 1 profile is active: "prod"` and exposed only `1` endpoint beneath `/actuator`.
  * `GET /actuator/health` returned HTTP `200` with `{"groups":["liveness","readiness"],"status":"UP"}`.
* **Status:** **PASS**

---

### 2. Non-Root Container Execution (UID/GID `10001`)

* **Test Objective:** Confirm the JVM process inside the container executes as the unprivileged `appuser` (`10001:10001`) rather than `root`.
* **Command Used:**
  ```powershell
  docker inspect circleup-auth-verify --format "User={{.Config.User}}"
  docker exec circleup-auth-verify sh -c "id"
  ```
* **Expected Result:** Container user config and runtime `id` report UID/GID `10001` (`appuser`/`appgroup`).
* **Actual Observed Result:**
  * `User=10001:10001`
  * `uid=10001(appuser) gid=10001(appgroup) groups=10001(appgroup)`
* **Status:** **PASS**

---

### 3. PostgreSQL 17 Connectivity and `auth` Schema

* **Test Objective:** Verify SSL connectivity to PostgreSQL 17, HikariCP pool initialization, Flyway schema validation on the `auth` schema, and Hibernate `ddl-auto=validate`.
* **Command Used:**
  ```powershell
  docker logs circleup-auth-verify
  ```
* **Expected Result:** HikariCP connects over SSL (`currentSchema=auth&sslmode=require`), Flyway validates schema `auth` at version `1`, and Hibernate initializes cleanly.
* **Actual Observed Result:**
  * **Initial Issue & Recovery:** On an initial attempt inside the container, PostgreSQL DNS resolution failed (`java.net.UnknownHostException` for the managed PostgreSQL host). After checking DNS resolution and restarting the container, hostname resolution succeeded cleanly.
  * Subsequent startup logs confirmed connection to PostgreSQL `17.12` (`currentSchema=auth&sslmode=require`), `Flyway` schema `auth` validated at version `1` (`Schema "auth" is up to date. No migration necessary`), and `EntityManagerFactory` initialization succeeded.
* **Status:** **PASS**

---

### 4. Login API Invalid-Credentials Test (`401`)

* **Test Objective:** Verify `POST /api/auth/login` rejects invalid credentials with HTTP `401 Unauthorized` in the standardized ADR 0001 `ApiErrorResponse` format without leaking account existence.
* **Command Used:**
  ```powershell
  curl.exe -i -s -X POST http://localhost:8082/api/auth/login `
    -H "Content-Type: application/json" `
    -d "@login-test.json"
  ```
  *(Where `login-test.json` contains a non-existent probe address and test password.)*
* **Expected Result:** HTTP `401 Unauthorized` with JSON fields `status: 401`, `code: "INVALID_CREDENTIALS"`, `message: "Invalid email or password."`, `path: "/api/auth/login"`, and `correlationId`.
* **Actual Observed Result:** Returned HTTP `401` with the ADR 0001 JSON payload (`code: "INVALID_CREDENTIALS"`, `message: "Invalid email or password."`, `path: "/api/auth/login"`, and a generated `X-Request-Id` / `correlationId`).
* **Status:** **PASS**

---

### 5. Redis Brute-Force Protection (`401` Followed by `429`)

* **Test Objective:** Confirm repeated failed login attempts are tracked in Redis and enforce a 5-minute cooldown once the configured threshold (`5` failed attempts within `5m`) is exceeded.
* **Command Used:**
  ```powershell
  1..6 | ForEach-Object {
    curl.exe -i -s -X POST http://localhost:8082/api/auth/login `
      -H "Content-Type: application/json" `
      -d "@login-test.json"
  }
  ```
* **Expected Result:** Attempts `1`–`5` return HTTP `401 INVALID_CREDENTIALS`; attempt `6` returns HTTP `429 Too Many Requests` with `Retry-After` header and `code: "LOGIN_ATTEMPTS_EXCEEDED"`.
* **Actual Observed Result:**
  * Attempts `1`–`5` returned HTTP `401` (`INVALID_CREDENTIALS`).
  * Attempt `6` returned HTTP `429` with `Retry-After` and ADR 0001 payload (`code: "LOGIN_ATTEMPTS_EXCEEDED"`).
  * Container logs emitted `WARN ... RedisLoginAttemptService : Login brute-force cooldown activated for clientIp=172.20.0.1 cooldownSeconds=300` with no email or password logged.
* **Status:** **PASS**

---

### 6. Redis Hashed-Key Privacy Verification

* **Test Objective:** Verify Redis keys created by `auth-service` do not expose raw user email addresses, client IP addresses, passwords, or JWTs.
* **Command Used:**
  ```powershell
  docker exec circleup-redis redis-cli keys "circleup:auth:*"
  ```
* **Expected Result:** All keys under `circleup:auth:` use fixed-length SHA-256 hex digests (`circleup:auth:rl:<endpoint>:<sha256>` and `circleup:auth:bf:<fail|block>:<sha256>`) with automatic TTLs.
* **Actual Observed Result:** Redis contained only SHA-256 hashed keys under `circleup:auth:rl:*` and `circleup:auth:bf:*`; no raw email addresses, IPs, passwords, or tokens appeared in the Redis keyspace.
* **Status:** **PASS**

---

### 7. Redis Unavailable Fail-Closed Test (`503` with `RATE_LIMITER_UNAVAILABLE`)

* **Test Objective:** Verify that under the default `FAIL_CLOSED` policy, an unavailable Redis instance blocks login/registration attempts with HTTP `503 Service Unavailable` rather than silently bypassing rate limiting.
* **Command Used:**
  ```powershell
  docker pause circleup-redis
  curl.exe -i -s -X POST http://localhost:8082/api/auth/login `
    -H "Content-Type: application/json" `
    -d "@login-test.json"
  docker unpause circleup-redis
  ```
* **Expected Result:** HTTP `503 Service Unavailable` with `Retry-After` header and ADR 0001 JSON payload (`code: "RATE_LIMITER_UNAVAILABLE"`), without exposing internal Redis host/port or driver exception details.
* **Actual Observed Result:**
  * With `circleup-redis` paused, Redis health checks logged `QueryTimeoutException: Redis command timed out`, and `POST /api/auth/login` returned HTTP `503` with `code: "RATE_LIMITER_UNAVAILABLE"` and `Retry-After`.
  * After `docker unpause circleup-redis`, Redis connectivity recovered automatically.
* **Status:** **PASS**

---

### 8. Graceful Spring Boot Shutdown

* **Test Objective:** Verify that `docker stop` delivers `SIGTERM` directly to the JVM (PID 1) and triggers Spring Boot graceful shutdown (`server.shutdown=graceful`).
* **Command Used:**
  ```powershell
  docker stop circleup-auth-verify
  docker logs --tail 20 circleup-auth-verify
  ```
* **Expected Result:** Tomcat initiates and completes graceful shutdown cleanly without forced `SIGKILL`.
* **Actual Observed Result:**
  * Logs recorded:
    * `o.s.boot.tomcat.GracefulShutdown : Commencing graceful shutdown. Waiting for active requests to complete`
    * `o.s.boot.tomcat.GracefulShutdown : Graceful shutdown complete`
* **Status:** **PASS**

---

### 9. Container Restart and Final Health Verification

* **Test Objective:** Confirm the container restarts cleanly, reconnects to PostgreSQL 17 and Redis 7, and returns to `healthy` status.
* **Command Used:**
  ```powershell
  docker start circleup-auth-verify
  docker inspect circleup-auth-verify --format "Status={{.State.Status}} Health={{.State.Health.Status}} Restart={{.HostConfig.RestartPolicy.Name}}"
  ```
* **Expected Result:** Container enters `running` state, completes startup under `prod` profile, and passes Docker `HEALTHCHECK` (`healthy`).
* **Actual Observed Result:**
  * After startup completed (`Started AuthServiceApplication`), `docker inspect` confirmed `Status=running`, `Health=healthy`, and `Restart=unless-stopped`, with `/actuator/health` returning HTTP `200` (`UP`).
* **Status:** **PASS**

---

### 10. Hardened Container Runtime Security Verification (`circleup-auth-hardened-verify`)

* **Test Objective:** Verify that the rebuilt `circleup-auth-service:1.0` image (including HikariCP `idle-timeout=180000`, `max-lifetime=300000`, `keepalive-time=60000`, `connection-timeout=10000`) runs cleanly under strict Linux container restrictions without breaking startup, PostgreSQL, Redis rate limiting, JWT endpoints, or graceful shutdown.
* **Hardened Docker Command Used:**
  ```powershell
  docker run -d `
    --name circleup-auth-hardened-verify `
    --network circleup-net `
    --restart unless-stopped `
    -p 8083:8081 `
    --read-only `
    --tmpfs /tmp:rw,noexec,nosuid,size=64m `
    --cap-drop ALL `
    --security-opt no-new-privileges:true `
    --memory 768m `
    -e SPRING_PROFILES_ACTIVE=prod `
    -e REDIS_HOST=circleup-redis `
    -e REDIS_PORT=6379 `
    --env-file .env `
    circleup-auth-service:1.0
  ```
* **Runtime Checks & Observed Results:**
  1. **Startup & Health (`--read-only`, `--memory 768m`):** Container became `Health=healthy` (`Started AuthServiceApplication in 27.386 seconds`), memory usage observed at `358.8MiB / 768MiB`, `GET /actuator/health` returned HTTP `200` (`{"groups":["liveness","readiness"],"status":"UP"}`), and `GET /v3/api-docs` returned HTTP `401`.
  2. **Non-root, Zero Capabilities, `no-new-privileges`, Read-Only RootFS:**
     * `id` → `uid=10001(appuser) gid=10001(appgroup) groups=10001(appgroup)`
     * `/proc/1/status` → `CapEff: 0000000000000000`, `NoNewPrivs: 1`
     * `/` mounted `ro` (`touch /app/ro-test` failed with `Read-only file system`)
     * `/tmp` mounted `tmpfs (rw,nosuid,nodev,noexec,size=65536k)` containing `hsperfdata_appuser`, `tomcat.8081.*`, and `tomcat-docbase.8081.*`.
  3. **End-to-End Auth & JWT Flow:**
     * `POST /api/auth/register` → HTTP `201` (`Bearer`, `expiresInSeconds: 900`, `ROLE_USER`)
     * `POST /api/auth/login` (valid) → HTTP `200` (`Bearer`)
     * `GET /api/auth/me` (valid Bearer JWT) → HTTP `200` (`id` + `["ROLE_USER"]`); without JWT → HTTP `401` (`UNAUTHORIZED`)
     * `POST /api/auth/login` (wrong password) → HTTP `401` (`INVALID_CREDENTIALS`)
  4. **Redis Brute-Force Protection:** Repeated failed logins for a dummy probe email returned `401` (`INVALID_CREDENTIALS`) on attempts `1`–`5` and HTTP `429` (`LOGIN_ATTEMPTS_EXCEEDED`, `Retry-After: 300`) on attempt `6`.
  5. **Graceful Shutdown & Restart Recovery:**
     * `docker stop circleup-auth-hardened-verify` exited cleanly (`ExitCode=143` on `SIGTERM`), logging `Tomcat GracefulShutdown complete`, `Closing JPA EntityManagerFactory`, and `HikariPool-1 - Shutdown completed`.
     * `docker start circleup-auth-hardened-verify` restarted cleanly and returned to `Health=healthy` (`GET /actuator/health` → `200 UP`).
  6. **Cleanup:** Stopped and removed only the temporary `circleup-auth-hardened-verify` container (`circleup-auth-verify` and `circleup-redis` left running untouched).
* **Failures Observed:** None.
* **Status:** **PASS**
