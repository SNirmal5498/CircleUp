# CircleUp Media Service (`media-service`)

Album and media metadata microservice for CircleUp (`server.port=8087`, base path `/api/media`), built with **Java 21**, **Spring Boot 4.2.0**, **Spring Security** (validation-only HS256 JWT), **Spring Data JPA / Hibernate**, **Flyway**, **PostgreSQL** (`circleup_wxgv` shared database, `media_service` schema), and **MinIO** object storage.

---

## 1. Architecture Diagram

```mermaid
flowchart LR
  Browser["Member Web (React + Vite :5173)"] -->|"1. /api/media/* (Bearer JWT)"| Gateway["NGINX API Gateway (:8085)"]
  Gateway -->|"Proxy :8087"| Media["Media Service (:8087)"]
  Media -->|"Metadata & Flyway (media_service schema)"| Postgres["PostgreSQL 17.12 (circleup_wxgv)"]
  Media -->|"statObject / removeObject (MINIO_ENDPOINT)"| MinIO["MinIO (:9000 / circleup-media)"]
  Browser -->|"2. Direct Presigned PUT / GET (no JWT, credentials: omit)"| MinIO
```

---

## 2. Technology Stack

- **Language & Runtime:** Java 21, Maven Wrapper (`mvnw.cmd` / `mvnw`)
- **Framework:** Spring Boot `4.2.0` (Web, Validation, Security, Data JPA, Actuator)
- **Database & Migrations:** PostgreSQL `17.12`, HikariCP, Hibernate (`ddl-auto=validate`), Flyway (`media_service` schema)
- **Object Storage:** MinIO (`io.minio:minio`) with presigned `PUT`/`GET` URLs
- **Authentication:** Validation-only HS256 JWT (`jjwt`)
- **API Docs (local-dev only):** `springdoc-openapi-starter-webmvc-ui`
- **Frontend Client:** React 19, TypeScript, Vite (`frontend/member-web/src/features/media/`)

---

## 3. Project Folder Structure

```text
services/media-service/
├── Dockerfile
├── .dockerignore
├── .env.example
├── ENVIRONMENT.md
├── README.md
├── pom.xml
└── src/
    ├── main/java/com/circleup/media/
    │   ├── client/          # GroupMembershipClient (Pending fail-closed vs LocalDev)
    │   ├── config/          # Security, MinIO, JWT, Cleanup, LocalDevSwaggerConfig
    │   ├── controller/      # AlbumController, MediaController
    │   ├── dto/             # Request/response records & pagination DTOs
    │   ├── entity/          # Album, MediaItem, AlbumVisibility, MediaType, UploadStatus
    │   ├── exception/       # GlobalExceptionHandler & domain exceptions
    │   ├── repository/      # AlbumRepository, MediaRepository (with fencing queries)
    │   ├── security/        # JwtAuthenticationFilter, JwtValidationService
    │   ├── service/         # AlbumService, MediaService, MediaCleanupService
    │   └── storage/         # MinioMediaStorageClient, MinioClientProvider
    ├── main/resources/
    │   ├── application.properties
    │   ├── application-local-dev.properties
    │   └── db/migration/V1__init_media_schema.sql
    └── test/                # JUnit 5 + Spring Boot + H2 (PostgreSQL mode) tests
```

---

## 4. Prerequisites

- Docker Desktop (for Gateway, Redis, MinIO, Auth Service, Media Service)
- Java 21 (if running Maven tests locally outside Docker)
- Node.js 20+ & npm (for `frontend/member-web`)
- Access to shared Render PostgreSQL (`circleup_wxgv`) or a local PostgreSQL instance with `media_service` schema pre-created

---

## 5. Environment Variables

Configured in [`application.properties`](src/main/resources/application.properties) and documented in [`ENVIRONMENT.md`](ENVIRONMENT.md).

| Variable | Required | Default | Description |
| :--- | :--- | :--- | :--- |
| `DB_HOST` | No | `localhost` | PostgreSQL host |
| `DB_PORT` | No | `5432` | PostgreSQL port |
| `DB_NAME` | No | `circleup_wxgv` | Shared PostgreSQL database name |
| `DB_SSL_MODE` | No | `require` | PostgreSQL SSL mode (`require` for Render) |
| `MEDIA_DB_URL` | No | Built from `DB_*` | Optional full JDBC URL override (`currentSchema=media_service`) |
| `MEDIA_DB_USERNAME` | **Yes** | — | PostgreSQL role (`circleup_agent4`) |
| `MEDIA_DB_PASSWORD` | **Yes** | — | PostgreSQL password |
| `MEDIA_DB_POOL_NAME` | No | `media-service-hikari` | HikariCP pool name |
| `MEDIA_DB_POOL_MAX_SIZE` | No | `5` | Bounded max pool size |
| `MEDIA_DB_POOL_MIN_IDLE` | No | `1` | Minimum idle connections |
| `MEDIA_DB_POOL_CONNECTION_TIMEOUT_MS` | No | `10000` | Connection timeout (ms) |
| `MEDIA_DB_POOL_IDLE_TIMEOUT_MS` | No | `180000` | Idle timeout (ms) |
| `MEDIA_DB_POOL_MAX_LIFETIME_MS` | No | `300000` | Max lifetime (ms) |
| `MEDIA_DB_POOL_KEEPALIVE_TIME_MS` | No | `60000` | Keepalive interval (ms) |
| `CIRCLEUP_JWT_SECRET` | **Yes** | *(fallback `JWT_SECRET`)* | HS256 shared secret (raw UTF-8, `>= 32` bytes) |
| `JWT_ISSUER` | No | `circleup-auth-service` | Expected JWT `iss` claim |
| `MINIO_ENDPOINT` | Storage ops | `http://localhost:9000` | Internal MinIO endpoint (`statObject` / `removeObject`) |
| `MINIO_PUBLIC_ENDPOINT` | No | `MINIO_ENDPOINT` | Browser-reachable MinIO endpoint for presigned URLs |
| `MINIO_ACCESS_KEY` | Storage ops | *(empty)* | MinIO access key |
| `MINIO_SECRET_KEY` | Storage ops | *(empty)* | MinIO secret key |
| `MINIO_BUCKET` | No | `circleup-media` | Target MinIO bucket |
| `MINIO_REGION` | No | `us-east-1` | MinIO region |
| `MINIO_PRESIGNED_URL_EXPIRY` | No | `15m` | Presigned `PUT` URL TTL |
| `MINIO_DOWNLOAD_URL_EXPIRY` | No | `15m` | Presigned `GET` URL TTL |
| `MEDIA_IMAGE_ALLOWED_TYPES` | No | `image/jpeg,image/png,image/webp` | Allowed image MIME types |
| `MEDIA_IMAGE_MAX_SIZE_BYTES` | No | `10485760` | Max image size (10 MB) |
| `MEDIA_VIDEO_ALLOWED_TYPES` | Video | *(empty)* | Video MIME types (empty = rejected) |
| `MEDIA_VIDEO_MAX_SIZE_BYTES` | Video | `0` | Max video size (`<= 0` = rejected) |
| `MEDIA_CLEANUP_ENABLED` | No | `true` | Enable scheduled `PENDING`/`FAILED` cleanup |
| `MEDIA_CLEANUP_PENDING_EXPIRATION` | No | `30m` | `PENDING` expiration window before fencing to `FAILED` |
| `MEDIA_CLEANUP_FAILED_RETENTION` | No | `30m` | `FAILED` retention before object & DB row deletion |
| `MEDIA_CLEANUP_INTERVAL` | No | `15m` | Cleanup scheduler delay |
| `MEDIA_CLEANUP_BATCH_SIZE` | No | `50` | Max records processed per cleanup batch |

---

## 6. Safe `.env.example` & Local-Only Files

A safe Media Service template is provided in [`services/media-service/.env.example`](.env.example).

The following files are **local-only and Git-ignored** (never commit them):
- Root `.env` — local backend/Compose credentials and settings
- `docker-compose.local.yml` — optional local override exposing `127.0.0.1:8087:8087` for Swagger UI without altering shared `docker-compose.yml`
- `frontend/member-web/.env.local` — sets `VITE_DEV_PROXY_TARGET=http://localhost:8085` so Vite proxies `/api/*` to the Docker NGINX Gateway

---

## 7. Local Development & Docker Setup

### Docker Startup (Recommended)
From the repository root:

```powershell
docker compose up -d --build redis minio auth-service media-service gateway
```

To also expose Media Service port `8087` locally for Swagger UI (using a local-only `docker-compose.local.yml` override):

```yaml
services:
  media-service:
    ports:
      - "127.0.0.1:8087:8087"
```

```powershell
docker compose -f docker-compose.yml -f docker-compose.local.yml up -d --build media-service
```

### Frontend Startup (`member-web`)
Create `frontend/member-web/.env.local`:

```env
VITE_DEV_PROXY_TARGET=http://localhost:8085
```

Start the dev server:

```powershell
cd frontend/member-web
npm ci
npm run dev
```

Member Web runs at `http://localhost:5173`.

---

## 8. Database, MinIO, JWT & Group Membership

### Database & Flyway
- Uses shared PostgreSQL `circleup_wxgv`, schema `media_service` (`spring.flyway.create-schemas=false`, `spring.jpa.hibernate.ddl-auto=validate`).
- Migration [`V1__init_media_schema.sql`](src/main/resources/db/migration/V1__init_media_schema.sql) creates:
  - `albums`: `GROUP_MEMBERS` / `PRIVATE` visibility, unique `(id, group_id)` constraint, indexes on `(group_id, created_at DESC)` and `created_by`.
  - `media_items`: `IMAGE` / `VIDEO`, `PENDING` / `READY` / `FAILED`, composite FK `(album_id, group_id) REFERENCES albums(id, group_id) ON DELETE RESTRICT`, unique `storage_key`, `CHECK (file_size_bytes > 0)`.

### MinIO Bucket Configuration
- Bucket: `circleup-media` with **private** access (`mc anonymous get` = `private`).
- Configure local CORS on `circleup-media` for `http://localhost:5173` allowing `PUT` and `GET` so browser presigned uploads and Blob downloads succeed without credentials.

### JWT Authentication
- Validation-only HS256 JWT (`CIRCLEUP_JWT_SECRET` read as raw UTF-8 bytes, `iss == circleup-auth-service`, `tokenType == "ACCESS"`, non-blank UUID `sub`, `roles`).
- `ROLE_ADMIN` grants administrative delete/cancel privileges within verified groups.

### Group Membership Integration
- **Default / `prod` profile:** `PendingGroupMembershipClient` **fails closed** with HTTP `503` (`GROUP_MEMBERSHIP_UNAVAILABLE`) until Agent 2's Group Service membership endpoint is integrated.
- **`local-dev` profile (`MEDIA_SPRING_PROFILES_ACTIVE=local-dev`):** `LocalDevGroupMembershipClient` returns `true` for all group membership checks for standalone testing. **Never enable `local-dev` in production.**

---

## 9. Swagger & Postman Testing

### Swagger UI (`local-dev` only)
- Enabled **only** when `local-dev` is active (`LocalDevSwaggerConfig`, `application-local-dev.properties`).
- Disabled by default and in `prod`.
- With `docker-compose.local.yml` mapping `127.0.0.1:8087:8087`:
  - Swagger UI: `http://localhost:8087/swagger-ui/index.html`
  - OpenAPI JSON: `http://localhost:8087/v3/api-docs`
- All `/api/media/**` endpoints still require a valid `Authorization: Bearer <access-token>` header.

### Postman Testing
1. Authenticate against Auth Service via Gateway (`POST http://localhost:8085/api/auth/login`) and copy `accessToken`.
2. Call Media endpoints through Gateway (`http://localhost:8085/api/media/...`) with `Authorization: Bearer <accessToken>`.
3. For uploads: `POST /api/media/upload-url` → `PUT` raw file binary directly to `uploadUrl` with `requiredHeaders` (**no** `Authorization` header) → `POST /api/media/complete` with `{ "mediaId": "..." }`.

---

## 10. API Endpoints

Full request/response DTO schemas are in [`docs/api-contracts/media-service.md`](../../docs/api-contracts/media-service.md).

### Album Endpoints (`AlbumController`)
| Method | Path | Success Status | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/media/albums` | `201 Created` | Create an album (`groupId`, `title`, `description?`, `visibility?`) |
| `GET` | `/api/media/groups/{groupId}/albums` | `200 OK` | List visible albums in a group |
| `GET` | `/api/media/albums/{albumId}` | `200 OK` | Get album details by ID |
| `PATCH` | `/api/media/albums/{albumId}` | `200 OK` | Partially update `title`, `description`, or `visibility` |
| `DELETE` | `/api/media/albums/{albumId}` | `204 No Content` | Delete an empty album (`409` if media exists) |

### Media Endpoints (`MediaController`)
| Method | Path | Success Status | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/media/upload-url` | `201 Created` | Create `PENDING` row & presigned `PUT` URL |
| `POST` | `/api/media/complete` | `200 OK` | Verify object in MinIO (`statObject`) & promote to `READY` |
| `GET` | `/api/media/groups/{groupId}/items` | `200 OK` | Paginated group media (`PagedResponse`: `items`, `totalItems`) |
| `GET` | `/api/media/albums/{albumId}/items` | `200 OK` | Paginated `READY` album media (`PageResponse`: `content`, `totalElements`) |
| `GET` | `/api/media/{mediaId}` | `200 OK` | Get media item metadata |
| `GET` | `/api/media/items/{mediaId}` | `200 OK` | Get media item metadata (alias) |
| `GET` | `/api/media/{mediaId}/download-url` | `200 OK` | Generate presigned `GET` URL for `READY` media |
| `POST` | `/api/media/{mediaId}/cancel` | `204 No Content` | Cancel `PENDING` upload & clean up object/row |
| `DELETE` | `/api/media/{mediaId}` | `204 No Content` | Delete MinIO object & metadata |

---

## 11. Upload, Download & Lifecycle Workflows

### Upload Workflow
1. Frontend validates file locally (`image/jpeg`, `image/png`, `image/webp`, max 10 MB) and calls `POST /api/media/upload-url`.
2. Frontend uploads file directly to `uploadUrl` via native `fetch` `PUT` with `credentials: 'omit'` and no `Authorization`/cookie headers. If `PUT` fails, frontend calls `POST /api/media/{mediaId}/cancel`.
3. Frontend calls `POST /api/media/complete`; backend verifies object existence, content type, and size via MinIO `statObject` and transitions `PENDING` → `READY`.

### Download Workflow
1. **View:** Calls `GET /api/media/{mediaId}/download-url` and renders the presigned URL in an inline preview.
2. **Download:** Calls `GET /api/media/{mediaId}/download-url`, fetches the file via `fetch(downloadUrl, { method: 'GET', credentials: 'omit' })` as a `Blob`, creates a same-origin `blob:` URL, and triggers `<a download={originalFilename}>` so the browser saves the file with its original filename instead of opening a new tab.

### Media Lifecycle & Cleanup
- Abandoned `PENDING` uploads older than `MEDIA_CLEANUP_PENDING_EXPIRATION` (`30m`) are fenced to `FAILED`.
- `FAILED` records older than `MEDIA_CLEANUP_FAILED_RETENTION` (`30m`) have their MinIO objects deleted first, then the database row deleted only if MinIO deletion succeeds (preserving `FAILED` rows for retry on MinIO outage).
- `READY` media items are never deleted by scheduled cleanup.

---

## 12. Testing Commands

### Backend (`services/media-service`)
```powershell
cd services/media-service
.\mvnw.cmd test
```
Runs 150 tests against in-memory H2 (`MODE=PostgreSQL`) with mocked MinIO/Group boundaries.

### Frontend (`frontend/member-web`)
```powershell
cd frontend/member-web
npm test
npm run build
npm run lint
```

---

## 13. Ports, URLs & Troubleshooting

| Service / UI | URL | Notes |
| :--- | :--- | :--- |
| Member Web (Vite) | `http://localhost:5173` | Proxies `/api/*` to `http://localhost:8085` via `.env.local` |
| NGINX Gateway | `http://localhost:8085` | Routes `/api/media/*` → `circleup-media:8087` |
| Media Service (local override) | `http://localhost:8087` | Actuator `/actuator/health`, Swagger (in `local-dev` only) |
| MinIO API / Console | `http://localhost:9000` / `:9001` | Private `circleup-media` bucket |

- **Download opens in new tab / CORS error:** Ensure MinIO CORS allows `GET` and `PUT` from `http://localhost:5173`.
- **503 `GROUP_MEMBERSHIP_UNAVAILABLE`:** Expected in default/`prod` profile until Group Service is integrated; set `MEDIA_SPRING_PROFILES_ACTIVE=local-dev` for standalone local testing.
- **401 Unauthorized:** Ensure `CIRCLEUP_JWT_SECRET` matches Auth Service and the token has `iss=circleup-auth-service`, `tokenType=ACCESS`, and has not expired.
- **409 on Album Delete:** Albums use `ON DELETE RESTRICT`; delete all media items in the album before deleting the album.

---

## 14. Known Integration Limitations

1. **Group Service Integration (Agent 2):** Default profile uses fail-closed `PendingGroupMembershipClient` (`503`).
2. **JWT Token-Version Revocation (Agent 1):** Media Service does not yet read Redis `circleup:auth:tv:<userId>` keys; pending Agent 1 confirmation on cache-miss/outage policy.
3. **Video Uploads:** Disabled until team MIME/size limits are approved.
4. **Row Lock During `completeUpload`:** `findByIdForUpdate` holds a `PESSIMISTIC_WRITE` row lock during MinIO `statObject` (documented for future optimization).

---

## 15. Storage Provider Selection: Local MinIO vs Production Amazon S3

`MediaStorageClient` supports two mutually exclusive storage backends selected via `STORAGE_PROVIDER` (`circleup.storage.provider`, validated at startup by `StorageProviderValidator`):

| `STORAGE_PROVIDER` | Active Beans | Intended Environment |
| :--- | :--- | :--- |
| *(unset)* or `minio` | `MinioMediaStorageClient`, `MinioClientProvider` | Local development (default) |
| `s3` | `S3MediaStorageClient`, `S3Client`, `S3Presigner` | Cloud / production (AWS S3) |
| Any other value | Fails startup (`IllegalStateException`) | Prevent misconfiguration |

### Local MinIO Configuration (Default)
Leave `STORAGE_PROVIDER` unset or set `STORAGE_PROVIDER=minio`, with `MINIO_ENDPOINT`, `MINIO_PUBLIC_ENDPOINT`, `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY`, `MINIO_BUCKET`, and `MINIO_REGION`.

### Production Amazon S3 Configuration
Set:
```env
STORAGE_PROVIDER=s3
S3_BUCKET=<private-s3-bucket-name>
AWS_REGION=us-east-1
S3_PRESIGNED_URL_EXPIRY=15m
S3_DOWNLOAD_URL_EXPIRY=15m
# Optional: custom endpoint for LocalStack/S3-compatible tests only (leave blank for AWS S3)
S3_ENDPOINT=
```

- **IAM Role Authentication:** `S3ClientConfig` uses AWS SDK v2 `DefaultCredentialsProvider` with no hardcoded keys. In production (ECS/EKS/EC2), attach a least-privilege IAM role granting `s3:PutObject`, `s3:GetObject`, `s3:DeleteObject` (on bucket objects, where `HeadObject` requests are authorized through `s3:GetObject`), and `s3:ListBucket` (on the bucket, so missing objects return `404` instead of `403`).
- **Presigned URL Workflow:** The S3 bucket stays private (Block Public Access enabled). Media Service issues short-lived presigned `PUT` (including `Content-Type`) and `GET` URLs directly to the browser without sending JWTs or cookies to S3.
- **Running Tests Without AWS Credentials:** `.\mvnw.cmd test` runs completely offline using mocked `S3Client`, `S3Presigner`, and `MinioClient` beans — no AWS credentials or live bucket are required.
- **Switching Back to MinIO:** Set `STORAGE_PROVIDER=minio` (or remove `STORAGE_PROVIDER`) and restart `media-service`. No API or database schema changes are needed.
