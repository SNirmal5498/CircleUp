# CircleUp Media Service (`media-service`)

Album and media metadata microservice for CircleUp (`server.port=8087`, base path `/api/media`), built with Java 21, Spring Boot `4.2.0`, Spring Security (validation-only HS256 JWT), Spring Data JPA, Flyway, PostgreSQL (`circleup_wxgv`, `media_service` schema), and MinIO object storage.

---

## Database & Migrations

- **Database:** Shared PostgreSQL `circleup_wxgv` (`sslmode=require`)
- **Schema:** `media_service` (`spring.flyway.create-schemas=false`, `spring.jpa.hibernate.ddl-auto=validate`)
- **Migration:** [`V1__init_media_schema.sql`](src/main/resources/db/migration/V1__init_media_schema.sql)
  - `albums` — group-scoped albums (`GROUP_MEMBERS` / `PRIVATE`), unique `(id, group_id)` constraint, indexes on `(group_id, created_at DESC)` and `created_by`.
  - `media_items` — media metadata & MinIO object references (`IMAGE` / `VIDEO`, `PENDING` / `READY` / `FAILED`), composite FK `(album_id, group_id) REFERENCES albums(id, group_id) ON DELETE RESTRICT`, unique `storage_key`, `CHECK (file_size_bytes > 0)`, indexes on `(album_id, created_at DESC)`, `(group_id, created_at DESC)`, and `uploaded_by`.

---

## Environment Variables

Configured in [application.properties](src/main/resources/application.properties) (never commit real credentials or `.env` files):

| Variable | Required | Default | Description |
| :--- | :--- | :--- | :--- |
| `DB_HOST` | Yes (unless `MEDIA_DB_URL` set) | — | PostgreSQL host |
| `DB_PORT` | No | `5432` | PostgreSQL port |
| `DB_NAME` | Yes (unless `MEDIA_DB_URL` set) | — | Shared PostgreSQL database (`circleup_wxgv`) |
| `MEDIA_DB_URL` | No | Constructed from `DB_*` | Optional full JDBC URL override (`currentSchema=media_service&sslmode=require`) |
| `MEDIA_DB_USERNAME` | **Yes** | — | PostgreSQL username (`circleup_agent4`) |
| `MEDIA_DB_PASSWORD` | **Yes** | — | PostgreSQL password |
| `CIRCLEUP_JWT_SECRET` | **Yes** | *(fallback `JWT_SECRET`)* | HS256 shared secret (raw UTF-8, `>= 32` bytes) |
| `JWT_ISSUER` | No | `circleup-auth-service` | Expected JWT `iss` claim |
| `MINIO_ENDPOINT` | For storage ops | `http://localhost:9000` | Internal MinIO endpoint (stat/delete) |
| `MINIO_PUBLIC_ENDPOINT` | No | Falls back to `MINIO_ENDPOINT` | Browser-accessible MinIO endpoint (presigned PUT/GET URLs) |
| `MINIO_ACCESS_KEY` | For storage ops | *(empty)* | MinIO access key |
| `MINIO_SECRET_KEY` | For storage ops | *(empty)* | MinIO secret key |
| `MINIO_BUCKET` | No | `circleup-media` | Target MinIO bucket |
| `MINIO_REGION` | No | `us-east-1` | MinIO region |
| `MINIO_PRESIGNED_URL_EXPIRY` | No | `15m` | Presigned upload PUT URL TTL |
| `MINIO_DOWNLOAD_URL_EXPIRY` | No | `15m` | Presigned download GET URL TTL |
| `MEDIA_IMAGE_ALLOWED_TYPES` | No | `image/jpeg,image/png,image/webp` | Comma-separated allowed image MIME types |
| `MEDIA_IMAGE_MAX_SIZE_BYTES` | No | `10485760` | Max image size in bytes (10 MB) |
| `MEDIA_VIDEO_ALLOWED_TYPES` | For video uploads | *(empty)* | Allowed video MIME types (empty = video uploads rejected) |
| `MEDIA_VIDEO_MAX_SIZE_BYTES` | For video uploads | `0` | Max video size in bytes (`<= 0` = video uploads rejected) |

---

## Endpoints

All `/api/media/**` endpoints require `Authorization: Bearer <access-token>`. Actuator health (`/actuator/health`, `/actuator/health/**`) is public.

### Album Endpoints (`AlbumController`)
| Method | Path | Success Status | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/media/albums` | `201 Created` | Create an album in a group |
| `GET` | `/api/media/groups/{groupId}/albums` | `200 OK` | List visible albums in a group |
| `GET` | `/api/media/albums/{albumId}` | `200 OK` | Get album details by ID |
| `PATCH` | `/api/media/albums/{albumId}` | `200 OK` | Partially update album `title`, `description`, or `visibility` |
| `DELETE` | `/api/media/albums/{albumId}` | `204 No Content` | Delete an empty album (`409` if it contains media) |

### Media Endpoints (`MediaController`)
| Method | Path | Success Status | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/media/upload-url` | `201 Created` | Initiate upload (`PENDING` record + presigned PUT URL) |
| `POST` | `/api/media/complete` | `200 OK` | Verify object in MinIO and mark `READY` |
| `GET` | `/api/media/groups/{groupId}/items` | `200 OK` | Paginated group media (`PagedResponse`) |
| `GET` | `/api/media/albums/{albumId}/items` | `200 OK` | Paginated `READY` album media (`PageResponse`) |
| `GET` | `/api/media/{mediaId}` | `200 OK` | Get media item metadata |
| `GET` | `/api/media/items/{mediaId}` | `200 OK` | Get media item metadata (compatibility alias) |
| `GET` | `/api/media/{mediaId}/download-url` | `200 OK` | Generate presigned GET URL for `READY` media |
| `DELETE` | `/api/media/{mediaId}` | `204 No Content` | Delete MinIO object and DB metadata |

Full request/response schemas are documented in [docs/api-contracts/media-service.md](../../docs/api-contracts/media-service.md).

---

## Pending Dependencies

- **Group Service (`group-service`, Agent 2):** `PendingGroupMembershipClient` fails closed with HTTP `503` (`GROUP_MEMBERSHIP_UNAVAILABLE`) until Group Service publishes its membership/group-admin verification API contract.
- **Platform / Gateway / Infra (Agent 1):** MinIO container & `circleup-media` bucket provisioning in `docker-compose.yml`, `.env.example` MinIO/media variables, and `/api/media/**` → `media-service:8087` routing in `gateway/nginx/`.
- **Team Sign-off:** Allowed `VIDEO` MIME types/size limits and final album-deletion retention policy.

---

## Local End-to-End Testing (`local-dev` Profile)

> **WARNING — TEST-ONLY MODE:** Never enable `local-dev` in production or shared staging environments. Under `local-dev`, `LocalDevGroupMembershipClient` returns `true` for all group membership checks so you can test PostgreSQL, MinIO presigned uploads/downloads, and JWT/ownership rules before Agent 2's Group Service is integrated. The default profile remains fail-closed (`PendingGroupMembershipClient` → `503`).

To enable `local-dev` in Docker, pass `SPRING_PROFILES_ACTIVE=local-dev`:

```powershell
docker run --rm --name circleup-media-service `
  -e "SPRING_PROFILES_ACTIVE=local-dev" `
  ...
```

---

## Build & Test

Tests run against an in-memory H2 database in `MODE=PostgreSQL` (`application-test.properties`) with mocked Group Service and MinIO boundaries—no running PostgreSQL or MinIO server is required.

From `services/media-service`:

```powershell
.\mvnw.cmd test
```
