# CircleUp — Agent 4 Complete Technical Handover & Implementation Status Report

- **Role:** Agent 4 — Collaboration, Media & Supporting Services Lead
- **Repository:** `E:\learnproject fsd\CircleUp`
- **Branch:** `param` (synchronized with `origin/param`)
- **Latest Commit:** `6d8bffc708ed9c28a33b6f057229eabf6143c59b` (`merge: integrate latest develop into param`)
- **Status Legend:**
  - **Implemented & Verified:** Built and tested in code/automated suite (`services/media-service/`).
  - **Implemented, Pending Integration:** Complete in `media-service`, awaiting Agent 1/Agent 2/team wiring.
  - **Planned (Not Implemented):** Scoped for Agent 4, no code yet.
  - **Blocked by Another Agent:** Waiting on upstream contract/routing/service from Agent 1 or Agent 2.
  - **Requires Team Confirmation:** Open product/infra decision.

---

## Section 1 — Agent 4 Responsibilities & Architecture

Agent 4 owns five backend microservices, their supporting collaboration infrastructure, and five frontend feature areas:

| Domain | Backend Service | Schema (Planned/Actual) | Frontend Feature Area |
| :--- | :--- | :--- | :--- |
| **Media** | `services/media-service` (`:8087`) | `media_service` (**Actual**) | `frontend/member-web/src/features/media/` |
| **Location** | `services/location-service` | `location_service` (*Planned*) | `frontend/member-web/src/features/location/` |
| **Notification** | `services/notification-service` | `notification_service` (*Planned*) | `frontend/member-web/src/features/notifications/` |
| **Report** | `services/report-service` | `report_service` (*Planned*) | `frontend/admin-portal/src/features/reports/` |
| **Call** | `services/call-service` | `call_service` (*Planned*) | `frontend/member-web/src/features/calls/` |

### Removal of Standalone Rule Service
- **No standalone Rule Service:** There is no `rule-service` and **no `rule_service` schema**.
- **Embedded Business-Rule Enforcement:** Each Agent 4 service owns and enforces its own rules locally:
  - **Media:** Allowed MIME types, max file size (`MediaUploadValidator`), album visibility (`GROUP_MEMBERS` vs `PRIVATE`), and ownership/admin permissions.
  - **Location:** Sharing permissions, session duration, and privacy boundaries.
  - **Notification:** User notification preferences, delivery restrictions, and rate limits.
  - **Report:** Reporting policies and admin moderation workflow.
  - **Call:** Call permissions, room access, and call lifecycle restrictions.

### Service Boundaries & System Architecture

```mermaid
flowchart TB
  subgraph Clients
    MW["Member Web (:5173)"]
    AP["Admin Portal (:5174)"]
  end

  GW["NGINX API Gateway (:8080)"]

  subgraph Agent1["Agent 1"]
    AUTH["auth-service (:8081)"]
  end

  subgraph Agent2["Agent 2 (on origin/jeevitha, pending develop)"]
    GRP["group-service"]
    USR["user-service"]
  end

  subgraph Agent4["Agent 4"]
    MED["media-service (:8087) [Implemented]"]
    LOC["location-service [Planned]"]
    NOTIF["notification-service [Planned]"]
    REP["report-service [Planned]"]
    CALL["call-service [Planned]"]
  end

  subgraph DataAndInfra["Data & Infrastructure"]
    PG[("PostgreSQL (circleup_wxgv / media_service)")]
    MINIO[("MinIO (:9000)")]
    RMQ["RabbitMQ [Planned]"]
    REDIS["Redis [Planned]"]
    LK["LiveKit [Planned]"]
  end

  MW --> GW
  AP --> GW
  GW -->|"/api/auth/*"| AUTH
  GW -->|"/api/media/* (currently 503 placeholder)"| MED
  MED --> PG
  MED -->|"Internal endpoint: stat / delete"| MINIO
  MW -->|"Presigned PUT / GET (MINIO_PUBLIC_ENDPOINT, no JWT)"| MINIO
  MED -.->|"GroupMembershipClient (currently PendingGroupMembershipClient 503)"| GRP
  LOC -.->|"Planned"| REDIS
  NOTIF -.->|"Planned"| RMQ
  CALL -.->|"Planned"| LK
```

---

## Section 2 — Media Service: Complete Technical Implementation

### 2.1 Technology Stack

Verified from `services/media-service/pom.xml`, `Dockerfile`, and `.mvn/wrapper/maven-wrapper.properties`:

| Technology | Version / Artifact | Responsibility |
| :--- | :--- | :--- |
| **Java** | `21` | Runtime and language level (`eclipse-temurin:21-jre-alpine` in Docker) |
| **Spring Boot** | `4.2.0` (`spring-boot-starter-parent`) | Application framework, autoconfiguration, Actuator (`/actuator/health`) |
| **Maven Wrapper** | Wrapper `3.3.4` / Apache Maven `3.10.3` | Reproducible build and test execution (`.\mvnw.cmd`) |
| **Spring Web MVC** | `spring-boot-starter-webmvc` | REST controllers, JSON serialization, `GlobalExceptionHandler` |
| **Spring Security** | `spring-boot-starter-security` | Stateless JWT filter chain, `401`/`403` JSON error responses |
| **Spring Data JPA** | `spring-boot-starter-data-jpa` | Hibernate ORM (`ddl-auto=validate`), repositories, pessimistic locking |
| **PostgreSQL Driver** | `org.postgresql:postgresql` (runtime) | Connects to shared `circleup_wxgv` database (`media_service` schema) |
| **Flyway** | `spring-boot-starter-flyway` + `flyway-database-postgresql` | Versioned SQL schema migrations (`V1__init_media_schema.sql`) |
| **JWT (`jjwt`)** | `io.jsonwebtoken:jjwt-api/impl/jackson` `0.13.0` | HS256 signature, issuer, expiry, and `tokenType=ACCESS` validation |
| **MinIO Java SDK** | `io.minio:minio` `8.5.17` | Presigned PUT/GET URL generation, `statObject`, `removeObject` |
| **Validation** | `spring-boot-starter-validation` | Bean Validation (`@NotNull`, `@NotBlank`, `@Size`) + `@ConfigurationProperties` validation |
| **Testing** | `spring-boot-starter-test`, `spring-security-test`, `h2` | JUnit 5, MockMvc, Mockito, H2 in PostgreSQL compatibility mode |
| **Docker** | Multi-stage `Dockerfile` + `.dockerignore` | Non-root `appuser:appgroup` runtime container exposing `8087` |

### 2.2 Project Folder Structure

```text
services/media-service/
├── .dockerignore
├── .gitattributes
├── .gitignore
├── Dockerfile
├── README.md
├── mvnw / mvnw.cmd
├── pom.xml
├── .mvn/wrapper/maven-wrapper.properties
└── src/
    ├── main/
    │   ├── java/com/circleup/media/
    │   │   ├── MediaServiceApplication.java
    │   │   ├── client/
    │   │   │   ├── GroupMembershipClient.java
    │   │   │   ├── GroupMembershipUnavailableException.java
    │   │   │   ├── LocalDevGroupMembershipClient.java        (@Profile("local-dev"))
    │   │   │   └── PendingGroupMembershipClient.java         (@Profile("!local-dev"))
    │   │   ├── config/
    │   │   │   ├── JwtProperties.java
    │   │   │   ├── MediaUploadProperties.java
    │   │   │   ├── MinioConfig.java
    │   │   │   ├── MinioProperties.java
    │   │   │   └── SecurityConfig.java
    │   │   ├── controller/
    │   │   │   ├── AlbumController.java
    │   │   │   ├── GlobalExceptionHandler.java
    │   │   │   └── MediaController.java
    │   │   ├── dto/
    │   │   │   ├── AlbumResponse.java
    │   │   │   ├── CompleteUploadRequest.java
    │   │   │   ├── CreateAlbumRequest.java
    │   │   │   ├── CreateUploadUrlRequest.java
    │   │   │   ├── DownloadUrlResponse.java
    │   │   │   ├── MediaItemResponse.java
    │   │   │   ├── PageResponse.java
    │   │   │   ├── PagedResponse.java
    │   │   │   ├── UpdateAlbumRequest.java
    │   │   │   └── UploadUrlResponse.java
    │   │   ├── entity/
    │   │   │   ├── Album.java
    │   │   │   ├── AlbumVisibility.java
    │   │   │   ├── Media.java
    │   │   │   ├── MediaType.java
    │   │   │   └── UploadStatus.java
    │   │   ├── repository/
    │   │   │   ├── AlbumRepository.java
    │   │   │   ├── MediaDeleteView.java
    │   │   │   ├── MediaDownloadView.java
    │   │   │   ├── MediaItemAccessView.java
    │   │   │   └── MediaRepository.java
    │   │   ├── security/
    │   │   │   ├── ApiErrorResponse.java
    │   │   │   ├── JwtAuthenticationFilter.java
    │   │   │   ├── JwtValidationService.java
    │   │   │   └── SecurityErrorResponseWriter.java
    │   │   ├── service/
    │   │   │   ├── AlbumService.java
    │   │   │   ├── GroupAccessDeniedException.java
    │   │   │   ├── InvalidRequestException.java
    │   │   │   ├── MediaService.java
    │   │   │   ├── MediaUploadValidator.java
    │   │   │   ├── ResourceConflictException.java
    │   │   │   └── ResourceNotFoundException.java
    │   │   └── storage/
    │   │       ├── MediaStorageClient.java
    │   │       ├── MediaStorageUnavailableException.java
    │   │       ├── MinioClientProvider.java
    │   │       ├── MinioMediaStorageClient.java
    │   │       ├── PresignedDownloadUrl.java
    │   │       ├── PresignedUploadUrl.java
    │   │       └── StoredObjectMetadata.java
    │   └── resources/
    │       ├── application.properties
    │       └── db/migration/
    │           ├── .gitkeep
    │           └── V1__init_media_schema.sql
    └── test/
        ├── java/com/circleup/media/ (13 test classes, 136 tests)
        └── resources/application-test.properties
```

### 2.3 PostgreSQL Database Design

- **Database:** `circleup_wxgv` (shared PostgreSQL instance)
- **Schema:** `media_service`
- **Hibernate Validation:** `spring.jpa.hibernate.ddl-auto=validate` (`open-in-view=false`)
- **Cross-Service References:** `group_id`, `created_by`, and `uploaded_by` are stored as logical `UUID` columns without cross-schema foreign keys, preserving microservice database isolation.
- **Album–Media Relationship:** `media_items` has a nullable `album_id` (allowing ungrouped group media) and a composite foreign key `(album_id, group_id)` referencing `albums(id, group_id)` with `ON DELETE RESTRICT`. This guarantees a media item can never point to an album in a different group and prevents accidental cascade deletion of DB rows before MinIO objects are deleted.

#### Actual Migration (`V1__init_media_schema.sql`)

```sql
CREATE TABLE albums (
    id UUID PRIMARY KEY,
    group_id UUID NOT NULL,
    created_by UUID NOT NULL,
    title VARCHAR(150) NOT NULL,
    description VARCHAR(1000) NULL,
    visibility VARCHAR(30) NOT NULL DEFAULT 'GROUP_MEMBERS',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_albums_visibility CHECK (visibility IN ('GROUP_MEMBERS', 'PRIVATE')),
    CONSTRAINT uq_albums_id_group_id UNIQUE (id, group_id)
);

CREATE INDEX idx_albums_group_id ON albums (group_id, created_at DESC);
CREATE INDEX idx_albums_created_by ON albums (created_by);

CREATE TABLE media_items (
    id UUID PRIMARY KEY,
    album_id UUID NULL,
    group_id UUID NOT NULL,
    uploaded_by UUID NOT NULL,
    media_type VARCHAR(20) NOT NULL,
    original_filename VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    file_size_bytes BIGINT NOT NULL,
    storage_bucket VARCHAR(100) NOT NULL,
    storage_key VARCHAR(512) NOT NULL,
    upload_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    caption VARCHAR(500) NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_media_items_storage_key UNIQUE (storage_key),
    CONSTRAINT fk_media_items_album_group FOREIGN KEY (album_id, group_id)
        REFERENCES albums (id, group_id) ON DELETE RESTRICT,
    CONSTRAINT chk_media_items_media_type CHECK (media_type IN ('IMAGE', 'VIDEO')),
    CONSTRAINT chk_media_items_upload_status CHECK (upload_status IN ('PENDING', 'READY', 'FAILED')),
    CONSTRAINT chk_media_items_file_size_bytes CHECK (file_size_bytes > 0)
);

CREATE INDEX idx_media_items_album_id ON media_items (album_id, created_at DESC);
CREATE INDEX idx_media_items_group_id ON media_items (group_id, created_at DESC);
CREATE INDEX idx_media_items_uploaded_by ON media_items (uploaded_by);
```

- **Enums:** `AlbumVisibility` (`GROUP_MEMBERS`, `PRIVATE`), `MediaType` (`IMAGE`, `VIDEO`), `UploadStatus` (`PENDING`, `READY`, `FAILED`).
- **Audit Fields:** Both `Album` and `Media` map `createdAt` and `updatedAt` as `java.time.Instant`.

### 2.4 Database & Storage Configuration

Configured in `services/media-service/src/main/resources/application.properties`:

- **JDBC URL:** `jdbc:postgresql://${DB_HOST:localhost}:${DB_PORT:5432}/${DB_NAME:circleup_wxgv}?currentSchema=media_service&sslmode=require` (overrideable via `MEDIA_DB_URL`).
- **PostgreSQL Credentials:** `MEDIA_DB_USERNAME`, `MEDIA_DB_PASSWORD`.
- **Flyway:** `spring.flyway.enabled=true`, `default-schema=media_service`, `schemas=media_service`, `create-schemas=false`, `locations=classpath:db/migration`.
- **MinIO Storage:**
  - `MINIO_ENDPOINT` (default `http://localhost:9000`) — internal backend endpoint used for `statObject` and `removeObject`.
  - `MINIO_PUBLIC_ENDPOINT` (falls back to `MINIO_ENDPOINT` if blank) — browser-reachable endpoint used when signing presigned `PUT` and `GET` URLs.
  - `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY` (never hardcoded).
  - `MINIO_BUCKET` (default `circleup-media`), `MINIO_REGION` (default `us-east-1`).
  - `MINIO_PRESIGNED_URL_EXPIRY` (default `15m`), `MINIO_DOWNLOAD_URL_EXPIRY` (default `15m`).
- **Why PostgreSQL + MinIO are separated:** PostgreSQL stores searchable relational metadata, ownership, and storage keys; MinIO stores raw binary objects so large media files do not bloat DB backups, connection pools, or JVM heap.

### 2.5 Authentication & Security

- **Stateless Validation-Only JWT (`JwtValidationService.java`, `JwtProperties.java`):**
  - Algorithm: **HS256** using raw UTF-8 bytes of `CIRCLEUP_JWT_SECRET` (minimum `32` bytes / 256 bits; **not** Base64-decoded).
  - Issuer: `JWT_ISSUER` (default `circleup-auth-service`).
  - Required claims: `sub` (non-blank user UUID), `roles` (list of strings preserving `ROLE_` prefix, e.g. `ROLE_USER`, `ROLE_ADMIN`), `tokenType == "ACCESS"`, `exp` (not expired), `iss`. (Auth Service issues `15m` access tokens with `iat`, `exp`, `jti`; Media Service never generates JWTs and never calls Auth Service per request.)
  - Header: `Authorization: Bearer <token>`.
- **Spring Security (`SecurityConfig.java`):**
  - `SessionCreationPolicy.STATELESS`, CSRF/HTTP Basic/Form Login disabled.
  - `/actuator/health` and `/actuator/health/**` are public; all other endpoints require authentication.
  - `JwtAuthenticationFilter` runs before `UsernamePasswordAuthenticationFilter`; `SecurityErrorResponseWriter` emits ADR 0001 JSON `401` (`UNAUTHORIZED`) / `403` (`FORBIDDEN`).
- **Authorization Rules:**
  - Every group-scoped call verifies `GroupMembershipClient.isGroupMember(groupId, userId)` (**Pending Agent 2 integration** — non-members including non-member `ROLE_ADMIN` receive `403`; `PendingGroupMembershipClient` fails closed with `503`).
  - `GROUP_MEMBERS` albums: visible to verified group members.
  - `PRIVATE` albums: visible/uploadable only to `album.createdBy` or verified-member `ROLE_ADMIN`; media retrieval also allows `media.uploadedBy`.
  - Album `PATCH` / `DELETE`: album creator or verified-member `ROLE_ADMIN` (group-admin role check pending Group Service contract).
  - Media `POST /api/media/complete`: original `uploadedBy` only (plus active group membership).
  - Media `DELETE`: original `uploadedBy`, `album.createdBy` (if in an album), or verified-member `ROLE_ADMIN`.

### 2.6 Complete API Endpoint Reference

All endpoints are under `/api/media` (`AlbumController` and `MediaController`) and require `Authorization: Bearer <access-token>`.

| # | Method | Path | Purpose | Permission | Status Codes |
| :- | :--- | :--- | :--- | :--- | :--- |
| 1 | `POST` | `/api/media/albums` | Create album | Verified group member | `201`, `400`, `401`, `403`, `503` |
| 2 | `GET` | `/api/media/groups/{groupId}/albums` | List visible albums in group | Verified group member (`PRIVATE` filtered) | `200`, `400`, `401`, `403`, `503` |
| 3 | `GET` | `/api/media/albums/{albumId}` | Get album details | Verified member + visibility check | `200`, `400`, `401`, `403`, `404`, `503` |
| 4 | `PATCH` | `/api/media/albums/{albumId}` | Partially update album | Creator or member `ROLE_ADMIN` | `200`, `400`, `401`, `403`, `404`, `503` |
| 5 | `DELETE` | `/api/media/albums/{albumId}` | Delete empty album | Creator or member `ROLE_ADMIN` | `204`, `400`, `401`, `403`, `404`, `409`, `503` |
| 6 | `POST` | `/api/media/upload-url` | Create `PENDING` row + presigned PUT URL | Verified member (+ `PRIVATE` album check) | `201`, `400`, `401`, `403`, `404`, `503` |
| 7 | `POST` | `/api/media/complete` | Verify MinIO object & mark `READY` | Original `uploadedBy` + group member | `200`, `400`, `401`, `403`, `404`, `409`, `503` |
| 8 | `GET` | `/api/media/groups/{groupId}/items` | Paginated group media (`PagedResponse`) | Verified group member (`PRIVATE` filtered) | `200`, `400`, `401`, `403`, `503` |
| 9 | `GET` | `/api/media/albums/{albumId}/items` | Paginated `READY` album media (`PageResponse`) | Verified member + visibility check | `200`, `400`, `401`, `403`, `404`, `503` |
| 10 | `GET` | `/api/media/{mediaId}` | Get media metadata | Verified member + visibility check | `200`, `400`, `401`, `403`, `404`, `503` |
| 11 | `GET` | `/api/media/items/{mediaId}` | Get media metadata (alias) | Verified member + visibility check | `200`, `400`, `401`, `403`, `404`, `503` |
| 12 | `GET` | `/api/media/{mediaId}/download-url` | Presigned GET URL (`READY` only) | Verified member + visibility check | `200`, `400`, `401`, `403`, `404`, `409`, `503` |
| 13 | `DELETE` | `/api/media/{mediaId}` | Delete MinIO object + DB row | Uploader, album creator, or member `ROLE_ADMIN` | `204`, `400`, `401`, `403`, `404`, `503` |

#### Key Request / Response Examples

- **Create Album (`POST /api/media/albums` → `201 Created`):**
```json
{
  "groupId": "11111111-1111-1111-1111-111111111111",
  "title": "College Trip",
  "description": "Photos from our weekend trip",
  "visibility": "GROUP_MEMBERS"
}
```
```json
{
  "id": "22222222-2222-2222-2222-222222222222",
  "groupId": "11111111-1111-1111-1111-111111111111",
  "createdBy": "33333333-3333-3333-3333-333333333333",
  "title": "College Trip",
  "description": "Photos from our weekend trip",
  "visibility": "GROUP_MEMBERS",
  "createdAt": "2026-12-19T10:00:00Z",
  "updatedAt": "2026-12-19T10:00:00Z"
}
```

- **Initiate Upload (`POST /api/media/upload-url` → `201 Created`):**
```json
{
  "groupId": "11111111-1111-1111-1111-111111111111",
  "albumId": "22222222-2222-2222-2222-222222222222",
  "originalFilename": "photo.jpg",
  "contentType": "image/jpeg",
  "fileSizeBytes": 245760,
  "mediaType": "IMAGE",
  "caption": "Sunset"
}
```
```json
{
  "mediaId": "44444444-4444-4444-4444-444444444444",
  "uploadUrl": "http://localhost:9000/circleup-media/...",
  "requiredHeaders": { "Content-Type": "image/jpeg" },
  "expiresAt": "2026-12-19T10:15:00Z",
  "uploadStatus": "PENDING"
}
```

- **Complete Upload (`POST /api/media/complete` → `200 OK`):**
```json
{ "mediaId": "44444444-4444-4444-4444-444444444444" }
```
Returns `MediaItemResponse` (`id`, `albumId`, `groupId`, `uploadedBy`, `mediaType`, `originalFilename`, `contentType`, `fileSizeBytes`, `uploadStatus`, `caption`, `createdAt`). Never exposes `storageBucket` or `storageKey`.

- **Pagination Differences (`page=0`, `size=20`, max `100`):**
  - `GET /api/media/groups/{groupId}/items` returns `PagedResponse<T>`: `{ items, page, size, totalItems, totalPages }`.
  - `GET /api/media/albums/{albumId}/items` returns `PageResponse<T>` (`READY` items only): `{ content, page, size, totalElements, totalPages }`.

### 2.7 Three-Stage Upload & Presigned Download Architecture

```mermaid
sequenceDiagram
  participant FE as Member Web
  participant MS as Media Service (:8087)
  participant DB as PostgreSQL (media_service)
  participant S3 as MinIO (:9000)

  FE->>MS: 1. POST /api/media/upload-url (JWT Bearer)
  MS->>DB: Insert media_items (upload_status = PENDING)
  MS->>S3: Sign presigned PUT (MINIO_PUBLIC_ENDPOINT, 15m TTL)
  MS-->>FE: 201 { mediaId, uploadUrl, requiredHeaders, expiresAt }
  FE->>S3: 2. HTTP PUT <uploadUrl> (Content-Type only, NO JWT)
  S3-->>FE: 200 OK
  FE->>MS: 3. POST /api/media/complete { mediaId } (JWT Bearer)
  MS->>DB: Lock row (PESSIMISTIC_WRITE)
  MS->>S3: statObject(storageKey) via internal MINIO_ENDPOINT
  MS->>DB: Verify size & Content-Type -> update upload_status = READY
  MS-->>FE: 200 MediaItemResponse
```

- **Why direct MinIO upload:** Prevents large binary payloads from consuming Media Service threads, heap, or NGINX `1m` body limits.
- **Failure handling:** If presigned URL generation fails during Stage 1, the `PENDING` row is deleted. If Stage 2 fails or is abandoned, `complete` returns `409` (`PENDING` stays out of album `READY` listings).
- **Never send JWT to MinIO:** MinIO authenticates the request solely via the AWS SigV4 query signature inside `uploadUrl`; sending a CircleUp JWT leaks user credentials to object storage and breaks CORS/signature expectations.
- **Download flow:** `GET /api/media/{mediaId}/download-url` verifies membership, album visibility, and `uploadStatus == READY` (`409` otherwise), then returns `{ mediaId, downloadUrl, expiresAt }` signed against `MINIO_PUBLIC_ENDPOINT` (`15m` default TTL).

### 2.8 File Validation & Restrictions (`MediaUploadProperties.java`, `MediaUploadValidator.java`)

- **Allowed `IMAGE` MIME types (default):** `image/jpeg`, `image/png`, `image/webp`.
- **Max `IMAGE` size (default):** `10485760` bytes (`10 MB`).
- **Video uploads:** `allowedContentTypes` is empty and `maxSizeBytes` is `0` by default — `VIDEO` uploads are **rejected with `400`** (`Uploads for media type VIDEO are not enabled`) until team confirmation configures `MEDIA_VIDEO_ALLOWED_TYPES` and `MEDIA_VIDEO_MAX_SIZE_BYTES`.
- **Completion verification:** `MediaService.completeUpload()` checks actual MinIO object size and `Content-Type` header against the initiated metadata (`400` on mismatch). *(Note: server-side magic-byte inspection is not yet implemented.)*

### 2.9 Group Service Integration

- **`GroupMembershipClient`:** Single-method boundary `boolean isGroupMember(UUID groupId, UUID userId)`.
- **`PendingGroupMembershipClient` (`@Profile("!local-dev")`):** Active by default/production; fails closed by throwing `GroupMembershipUnavailableException` (`503 GROUP_MEMBERSHIP_UNAVAILABLE`).
- **`LocalDevGroupMembershipClient` (`@Profile("local-dev")`):** Opt-in test/local-dev bean that logs a `WARN` and returns `true`. **Never use in production.**
- **Required from Agent 2 (`group-service`):** Confirmed internal REST endpoint to verify `(groupId, userId)` active membership (and group-admin role if `PATCH`/`DELETE` should allow non-creator group admins).

### 2.10 Docker & Local Deployment

- **`services/media-service/Dockerfile`:** Multi-stage build (`eclipse-temurin:21-jdk-alpine` → `eclipse-temurin:21-jre-alpine`), non-root `appuser:appgroup`, `EXPOSE 8087`, `ENTRYPOINT ["java", "-jar", "/app/app.jar"]`.
- **Local Docker Test Topology:** Dedicated `circleup-media-postgres`, `circleup-media-minio`, and `circleup-media-service` containers on a shared Docker bridge network, using `MINIO_ENDPOINT=http://circleup-media-minio:9000` (internal) and `MINIO_PUBLIC_ENDPOINT=http://localhost:9000` (browser-accessible).

### 2.11 Testing & Verification

- **Automated Test Suite (`.\mvnw.cmd test`):** Verified **136/136 passed** (`0` failures, `0` errors, `0` skipped) across 13 test classes:
  - `AlbumControllerTest` (38), `MediaControllerTest` (24), `MediaServiceTest` (16), `AlbumServiceTest` (14), `MinioMediaStorageClientTest` (11), `SecurityConfigTest` (7), `JwtValidationServiceTest` (7), `MediaSchemaAndRepositoryTest` (6), `JwtPropertiesTest` (4), `GroupMembershipClientProfileTest` (3), `MinioPropertiesTest` (3), `SchemaConfigurationTest` (2), `MediaServiceApplicationTests` (1).
- **Live Docker Integration (Observed in Session Context):** Containerized PostgreSQL + MinIO + Media Service (`local-dev` profile) tested JWT auth, album CRUD, presigned upload/completion, download with SHA-256 integrity match, and media/album deletion.

---

## Section 3 — Current Media Frontend Status

- **Status:** **Not yet implemented** (`frontend/member-web/src/features/media/` does not exist).
- **Existing `member-web` Foundation (`React ^19.3.1`, `TypeScript ^5.9.3`, `Vite ^8.4.3`, `Axios ^1.22.0`, `Vitest ^5.1.2`):**
  - **Entry & Routing:** `src/main.tsx` → `src/app/App.tsx` (`BrowserRouter` + `AuthProvider bootstrapSession`) → `src/app/routes.tsx`.
  - **Auth & HTTP:** `tokenStorage.ts` keeps access tokens in memory (`HttpOnly` cookie refresh via `/api/auth/refresh`); `shared/api/httpClient.ts` injects `Authorization: Bearer` and normalizes errors via `apiError.ts` (`ApiClientError`).
  - **UI & Nav:** `shared/styles/global.css` (`--cu-*` tokens), `PageHeader`, `EmptyState`, `StatusNotice`, `Icons` (`ImageIcon` already present). `src/app/layout/navItems.ts` already lists `Media` under `UPCOMING_NAV_GROUPS`.
- **Required Target Structure (`frontend/member-web/src/features/media/`):**
  - `api/mediaApi.ts` (uses `httpClient` for `/media/**` and **native `fetch` without JWT/cookies** for presigned MinIO `PUT`), `types/media.ts` (including `MediaPageResponse<T>` for `PageResponse`), `utils/validation.ts`, `components/`, `pages/` (`MediaAlbumsPage.tsx`, `AlbumDetailPage.tsx`), and `__tests__/`.

---

## Section 4 — Other Agent 4 Services

| Service Directory | Exists? | Spring Boot / Migrations / APIs / Tests | Status | Intended Integration Dependencies |
| :--- | :--- | :--- | :--- | :--- |
| `services/location-service/` | No | None | **Not Started** | Agent 1 JWT/Gateway, Agent 2 `group-service`, Redis, Event Service |
| `services/notification-service/` | No | None | **Not Started** | Agent 1 JWT/Gateway, RabbitMQ events from all services |
| `services/report-service/` | No | None | **Not Started** | Agent 1 JWT/Gateway (`ROLE_ADMIN`), target IDs from Agents 2/3/4 |
| `services/call-service/` | No | None | **Not Started** | Agent 1 JWT/Gateway, Agent 2 `group-service`, LiveKit |

---

## Section 5 — Shared Infrastructure

Verified contents of `infrastructure/`:
- `infrastructure/mongodb/.gitkeep` (placeholder)
- `infrastructure/rabbitmq/.gitkeep` (placeholder — needed for `notification-service`)
- `infrastructure/redis/.gitkeep` (placeholder — used by `auth-service` and future `location-service`)
- **Missing:** `infrastructure/minio/` and `infrastructure/livekit/` folders, plus MinIO/Media variables in root `.env.example` and root `docker-compose.yml` integration.

---

## Section 6 — Integration with Other Agents

| Dependency Owner | What is Needed | Current State in Repo |
| :--- | :--- | :--- |
| **Agent 1** (`auth-service`, `gateway/nginx`, `.env.example`) | Replace `/api/media` `503` placeholder in `gateway/nginx/conf.d/default.conf.template` with `proxy_pass` to `media-service:8087`; update `NGINX_ENVSUBST_FILTER` in `gateway/nginx/Dockerfile`; add MinIO/Media vars to `.env.example`. | `/api/media` currently returns static `503`; `.env.example` only has `MEDIA_DB_USERNAME`/`PASSWORD`. |
| **Agent 2** (`group-service`, `user-service`) | Merge `origin/jeevitha` / PR #4 work into `develop`; confirm HTTP membership API contract so Media Service can replace `PendingGroupMembershipClient`; expose group list API for frontend `groupId` selection. | `group-service` and `user-service` exist on `origin/main` and `origin/jeevitha`, but are `.gitkeep` stubs on `origin/develop` and `param`. |
| **Agent 3** (`expense-service`, `event-service`) | Coordinate platform moderation/notification event schemas later in Sprint 3/4. | `expense-service` is merged into `develop`/`param`. |

---

## Section 7 — Remaining Media Service Work Checklist

| Track | Remaining Task | Owner | Dependencies | Acceptance Criteria |
| :--- | :--- | :--- | :--- | :--- |
| **A. Media Frontend** | Build `src/features/media/` in `member-web`, register `/media` & `/media/albums/:albumId`, promote `Media` in `navItems.ts` | Agent 4 | Gateway or local Vite `/api/media` proxy, MinIO CORS | Album CRUD, 3-step upload (`fetch` PUT without JWT), grid, download, delete, Vitest + `vite build` pass |
| **B. Backend Integration** | Implement HTTP `GroupMembershipClient`; add abandoned `PENDING`/`FAILED` cleanup or cancel flow; confirm `VIDEO` MIME/size limits | Agent 4 | Agent 2 Group Service API, team sign-off | `PendingGroupMembershipClient` replaced; non-members get `403` without `local-dev`; `136+` tests pass |
| **C. Gateway Integration** | Route `/api/media/` to `media-service:8087` in NGINX template & `Dockerfile` | Agent 1 | Media Service container name/port (`8087`) | Requests to `:8080/api/media/**` reach `media-service` |
| **D. Group Service** | Merge `group-service` to `develop` & publish membership endpoint contract | Agent 2 | Agent 2 PR to `develop` | `media-service` verifies real group membership |
| **E. MinIO Browser CORS** | Allow `PUT`/`GET` from `http://localhost:5173` with `Content-Type` on MinIO bucket | Agent 1 / Agent 4 | Local/Docker MinIO | Browser presigned `PUT` succeeds without CORS errors |
| **F. Full E2E Testing** | Test login (`auth-service`) → NGINX → `media-service` → MinIO → `member-web` | Agent 4 + Team | Tracks A–E | Full user flow passes end-to-end |
| **G. Docs & Handover** | Keep `docs/api-contracts/media-service.md` and `services/media-service/README.md` synced | Agent 4 | Tracks A–B | Docs match final Group Service & video config |

---

## Section 8 — Local Development & Testing Guide (Windows PowerShell)

1. **Prerequisites:** Java 21, Docker Desktop, Node.js + npm.
2. **Start PostgreSQL & MinIO (Docker):** Ensure local containers (e.g. `circleup-media-postgres` on `5432`, `circleup-media-minio` on `9000`/`9001` with bucket `circleup-media`) are running.
3. **Configure Environment Variables (PowerShell — use your own local secrets):**
```powershell
$env:DB_HOST = "localhost"
$env:DB_PORT = "5432"
$env:DB_NAME = "circleup_wxgv"
$env:MEDIA_DB_USERNAME = "circleup_agent4"
$env:MEDIA_DB_PASSWORD = "<YOUR_LOCAL_DB_PASSWORD>"
$env:CIRCLEUP_JWT_SECRET = "<YOUR_MIN_32_BYTE_RAW_UTF8_SECRET>"
$env:JWT_ISSUER = "circleup-auth-service"
$env:MINIO_ENDPOINT = "http://localhost:9000"
$env:MINIO_PUBLIC_ENDPOINT = "http://localhost:9000"
$env:MINIO_ACCESS_KEY = "<YOUR_MINIO_ACCESS_KEY>"
$env:MINIO_SECRET_KEY = "<YOUR_MINIO_SECRET_KEY>"
$env:MINIO_BUCKET = "circleup-media"
```
4. **Run Media Service (`local-dev` profile only for local testing without Group Service):**
```powershell
Set-Location "E:\learnproject fsd\CircleUp\services\media-service"
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local-dev"
```
5. **Verify Health:** `Invoke-RestMethod http://localhost:8087/actuator/health`
6. **Obtain JWT from Auth Service (when running on `:8081` or `:8080`):** Call `POST /api/auth/login` with a test user and pass `Authorization: Bearer <accessToken>` to `/api/media/**`.
7. **Run Backend Tests:**
```powershell
Set-Location "E:\learnproject fsd\CircleUp\services\media-service"; .\mvnw.cmd test
Set-Location "E:\learnproject fsd\CircleUp\services\auth-service"; .\mvnw.cmd test
Set-Location "E:\learnproject fsd\CircleUp\services\expense-service"; .\mvnw.cmd test
```
8. **Run Frontend Tests & Production Builds:**
```powershell
Set-Location "E:\learnproject fsd\CircleUp\frontend\member-web"; npm ci; npm test; npm run build
Set-Location "E:\learnproject fsd\CircleUp\frontend\admin-portal"; npm ci; npm test; npm run build
```

---

## Section 9 — Git & Delivery Status

- **Current branch:** `param` (synchronized with `origin/param` at `6d8bffc708ed9c28a33b6f057229eabf6143c59b`).
- **Backup branch:** `backup/param-before-develop-merge` (`c6c8d37b3cb86b5a4f08b489aeff0eced31df08c`).
- **Merged from `origin/develop` (`f17ce74`):** `auth-service`, `expense-service`, `gateway/nginx`, `frontend/member-web` auth shell, `frontend/admin-portal` auth & dashboard, `.env.example`.
- **Media Service status:** Committed and pushed on `origin/param`; **not yet merged into `develop`**.
- **Note on Agent 2:** `services/group-service/` and `services/user-service/` are on `origin/jeevitha` and `origin/main` (PR #4), not yet in `origin/develop`.

---

## Section 10 — Final Executive Summary

1. **Completed:** Media Service backend (`13` REST endpoints), PostgreSQL/Flyway schema (`V1__init_media_schema.sql`), stateless HS256 JWT validation, MinIO presigned PUT/GET & delete integration, `Dockerfile`/`.dockerignore`, `README.md`, `docs/api-contracts/media-service.md`, and `local-dev` test profile.
2. **Verified Working:** `136/136` Media Service tests, `93/93` Auth Service tests, `37/37` Expense Service tests, `24/24` Member Web tests + Vite build, and `23/23` Admin Portal tests + Vite build.
3. **Remaining:** Media frontend (`frontend/member-web/src/features/media/`), HTTP `GroupMembershipClient`, `location-service`, `notification-service`, `report-service`, `call-service`, and remaining `infrastructure/` configs.
4. **Blocked by Other Agents:** Agent 1 NGINX `/api/media` route + `.env.example` MinIO vars; Agent 2 `group-service` merge into `develop` + membership API contract.
5. **Next Milestone:** Implement `frontend/member-web/src/features/media/` (album list/create/detail, 3-step upload, grid, download, delete, Vitest suite) and wire `/api/media` gateway + Group Service membership once available.
6. **Definition of Done (Media Handover):** Media Service merged into `develop`, real `GroupMembershipClient` active, NGINX `/api/media/` routing live, Member Web Media UI tested end-to-end against Auth + Group + Media + MinIO, and all backend/frontend CI checks green.
