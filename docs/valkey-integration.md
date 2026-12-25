# CircleUp — Valkey Integration (JWT Revocation & Distributed Cache)

CircleUp uses **Valkey** (`valkey/valkey:8.1.3-alpine`, pinned) as the shared in-memory state store across all five Spring Boot microservices. Because Valkey is RESP2/RESP3 wire-compatible with Redis, all services reuse Spring Data Redis / Lettuce with zero extra client dependencies.

## Architecture

```mermaid
flowchart LR
    AUTH["Auth Service (sole writer)"] -->|"SET circleup:auth:tv:<userId>"| VALKEY["Valkey 8.1.3 (internal circleup-net)"]
    USER["User Service"] -->|"GET tv (fail-closed)\nGET/SET/DEL profile cache (fail-open)"| VALKEY
    GROUP["Group Service"] -->|"GET tv (fail-closed)"| VALKEY
    EXP["Expense Service"] -->|"GET tv (fail-closed)"| VALKEY
    MEDIA["Media Service"] -->|"GET tv (fail-closed)"| VALKEY
```

- **Internal only:** No host port is exposed. Only backend services on `circleup-net` can reach Valkey.
- **Hardened container:** `user: "999:999"`, `read_only: true`, `tmpfs /data`, `cap_drop: ALL`, `no-new-privileges:true`, `mem_limit: 128m`.
- **Persistence:** Disabled (`--save "" --appendonly no`) because PostgreSQL (`auth.users.token_version`) is the authoritative source of truth. After a Valkey restart, missing keys fail closed (`401 TOKEN_REVOKED`) until users re-authenticate and Auth Service repopulates `<prefix>:tv:<userId>`.

## JWT Token-Version Revocation

- **Sole writer:** `auth-service` writes `<prefix>:tv:<userId>` (decimal non-negative version or `DISABLED`) on registration, login, logout, disable, and token-version increments.
- **Read-only validators:** `user-service`, `group-service`, `expense-service`, and `media-service` strictly execute `GET <prefix>:tv:<userId>`.
- **Failure policy (fail-closed):**
  - Missing, `DISABLED`, corrupt, or mismatched version → `401 TOKEN_REVOKED`.
  - Valkey unavailable / timeout → `503 AUTH_REVOCATION_UNAVAILABLE`.

## Cache-Aside User Directory Summaries

- **Service:** `user-service` (`UserProfileCacheService`).
- **Key format:** `circleup:cache:user:summary:<lowercase-uuid>`.
- **Cached fields:** `userId`, `fullName`, `profileImage` only (never email, passwords, JWTs, or roles).
- **Serialization:** Versioned Base64 URL-safe format (`v1|<name>|<image>`) — no polymorphic JSON deserialization risk.
- **Default TTL:** `5m` (`USER_PROFILE_CACHE_TTL`).
- **Invalidation:** Evicted on `UserService.updateUser(...)`.
- **Failure policy (fail-open):** Ordinary cache read/write/delete errors log a warning and fall back to PostgreSQL so unrelated reads stay available.
- **What is NOT cached:** Group membership authorization (`ValidateMembership`) is **never** cached so member removal and group archival take effect immediately.

## Environment Variables

| Variable | Default | Purpose |
|---|---|---|
| `VALKEY_HOST` | `valkey` | Internal Valkey hostname (no `redis` alias) |
| `VALKEY_PORT` | `6379` | Internal Valkey port |
| `VALKEY_DATABASE` | `0` | Logical DB index |
| `VALKEY_USERNAME` | *(empty)* | Optional ACL username |
| `VALKEY_PASSWORD` | *(empty)* | Optional password |
| `VALKEY_SSL_ENABLED` | `false` | Enable TLS when using managed Valkey |
| `VALKEY_TIMEOUT` | `2s` | Command timeout |
| `VALKEY_CONNECT_TIMEOUT` | `2s` | Connection timeout |
| `AUTH_TOKEN_VERSION_KEY_PREFIX` | `circleup:auth` | Shared key namespace for `:tv:<userId>` |
| `USER_PROFILE_CACHE_ENABLED` | `true` | Toggle user summary cache-aside |
| `USER_PROFILE_CACHE_TTL` | `5m` | TTL for cached user summaries |

## Retained Redis-Compatible Libraries

CircleUp uses **Valkey** exclusively as the server. Spring Boot 4.2.0 connects using the standard RESP-compatible client libraries:
- `spring-boot-starter-data-redis` / Lettuce (`StringRedisTemplate`)
- Spring property prefix `spring.data.redis.*` and Actuator health indicator ID `redis`

These library/property names are retained strictly for wire-protocol compatibility with Valkey 8.1 and do **not** run a Redis server.

## Local Development & Verification

```powershell
docker compose up -d valkey
docker exec circleup-valkey valkey-cli ping
mvn -B -f services/user-service/pom.xml -Dtest=UserProfileCacheServiceTest test
```
