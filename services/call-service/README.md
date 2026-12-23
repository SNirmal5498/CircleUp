# CircleUp Call Service

Agent 4-owned Spring Boot microservice managing group audio/video call sessions, participant lifecycle, group-membership authorization, and LiveKit SFU room/token integration.

- **Port:** `8091` (internal)
- **PostgreSQL Schema:** `call_service` (`call_sessions`, `call_participants`)
- **Authentication:** HS256 JWT (validation-only) + read-only Valkey `circleup:auth:tv:<userId>` revocation check (fail-closed `401` / `503`).
- **Group Authorization:** `GroupMembershipClient` supporting gRPC + TLS 1.3 + mandatory mTLS (`circleup.group.v1.GroupService/ValidateMembership`) with REST fallback (`GROUP_SERVICE_TRANSPORT=rest|grpc`).
- **LiveKit SFU:** Behind `LiveKitClient` / `DefaultLiveKitClient`. **Never fakes** room creation or tokens — fails closed with HTTP `503 LIVEKIT_UNAVAILABLE` when `LIVEKIT_ENABLED=false` or credentials are missing/unreachable.

## REST API (all require Bearer JWT)

| Method | Path | Purpose | Statuses |
|---|---|---|---|
| `POST` | `/api/calls` | Start group call (creates LiveKit room + returns join token) | `201`, `400`, `401`, `403`, `409`, `503` |
| `POST` | `/api/calls/{callId}/join` | Join active call (issues participant token) | `200`, `401`, `403`, `404`, `409`, `503` |
| `POST` | `/api/calls/{callId}/leave` | Mark authenticated participant `LEFT` | `200`, `401`, `403`, `404`, `503` |
| `POST` | `/api/calls/{callId}/end` | End active call (creator only) + cleanup LiveKit room | `200`, `401`, `403`, `404`, `409`, `503` |
| `GET` | `/api/calls/{callId}` | Fetch call details and participants (group member only) | `200`, `401`, `403`, `404`, `503` |
| `GET` | `/api/calls/groups/{groupId}` | List group call history newest-first (group member only) | `200`, `401`, `403`, `503` |

## Required Environment Variables
- Database: `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_SSL_MODE`, `CALL_DB_USERNAME`, `CALL_DB_PASSWORD`
- Security: `CIRCLEUP_JWT_SECRET`, `JWT_ISSUER`, `AUTH_TOKEN_VERSION_KEY_PREFIX`
- Valkey: `VALKEY_HOST`, `VALKEY_PORT`, `VALKEY_USERNAME`, `VALKEY_PASSWORD`, `VALKEY_SSL_ENABLED`
- Group Service: `GROUP_SERVICE_TRANSPORT` (`rest` | `grpc`), `GROUP_SERVICE_URL`, `GROUP_SERVICE_GRPC_TARGET`, `GRPC_TLS_ENABLED`, `GRPC_CLIENT_CERT_CHAIN_PATH`, `GRPC_CLIENT_PRIVATE_KEY_PATH`, `GRPC_TRUST_CERT_PATH`
- LiveKit: `LIVEKIT_ENABLED` (`false` by default), `LIVEKIT_URL`, `LIVEKIT_API_KEY`, `LIVEKIT_API_SECRET` (min 32 bytes), `LIVEKIT_TOKEN_TTL`

## Running Tests
```powershell
mvn -B -f services/call-service/pom.xml test
```

## Required Agent 1 Integration Steps
1. Provision `call_service` schema on shared PostgreSQL (`circleup_wxgv`).
2. Add `call-service` to root `docker-compose.yml` (`circleup-net` + `circleup-grpc-net`, read-only `call-client` cert mounts).
3. Add `circleup-call` to Group Service `GRPC_ALLOWED_CLIENTS` and generate `call-client.{crt,key}` (`SAN: DNS:circleup-call`).
4. Add `location ^~ /api/calls` route in `gateway/nginx/conf.d/default.conf.template`.
5. Provision LiveKit SFU container (`7880`) and supply `LIVEKIT_*` secrets.
6. Add `call-service` build/test job and `group_service.proto` parity check in `.github/workflows/ci.yml`.
