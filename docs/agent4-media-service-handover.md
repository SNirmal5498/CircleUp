# Agent 4 — Media Service Implementation & Integration Handover

**Service:** `media-service` (port `8087`, base path `/api/media`)  
**Owner:** Agent 4  
**Branch:** `param` → `develop`  
**Stack:** Java 21, Spring Boot `4.2.0`, PostgreSQL `17.12`, Flyway, Hibernate/JPA, MinIO, HS256 JWT, Docker, React + TypeScript + Vite

---

## 1. What Agent 4 Implemented

### Backend (`services/media-service/`)
- **Schema & Migrations (`V1__init_media_schema.sql`):** `media_service.albums` and `media_service.media_items` with composite `(album_id, group_id)` foreign key (`ON DELETE RESTRICT`), unique `storage_key`, `CHECK (file_size_bytes > 0)`, and pagination indexes.
- **Album Management (`AlbumController`, `AlbumService`):** Create, list by group, get by ID, partial update (`PATCH`), and delete empty albums (`409` when non-empty).
- **Media Upload, Retrieval & Lifecycle (`MediaController`, `MediaService`, `MediaCleanupService`):**
  - Presigned MinIO `PUT` upload URL generation (`POST /api/media/upload-url`) excluding internal `storageKey`/`bucket`.
  - Upload completion (`POST /api/media/complete`) verifying object existence, MIME type, and size in MinIO (`statObject`) before promoting `PENDING` → `READY`.
  - Paginated group media (`PagedResponse`: `items`, `totalItems`) and album media (`PageResponse`: `content`, `totalElements`).
  - Media metadata lookup (`GET /api/media/{mediaId}` and `/api/media/items/{mediaId}`) and presigned `GET` download URL generation (`GET /api/media/{mediaId}/download-url`).
  - Explicit `PENDING` upload cancellation (`POST /api/media/{mediaId}/cancel`) and `READY`/media deletion (`DELETE /api/media/{mediaId}`) with uploader/admin authorization.
  - Scheduled cleanup (`MediaCleanupService`) fencing expired `PENDING` uploads to `FAILED` and cleaning up expired `FAILED` objects/rows safely without touching `READY` media.
- **Security & Profiles:**
  - Validation-only HS256 JWT authentication (`JwtValidationService`, `JwtAuthenticationFilter`).
  - Fail-closed `PendingGroupMembershipClient` (`503 GROUP_MEMBERSHIP_UNAVAILABLE`) by default; opt-in `LocalDevGroupMembershipClient` + Swagger/OpenAPI (`LocalDevSwaggerConfig`) restricted strictly to `local-dev`.
- **Docker & Config:** Multi-stage `Dockerfile`, `.dockerignore`, bounded HikariCP pool (`media-service-hikari`), `ENVIRONMENT.md`, `.env.example`, and `docs/api-contracts/media-service.md`.

### Frontend (`frontend/member-web/src/features/media/`)
- **Typed API Client (`api/mediaApi.ts`):** All 14 Media Service endpoints via shared `httpClient`, native `fetch` `PUT` upload (`uploadFileToPresignedUrl`, `credentials: 'omit'`, stripped `Authorization`/`Cookie`), Stage 2 failure auto-cancellation (`cancelUpload`), and Blob-based browser download (`downloadFileFromPresignedUrl`) preserving `originalFilename`.
- **Pages & Components:** `MediaAlbumsPage.tsx`, `AlbumDetailPage.tsx`, `AlbumCard.tsx`, `MediaGrid.tsx`, `UploadDropzone.tsx`, client-side validation (`image/jpeg`, `image/png`, `image/webp`, max `10 MB`), 3-stage upload progress, inline preview (`View`), reliable file save (`Download`), pagination, and confirmation-guarded deletion.

---

## 2. How Other Agents Can Run Media Service

1. **Pull latest `develop`:**
   ```powershell
   git fetch origin
   git switch develop
   git pull origin develop
   ```
2. **Create your own local `.env` (never commit):**
   - Use root `.env.example` and [`services/media-service/.env.example`](../services/media-service/.env.example) as templates.
   - Set `DB_HOST`, `DB_PORT=5432`, `DB_NAME=circleup_wxgv`, `DB_SSL_MODE=require`, `MEDIA_DB_USERNAME`, `MEDIA_DB_PASSWORD`, `CIRCLEUP_JWT_SECRET`, `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY`, and `MEDIA_SPRING_PROFILES_ACTIVE=local-dev` (for standalone local testing).
3. **Create `frontend/member-web/.env.local` (Git-ignored):**
   ```env
   VITE_DEV_PROXY_TARGET=http://localhost:8085
   ```
4. **Start stack with Docker Compose:**
   ```powershell
   docker compose up -d --build redis minio auth-service media-service gateway
   ```
   Optional local-only `docker-compose.local.yml` (Git-excluded) can map `127.0.0.1:8087:8087` to access Swagger UI at `http://localhost:8087/swagger-ui/index.html` when `local-dev` is active.
5. **Start Member Web:**
   ```powershell
   cd frontend/member-web
   npm ci
   npm run dev
   ```

---

## 3. Testing Through Gateway, Auth & MinIO

- **Obtain JWT from Auth Service:** `POST http://localhost:8085/api/auth/login` → use `accessToken` as `Authorization: Bearer <token>`.
- **Create Album:** `POST http://localhost:8085/api/media/albums` with `{ "groupId": "<uuid>", "title": "...", "description": "...", "visibility": "GROUP_MEMBERS" }`.
- **Upload Image:**
  1. `POST http://localhost:8085/api/media/upload-url` with `{ "groupId": "<uuid>", "albumId": "<uuid>", "mediaType": "IMAGE", "originalFilename": "photo.png", "contentType": "image/png", "fileSizeBytes": 1234 }`.
  2. `PUT` file binary directly to `uploadUrl` (`http://localhost:9000/circleup-media/...`) with `requiredHeaders` and **no** `Authorization` header.
  3. `POST http://localhost:8085/api/media/complete` with `{ "mediaId": "<uuid>" }`.
- **Download Image:** `GET http://localhost:8085/api/media/{mediaId}/download-url` → `GET` the returned presigned `downloadUrl`.

---

## 4. Database Ownership & Group UUID Usage

- **PostgreSQL Database:** `circleup_wxgv` (`media_service` schema, role `circleup_agent4`). Other services must not read or write `media_service.*` tables directly.
- **Group UUIDs:** `albums.group_id` and `media_items.group_id` store Group Service UUIDs. Under `local-dev`, any valid UUID works because `LocalDevGroupMembershipClient` returns `true`; in production, Group Service membership verification will enforce actual group membership.

---

## 5. Outstanding Dependencies (Agent 1 & Agent 2)

| Dependency | Owner | Current Behavior | Required Next Step |
| :--- | :--- | :--- | :--- |
| Group membership verification endpoint | **Agent 2** | `PendingGroupMembershipClient` fails closed with `503 GROUP_MEMBERSHIP_UNAVAILABLE` in default/`prod` profile; `local-dev` returns `true`. | Confirm dedicated membership/role verification endpoint & JWT forwarding rules, then implement HTTP `GroupMembershipClient`. |
| JWT token-version revocation (`Redis tv:<userId>`) | **Agent 1** | Media Service validates HS256 signature, issuer, expiry, `tokenType=ACCESS`, and `sub` locally. | Confirm cache-miss (`401 TOKEN_REVOKED`) and Redis outage (`503`) behavior + shared `REDIS_*` env contract before adding Redis lookup. |
| Video upload & deletion policy | **Team** | Video uploads rejected (`400`); album deletion uses `ON DELETE RESTRICT`. | Confirm allowed video MIME types, max video size, and retention policy. |
