# CircleUp NGINX API Gateway (`gateway/nginx`)

Single HTTP reverse-proxy entry point for CircleUp frontend applications (`member-web` on `:5173`, `admin-portal` on `:5174`) on host port `8080` (container port `8080`, running as non-root `nginx` UID/GID `101`).

---

## Architecture & Routing

| Route Pattern | Behavior / Upstream | Status |
| :--- | :--- | :--- |
| `GET /health` | Returns HTTP `200` `{"status":"UP","service":"circleup-gateway"}` | Active |
| `/api/auth/` | Proxies to `http://${AUTH_UPSTREAM_HOST}:8081` (default `circleup-auth`) | Active |
| `/api/groups` | Returns ADR 0001 JSON `503 SERVICE_UNAVAILABLE` | Placeholder (pending Agent 2 contract) |
| `/api/media` | Returns ADR 0001 JSON `503 SERVICE_UNAVAILABLE` | Placeholder (pending Agent 4 contract) |
| `/actuator/**`, `/swagger-ui/**`, `/v3/api-docs/**` | Blocked externally (`404 RESOURCE_NOT_FOUND` JSON) | Security rule |
| Unknown `/api/**` and `/` | Returns ADR 0001 JSON `404 RESOURCE_NOT_FOUND` | Active |

---

## Security & Forwarding Behavior

* **Non-root & Read-Only Runtime:** Based on `nginxinc/nginx-unprivileged:1.27-alpine` (UID/GID `101`), listening on unprivileged port `8080` so `--cap-drop ALL`, `--security-opt no-new-privileges:true`, `--read-only`, and `--tmpfs /tmp` work without `CAP_NET_BIND_SERVICE`.
* **Safe Client IP Overwriting:** Overwrites both `X-Real-IP` and `X-Forwarded-For` with `$remote_addr` (never `$proxy_add_x_forwarded_for`), preventing client-side header spoofing at the gateway edge.
* **Correlation ID (`X-Request-Id`):** Preserves valid incoming `X-Request-Id` headers (`^[A-Za-z0-9._:/-]{1,128}$`) or assigns NGINX `$request_id`, forwarding it upstream and returning it to callers.
* **Known Limitation (Existing Auth Container):** The standalone `circleup-auth-verify` container currently has `AUTH_RATE_LIMIT_TRUST_FORWARDED_HEADERS=false`, so Auth Service still attributes proxied requests to NGINX's container IP rather than individual client IPs. Once Auth Service is deployed strictly behind NGINX on `circleup-net` with `AUTH_RATE_LIMIT_TRUST_FORWARDED_HEADERS=true`, per-client IP rate limiting through the gateway will be active.

---

## Build & Run

```powershell
docker build -t circleup-gateway:1.0 gateway/nginx

docker run -d `
  --name circleup-gateway-verify `
  --network circleup-net `
  --restart unless-stopped `
  -p 8080:8080 `
  --read-only `
  --tmpfs /tmp:rw,noexec,nosuid,size=32m `
  --cap-drop ALL `
  --security-opt no-new-privileges:true `
  --memory 128m `
  -e AUTH_UPSTREAM_HOST=circleup-auth-verify `
  circleup-gateway:1.0
```

## Verification Results (2026-12-18)

Verification was performed against the temporary hardened container `circleup-gateway-verify` (`circleup-gateway:1.0`) on `circleup-net` mapped to host port `8088:8080` (`AUTH_UPSTREAM_HOST=circleup-auth-verify`), leaving host port `8080` (`PID 5760`), `circleup-auth-verify`, and `circleup-redis` untouched. The temporary container was stopped and removed after testing.

| Check | Result | Details |
| --- | --- | --- |
| Config & template syntax (`nginx -t` / `nginx -T`) | PASS | Validated both unset `AUTH_UPSTREAM_HOST` (`http://circleup-auth:8081`) and `AUTH_UPSTREAM_HOST=circleup-auth-verify` (`http://circleup-auth-verify:8081`) |
| Non-root & runtime hardening | PASS | `uid=101(nginx) gid=101(nginx)`, `ReadOnly=true`, `CapDrop=[ALL]`, `CapEff: 0000000000000000`, `NoNewPrivs: 1`, `touch /etc/nginx/ro-test` blocked (`Read-only file system`), `HEALTHCHECK` status `healthy` |
| Gateway health (`GET /health`) | PASS | HTTP `200`, `{"status":"UP","service":"circleup-gateway"}`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, generated `X-Request-Id` |
| Register (`POST /api/auth/register`) | PASS | HTTP `201`, `X-Request-Id` (`gw-reg-1`) propagated, `tokenType=Bearer`, `role=ROLE_USER` |
| Login (`POST /api/auth/login`) | PASS | HTTP `200`, `X-Request-Id` (`gw-login-1`) propagated, returned `userId` |
| Protected route (`GET /api/auth/me`) | PASS | Valid Bearer JWT -> HTTP `200` (`["ROLE_USER"]`); missing JWT -> HTTP `401` ADR JSON (`code="UNAUTHORIZED"`) |
| Invalid login credentials | PASS | Wrong password -> HTTP `401` ADR JSON (`code="INVALID_CREDENTIALS"`, `correlationId="gw-bad-1"`) |
| Placeholder routes (`/api/groups*`, `/api/media*`) | PASS | HTTP `503` ADR JSON (`code="SERVICE_UNAVAILABLE"`) |
| Blocked & unknown routes | PASS | `/actuator/health`, `/actuator/info`, `/swagger-ui/index.html`, `/swagger-ui.html`, `/v3/api-docs`, `/api/unknown/route`, `/api/unknown` -> HTTP `404` ADR JSON (`code="RESOURCE_NOT_FOUND"`) |
| Correlation ID sanitization | PASS | Unsafe `X-Request-Id: bad<script>` rejected and replaced with a generated request ID |
| Spoofed `X-Forwarded-For` / `X-Real-IP` overwrite | PASS | Echo upstream probe (`circleup-echo-upstream`) observed `X-Forwarded-For: 172.20.0.1` and `X-Real-IP: 172.20.0.1` (`$remote_addr`), overwriting spoofed `203.0.113.99, 198.51.100.2` |
| Upstream unreachable fallback | PASS | HTTP `502` ADR JSON (`code="UPSTREAM_UNAVAILABLE"`) |
| Restart & graceful shutdown | PASS | `docker stop` exited with `ExitCode=0`; `docker start` returned to `healthy` and `GET /health` returned `200` |

### Known Limitation

- `circleup-auth-verify` runs with `AUTH_RATE_LIMIT_TRUST_FORWARDED_HEADERS=false`, so Auth Service does not currently read `X-Real-IP` / `X-Forwarded-For` from the gateway and sees the NGINX container IP instead of individual client IPs. Per-client Redis rate limiting behind NGINX is **not** verified end-to-end yet.
