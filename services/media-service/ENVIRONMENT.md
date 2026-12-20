# Media Service Environment Configuration Reference (`media-service`)

Source of truth: [`src/main/resources/application.properties`](src/main/resources/application.properties).  
`media-service` loads optional `.env` properties via `spring.config.import=optional:file:.env[.properties],optional:file:../../.env[.properties]` as well as OS/container environment variables. Never commit real secrets or `.env` files.

---

## 1. Database & HikariCP Pool Variables

`media-service` connects to the shared Render PostgreSQL (`17.12`, database `circleup_wxgv`) using the isolated `media_service` schema (`currentSchema=media_service`, `sslmode=require`, `spring.jpa.hibernate.ddl-auto=validate`, `spring.flyway.create-schemas=false`).

| Exact Variable Name | Scope | Required | Default | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| `DB_HOST` | Shared | No (unless `MEDIA_DB_URL` unset and non-local) | `localhost` | PostgreSQL host |
| `DB_PORT` | Shared | No | `5432` | PostgreSQL port |
| `DB_NAME` | Shared | No | `circleup_wxgv` | Shared PostgreSQL database name (Render PostgreSQL 17.12) |
| `DB_SSL_MODE` | Shared / Override | No | `require` | PostgreSQL `sslmode` parameter (`require` for Render PostgreSQL; set `disable` only for non-TLS local Docker Postgres) |
| `MEDIA_DB_URL` | Media-specific | No | Constructed from `DB_*` | Optional full JDBC URL override (`jdbc:postgresql://...currentSchema=media_service&sslmode=...`) |
| `MEDIA_DB_USERNAME` | Media-specific | **Yes** | *(none)* | PostgreSQL username (e.g. `circleup_agent4`). Note: `media-service` uses `MEDIA_DB_USERNAME`, **not** `DB_USERNAME`. |
| `MEDIA_DB_PASSWORD` | Media-specific | **Yes** | *(none)* | PostgreSQL password. Note: `media-service` uses `MEDIA_DB_PASSWORD`, **not** `DB_PASSWORD`. |
| `MEDIA_DB_POOL_NAME` | Media-specific | No | `media-service-hikari` | HikariCP connection pool name |
| `MEDIA_DB_POOL_MAX_SIZE` | Media-specific | No | `5` | Maximum HikariCP pool size |
| `MEDIA_DB_POOL_MIN_IDLE` | Media-specific | No | `1` | Minimum idle HikariCP connections |
| `MEDIA_DB_POOL_CONNECTION_TIMEOUT_MS` | Media-specific | No | `10000` | HikariCP connection acquisition timeout (ms) |
| `MEDIA_DB_POOL_IDLE_TIMEOUT_MS` | Media-specific | No | `180000` | HikariCP idle connection timeout (ms) |
| `MEDIA_DB_POOL_MAX_LIFETIME_MS` | Media-specific | No | `300000` | HikariCP max connection lifetime (ms) |
| `MEDIA_DB_POOL_KEEPALIVE_TIME_MS` | Media-specific | No | `60000` | HikariCP keepalive interval (ms) |

---

## 2. JWT Authentication Variables

`media-service` validates HS256 JWT access tokens issued by `auth-service` (`JwtProperties`, `JwtValidationService`). It never generates tokens.

| Exact Variable Name | Scope | Required | Default | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| `CIRCLEUP_JWT_SECRET` | Shared | **Yes** (or `JWT_SECRET`) | *(fallback `JWT_SECRET`)* | HS256 signing secret as raw UTF-8 bytes (`>= 32` bytes; not Base64-decoded) |
| `JWT_ISSUER` | Shared | No | `circleup-auth-service` | Expected JWT `iss` claim |

---

## 3. MinIO Object Storage Variables

`media-service` lazily creates two `MinioClient` instances in `MinioClientProvider`: an internal client (`MINIO_ENDPOINT`) for `statObject`/`removeObject` and a public client (`MINIO_PUBLIC_ENDPOINT`) for signing browser-accessible presigned PUT/GET URLs.

| Exact Variable Name | Scope | Required | Default | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| `MINIO_ENDPOINT` | Media / Infra | For storage ops | `http://localhost:9000` | Internal MinIO endpoint URL (`http://` or `https://`) |
| `MINIO_PUBLIC_ENDPOINT` | Media / Infra | No | *(empty — falls back to `MINIO_ENDPOINT`)* | Public/browser-reachable MinIO endpoint URL for presigned PUT/GET URLs |
| `MINIO_ACCESS_KEY` | Media / Infra | For storage ops | *(empty)* | MinIO access key |
| `MINIO_SECRET_KEY` | Media / Infra | For storage ops | *(empty)* | MinIO secret key |
| `MINIO_BUCKET` | Media / Infra | No | `circleup-media` | Target MinIO bucket name |
| `MINIO_REGION` | Media / Infra | No | `us-east-1` | MinIO region |
| `MINIO_PRESIGNED_URL_EXPIRY` | Media-specific | No | `15m` | Presigned upload PUT URL TTL |
| `MINIO_DOWNLOAD_URL_EXPIRY` | Media-specific | No | `15m` | Presigned download GET URL TTL |
| `MINIO_SECURE` | — | **Not supported** | — | Not used by current code. TLS is determined by the `http://` or `https://` scheme in `MINIO_ENDPOINT` and `MINIO_PUBLIC_ENDPOINT`. |

---

## 4. Upload Validation & Scheduled Cleanup Variables

| Exact Variable Name | Scope | Required | Default | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| `MEDIA_IMAGE_ALLOWED_TYPES` | Media-specific | No | `image/jpeg,image/png,image/webp` | Comma-separated allowed image MIME types |
| `MEDIA_IMAGE_MAX_SIZE_BYTES` | Media-specific | No | `10485760` | Maximum allowed image upload size in bytes (`10 MB`) |
| `MEDIA_VIDEO_ALLOWED_TYPES` | Media-specific | For video uploads | *(empty)* | Allowed video MIME types (empty disables video uploads) |
| `MEDIA_VIDEO_MAX_SIZE_BYTES` | Media-specific | For video uploads | `0` | Maximum video size in bytes (`<= 0` disables video uploads) |
| `MEDIA_CLEANUP_ENABLED` | Media-specific | No | `true` | Enables scheduled cleanup of expired `PENDING` and `FAILED` uploads |
| `MEDIA_CLEANUP_PENDING_EXPIRATION` | Media-specific | No | `30m` | Age after which `PENDING` uploads are fenced to `FAILED` |
| `MEDIA_CLEANUP_FAILED_RETENTION` | Media-specific | No | `30m` | Retention window before `FAILED` MinIO objects and DB rows are deleted |
| `MEDIA_CLEANUP_INTERVAL` | Media-specific | No | `15m` | Delay between scheduled cleanup runs |
| `MEDIA_CLEANUP_BATCH_SIZE` | Media-specific | No | `50` | Maximum records processed per cleanup batch |

---

## 5. Group Service Integration Variables

- **HTTP Integration Variables:** None yet. `GroupMembershipClient` currently uses `PendingGroupMembershipClient` (`@Profile("!local-dev")`, failing closed with HTTP `503 GROUP_MEMBERSHIP_UNAVAILABLE`) until Agent 2's `group-service` membership API contract is finalized.
- **Local Testing Profile (`SPRING_PROFILES_ACTIVE`):** Setting `SPRING_PROFILES_ACTIVE=local-dev` activates the test-only `LocalDevGroupMembershipClient` (returns `true` for all membership checks). **Never** enable `local-dev` in production.

---

## 6. Known Configuration Mismatches

1. **Root `.env.example` missing Media/MinIO vars:** Root `.env.example` currently defines `DB_NAME=circleup_wxgv`, `MEDIA_DB_USERNAME`, and `MEDIA_DB_PASSWORD`, but does not yet list `DB_SSL_MODE`, `JWT_ISSUER`, `MINIO_*`, `MEDIA_UPLOAD_*`, or `MEDIA_CLEANUP_*`.
2. **Database credential variable naming:** `media-service` uses role-specific `MEDIA_DB_USERNAME` / `MEDIA_DB_PASSWORD` (matching `AUTH_DB_*` and `EXPENSE_DB_*`), not generic `DB_USERNAME` / `DB_PASSWORD`.
