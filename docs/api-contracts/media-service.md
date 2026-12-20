# Media Service API Contract (`media-service`)

- **Owning Service:** `media-service` (Agent 4)
- **Port:** `8087` (proposed in ADR 0001)
- **Base Path:** `/api/media`
- **Contract Version:** `v1` (Sprint 2 / Sprint 3 integration baseline)

---

## 1. Authentication, Security & Error Handling

- **Authentication:** Every `/api/media/**` endpoint requires `Authorization: Bearer <access-token>` (HS256 JWT issued by `auth-service`).
  - `sub`: Authenticated user UUID (used as `createdBy` / `uploadedBy`; never accepted from client payloads or query params).
  - `roles`: Preserved with `ROLE_` prefix (e.g. `ROLE_USER`, `ROLE_ADMIN`).
- **Health:** `GET /actuator/health` and `/actuator/health/**` are public.
- **Membership Gate (Pending Integration):** Every group-scoped operation calls `GroupMembershipClient.isGroupMember(groupId, userId)`. While `PendingGroupMembershipClient` is active, requests fail closed with HTTP `503` (`GROUP_MEMBERSHIP_UNAVAILABLE`). Non-members (including non-member `ROLE_ADMIN`) receive `403`.
- **No Internal Storage Leaks:** `storageBucket`, `storageKey`, MinIO credentials, and internal endpoints are never returned in API responses or error bodies.
- **Error Envelope (ADR 0001 `ApiErrorResponse`):**
  ```json
  {
    "timestamp": "2026-12-18T04:00:00Z",
    "status": 400,
    "error": "Bad Request",
    "code": "VALIDATION_ERROR",
    "message": "Request validation failed.",
    "path": "/api/media/albums",
    "details": [
      { "field": "title", "message": "title is required" }
    ],
    "correlationId": "req-1234"
  }
  ```
  - Standard status codes: `400` (`VALIDATION_ERROR`, `INVALID_REQUEST_BODY`, `INVALID_PARAMETER`), `401` (`UNAUTHORIZED`), `403` (`FORBIDDEN`), `404` (`RESOURCE_NOT_FOUND`), `409` (`CONFLICT`), `503` (`GROUP_MEMBERSHIP_UNAVAILABLE`, `MEDIA_STORAGE_UNAVAILABLE`).

---

## 2. Endpoints Summary

### `AlbumController` (`/api/media`)
| Method | Path | Success Status | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/media/albums` | `201 Created` | Create album |
| `GET` | `/api/media/groups/{groupId}/albums` | `200 OK` | List visible albums in group |
| `GET` | `/api/media/albums/{albumId}` | `200 OK` | Get album by ID |
| `PATCH` | `/api/media/albums/{albumId}` | `200 OK` | Partially update album |
| `DELETE` | `/api/media/albums/{albumId}` | `204 No Content` | Delete empty album (`409` if non-empty) |

### `MediaController` (`/api/media`)
| Method | Path | Success Status | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/media/upload-url` | `201 Created` | Initiate upload (`PENDING` + presigned PUT URL) |
| `POST` | `/api/media/complete` | `200 OK` | Complete upload (`PENDING` → `READY`) |
| `GET` | `/api/media/groups/{groupId}/items` | `200 OK` | Paginated group media (`PagedResponse<MediaItemResponse>`) |
| `GET` | `/api/media/albums/{albumId}/items` | `200 OK` | Paginated `READY` album media (`PageResponse<MediaItemResponse>`) |
| `GET` | `/api/media/{mediaId}` | `200 OK` | Get media metadata |
| `GET` | `/api/media/items/{mediaId}` | `200 OK` | Get media metadata (compatibility alias) |
| `GET` | `/api/media/{mediaId}/download-url` | `200 OK` | Generate presigned GET URL (`15m` default TTL) |
| `POST` | `/api/media/{mediaId}/cancel` | `204 No Content` | Cancel a `PENDING` upload (uploader or member `ROLE_ADMIN`) |
| `DELETE` | `/api/media/{mediaId}` | `204 No Content` | Delete MinIO object and DB metadata |

---

## 3. DTO Definitions

### Album DTOs

- **`CreateAlbumRequest`** (record)
  - `groupId`: `UUID` (required)
  - `title`: `String` (required, non-blank, max 150)
  - `description`: `String` (optional, max 1000)
  - `visibility`: `AlbumVisibility` (`GROUP_MEMBERS` | `PRIVATE`, optional, defaults to `GROUP_MEMBERS`)

- **`AlbumResponse`** (record)
  - `id`: `UUID`
  - `groupId`: `UUID`
  - `createdBy`: `UUID`
  - `title`: `String`
  - `description`: `String` (nullable)
  - `visibility`: `AlbumVisibility` (`GROUP_MEMBERS` | `PRIVATE`)
  - `createdAt`: `Instant`
  - `updatedAt`: `Instant`

- **`UpdateAlbumRequest`** (class — partial update; at least one field required; unknown fields rejected with `400`)
  - `title`: `String` (`boolean titleProvided`) — if provided, must be non-blank and max 150
  - `description`: `String` (`boolean descriptionProvided`) — if provided, `null` clears description; max 1000
  - `visibility`: `AlbumVisibility` (`boolean visibilityProvided`) — if provided, must be non-null (`GROUP_MEMBERS` | `PRIVATE`)
  - `unknownFields`: `Set<String>` (captured via `@JsonAnySetter` and rejected with `400`)

### Media & Upload DTOs

- **`CreateUploadUrlRequest`** (record)
  - `groupId`: `UUID` (required)
  - `albumId`: `UUID` (optional)
  - `originalFilename`: `String` (required, non-blank, max 255)
  - `contentType`: `String` (required, non-blank, max 100)
  - `fileSizeBytes`: `Long` (required, `> 0`)
  - `mediaType`: `MediaType` (`IMAGE` | `VIDEO`, required)
  - `caption`: `String` (optional, max 500)

- **`UploadUrlResponse`** (record)
  - `mediaId`: `UUID`
  - `uploadUrl`: `String` (presigned MinIO PUT URL on `MINIO_PUBLIC_ENDPOINT`)
  - `requiredHeaders`: `Map<String, String>` (includes `Content-Type`)
  - `expiresAt`: `Instant`
  - `uploadStatus`: `UploadStatus` (`PENDING`)

- **`CompleteUploadRequest`** (record)
  - `mediaId`: `UUID` (required)

- **`MediaItemResponse`** (record)
  - `id`: `UUID`
  - `albumId`: `UUID` (nullable)
  - `groupId`: `UUID`
  - `uploadedBy`: `UUID`
  - `mediaType`: `MediaType` (`IMAGE` | `VIDEO`)
  - `originalFilename`: `String`
  - `contentType`: `String`
  - `fileSizeBytes`: `Long`
  - `uploadStatus`: `UploadStatus` (`PENDING` | `READY` | `FAILED`)
  - `caption`: `String` (nullable)
  - `createdAt`: `Instant`

- **`DownloadUrlResponse`** (record)
  - `mediaId`: `UUID`
  - `downloadUrl`: `String` (presigned MinIO GET URL on `MINIO_PUBLIC_ENDPOINT`)
  - `expiresAt`: `Instant`

---

## 4. Pagination Envelopes (Important Difference)

Both paginated endpoints accept `page` (default `0`, `>= 0`) and `size` (default `20`, `1`–`100`), returning `400` (`VALIDATION_ERROR`) for out-of-range values, but use **different** wrapper field names:

1. **`GET /api/media/groups/{groupId}/items` → `PagedResponse<T>`** (matches frontend `PaginatedResponse<T>`):
   - `items`: `List<T>`
   - `page`: `int`
   - `size`: `int`
   - `totalItems`: `long`
   - `totalPages`: `int`
2. **`GET /api/media/albums/{albumId}/items` → `PageResponse<T>`** (Spring-style page envelope, `READY` items only):
   - `content`: `List<T>`
   - `page`: `int`
   - `size`: `int`
   - `totalElements`: `long`
   - `totalPages`: `int`

---

## 5. Upload, Completion & Download Flows

1. **Upload Initiation (`POST /api/media/upload-url`):**
   - Validates file metadata (`IMAGE`: `image/jpeg`, `image/png`, `image/webp`, max 10 MB; `VIDEO`: rejected with `400` unless configured), group membership, and optional `albumId` (must belong to `groupId`; `PRIVATE` albums require creator or verified `ROLE_ADMIN`).
   - Persists `Media` with `uploadStatus = PENDING` and generates a presigned PUT URL (15m default expiry). If URL generation fails, the `PENDING` row is rolled back (`503`).
2. **Direct Browser Upload to MinIO:**
   - Frontend executes `PUT <uploadUrl>` with `requiredHeaders` (`Content-Type`) directly against MinIO (`MINIO_PUBLIC_ENDPOINT`).
3. **Upload Completion (`POST /api/media/complete`):**
   - Acquires a pessimistic lock on the `Media` row, verifies caller is the original `uploadedBy` and an active group member, requires `uploadStatus == PENDING` (`409` otherwise), checks object existence in MinIO (`409` if missing), and verifies actual `sizeBytes` and `Content-Type` match the initiated metadata (`400` on mismatch) before transitioning `PENDING` → `READY`.
4. **Presigned Download (`GET /api/media/{mediaId}/download-url`):**
   - Verifies group membership, `PRIVATE` album visibility (`album.createdBy`, `media.uploadedBy`, or verified `ROLE_ADMIN`), and `uploadStatus == READY` (`409` for `PENDING`/`FAILED`), then returns a temporary presigned GET URL (`MINIO_DOWNLOAD_URL_EXPIRY`, default `15m`).
5. **Upload Cancellation & Scheduled Cleanup (`POST /api/media/{mediaId}/cancel`):**
   - Explicit cancellation fences a `PENDING` upload to `FAILED` inside a short transaction (preventing concurrent `completeUpload` promotion), deletes any MinIO object outside the transaction, and removes the `FAILED` DB record (`204 No Content`; `409` if already `READY` or `FAILED`). If MinIO is unavailable, `503` is returned and the `FAILED` record is retained for scheduled cleanup.
   - Scheduled cleanup (`MEDIA_CLEANUP_ENABLED=true`, `30m` `PENDING` expiration, `30m` `FAILED` retention, `15m` interval, batch size `50`) fences abandoned `PENDING` uploads to `FAILED` and deletes expired `FAILED` objects and rows without ever touching `READY` media.
