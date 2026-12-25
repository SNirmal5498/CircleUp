# CircleUp Media Service — AWS S3 & MinIO Storage Setup Guide

This guide explains how CircleUp's `media-service` uses **MinIO** for local development and **Amazon S3** (AWS SDK for Java 2.x, `2.29.52`) for cloud/production hosting, and walks another developer through setting up their own AWS account, S3 bucket, IAM identity, CORS policy, and local or production deployment from scratch.

> **Security notice:** Never commit AWS access keys, secret keys, `.env` files, or personal `docker-compose.local.yml` overrides to Git. Every example below uses placeholders only.

---

## 1. CircleUp Storage Architecture

`media-service` decouples all business logic from object storage SDK types through the `MediaStorageClient` interface (`services/media-service/src/main/java/com/circleup/media/storage/MediaStorageClient.java`).

```mermaid
flowchart LR
  Browser["Member Web (React + Vite :5173)"] -->|"1. /api/media/* (Bearer JWT)"| Gateway["NGINX Gateway (:8085)"]
  Gateway -->|"Proxy :8087"| Media["Media Service (:8087)"]
  Media -->|"Metadata & Flyway (media_service schema)"| Postgres["PostgreSQL (shared DB)"]
  Media -->|"Token-version check (fail-closed)"| Redis["Redis (:6379)"]
  Media -->|"Group membership check"| Group["Group Service (:8083)"]
  Media -->|"Head/Put/Get/Delete & Presign"| Storage["MinIO (local) OR Amazon S3 (prod)"]
  Browser -->|"2. Direct Presigned PUT / GET (no JWT, credentials: omit)"| Storage
```

Key design properties verified from the implementation:
- **Private bucket only:** Media objects are never served publicly. The browser uploads and downloads directly using short-lived presigned URLs (`PUT` and `GET`).
- **No JWT sent to storage:** In `frontend/member-web/src/features/media/api/mediaApi.ts`, both `uploadFileToPresignedUrl` and `downloadFileFromPresignedUrl` use native `fetch(..., { credentials: 'omit' })` and strip any `Authorization` or `Cookie` headers before sending requests to MinIO or S3.
- **Metadata lives in PostgreSQL:** Albums, media records, upload lifecycle statuses (`PENDING`, `READY`, `FAILED`), and object keys are stored in the `media_service` schema.
- **Lifecycle operations:** Both `MinioMediaStorageClient` and `S3MediaStorageClient` implement all seven `MediaStorageClient` methods:
  1. `generatePresignedPutUrl(objectKey, contentType, expiry)`
  2. `generatePresignedGetUrl(objectKey, expiry)`
  3. `objectExists(objectKey)`
  4. `getObjectMetadata(objectKey)`
  5. `deleteObject(objectKey)`
  6. `putObject(objectKey, data, contentType)`
  7. `getObjectBytes(objectKey)`
- **Object key validation:** `S3MediaStorageClient` rejects null/blank keys, leading `/`, `\`, and `..` path segments.
- **Error mapping:** Missing objects (`NoSuchKeyException` or HTTP `404`) return `Optional.empty()` from metadata/bytes lookups. All other AWS SDK failures are mapped to `MediaStorageUnavailableException`.

---

## 2. MinIO and AWS S3 Provider Switching

Provider selection is controlled exclusively by `STORAGE_PROVIDER` (mapped to `circleup.storage.provider`):

| `STORAGE_PROVIDER` | Active Spring Beans | Inactive Beans |
| :--- | :--- | :--- |
| `minio` *(default / unset)* | `MinioClientProvider`, `MinioMediaStorageClient` | `S3ClientConfig`, `S3MediaStorageClient` |
| `s3` | `S3ClientConfig` (`S3Client`, `S3Presigner`), `S3MediaStorageClient` | `MinioClientProvider`, `MinioMediaStorageClient` |
| Anything else | **Startup fails fast** via `StorageProviderValidator` | — |

Exact conditional rules:
- `MinioClientProvider` and `MinioMediaStorageClient` use `@ConditionalOnProperty(name = "circleup.storage.provider", havingValue = "minio", matchIfMissing = true)`.
- `S3ClientConfig` and `S3MediaStorageClient` use `@ConditionalOnProperty(name = "circleup.storage.provider", havingValue = "s3")`.
- `StorageProviderValidator` accepts only `minio` or `s3` (case-insensitive, trimmed) and throws `IllegalStateException` on any unsupported value.
- **Both providers can never be registered simultaneously.**

### Independent Storage (No Automatic Migration)

> **Important:** MinIO and Amazon S3 store objects **completely independently**. Switching `STORAGE_PROVIDER` between `minio` and `s3` does **not** copy, sync, or migrate existing objects.
>
> - Records uploaded while using `STORAGE_PROVIDER=minio` exist only in your local MinIO volume (`circleup-minio-data`). If you switch to `s3`, PostgreSQL will still list those records, but metadata checks and presigned download URLs will point to S3 where those object keys do not exist (`404` / missing object).
> - Likewise, records uploaded to S3 will not appear in local MinIO when switching back.
> - To migrate existing objects between MinIO and S3, copy them explicitly (for example with `mc mirror` or `aws s3 sync`) preserving the exact object keys stored in `media_service`.

---

## 3. Main `docker-compose.yml` Configuration

In the root `docker-compose.yml`, the `media-service` container passes through both storage configurations with `minio` as the safe default:

```yaml
      # Storage provider selector: minio (local default) | s3 (AWS S3)
      STORAGE_PROVIDER: ${STORAGE_PROVIDER:-minio}
      S3_BUCKET: ${S3_BUCKET:-}
      AWS_REGION: ${AWS_REGION:-us-east-1}
      S3_PRESIGNED_URL_EXPIRY: ${S3_PRESIGNED_URL_EXPIRY:-15m}
      S3_DOWNLOAD_URL_EXPIRY: ${S3_DOWNLOAD_URL_EXPIRY:-15m}
      S3_ENDPOINT: ${S3_ENDPOINT:-}
      # MinIO object storage (internal endpoint for server ops, public for presigned browser URLs)
      MINIO_ENDPOINT: ${MINIO_ENDPOINT:-http://minio:9000}
      MINIO_PUBLIC_ENDPOINT: ${MINIO_PUBLIC_ENDPOINT:-http://localhost:9000}
      MINIO_ACCESS_KEY: ${MINIO_ACCESS_KEY:-}
      MINIO_SECRET_KEY: ${MINIO_SECRET_KEY:-}
      MINIO_BUCKET: ${MINIO_BUCKET:-circleup-media}
      MINIO_REGION: ${MINIO_REGION:-us-east-1}
      MINIO_PRESIGNED_URL_EXPIRY: ${MINIO_PRESIGNED_URL_EXPIRY:-15m}
      MINIO_DOWNLOAD_URL_EXPIRY: ${MINIO_DOWNLOAD_URL_EXPIRY:-15m}
```

Key Compose notes:
- **No AWS credentials in `docker-compose.yml`:** `S3ClientConfig` uses AWS SDK v2 `DefaultCredentialsProvider.create()`.
- **Custom endpoint behavior:** When `S3_ENDPOINT` is blank/unset (standard AWS S3), normal virtual-hosted-style addressing is used. When `S3_ENDPOINT` is set to a valid absolute URL (e.g., LocalStack for local testing), `S3ClientConfig` enables path-style access automatically.
- **Optional MinIO profile:** The `minio` service is assigned `profiles: ["minio"]`, and `media-service.depends_on.minio` sets `required: false` while `redis` remains mandatory (`condition: service_healthy`).
  - **MinIO mode:** Set `COMPOSE_PROFILES=minio` (default in `.env.example`) or pass `--profile minio` so Compose starts MinIO and waits for it to be healthy.
  - **S3 mode:** Leave `COMPOSE_PROFILES` empty/unset (or do not pass `--profile minio`). Compose skips starting MinIO completely while still waiting for Redis to be healthy.

---

## 4. Create a New AWS S3 Bucket From Scratch

In your own AWS account:

1. Open the **AWS Management Console → S3 → Create bucket**.
2. Choose a **Bucket name** that is globally unique (e.g., `<your-bucket-name>`).
3. Select the **AWS Region** closest to your users/hosting (e.g., `<your-aws-region>` such as `ap-south-1` or `us-east-1`). Record this exact region code for `AWS_REGION`.
4. Under **Object Ownership**, select **ACLs disabled (recommended)**.
5. Under **Block Public Access settings for this bucket**, keep **Block *all* public access** **ENABLED**.
6. Under **Bucket Versioning**, choose **Disabled** (or **Enabled** if you want accidental-delete protection; note that deleting an object via `deleteObject` will then create a delete marker instead of immediately purging old versions).
7. Under **Default encryption**, keep **Server-side encryption with Amazon S3 managed keys (SSE-S3)** enabled (or choose SSE-KMS if your organization requires KMS).
8. Leave **Bucket Key** enabled if using SSE-KMS to reduce KMS costs.
9. Click **Create bucket**.

Alternatively, via AWS CLI:

```bash
aws s3api create-bucket \
  --bucket <your-bucket-name> \
  --region <your-aws-region> \
  --create-bucket-configuration LocationConstraint=<your-aws-region>
```

*(Omit `--create-bucket-configuration` if `<your-aws-region>` is `us-east-1`.)*

---

## 5. Recommended Bucket Security Settings

Apply these baseline protections to every CircleUp S3 bucket:

- **Block all public access:** All four Block Public Access toggles must remain **ON**. CircleUp always uses short-lived presigned URLs.
- **Enforce HTTPS (TLS only):** Add a bucket policy that denies any non-HTTPS (`aws:SecureTransport: false`) requests:

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Sid": "DenyInsecureTransport",
      "Effect": "Deny",
      "Principal": "*",
      "Action": "s3:*",
      "Resource": [
        "arn:aws:s3:::<your-bucket-name>",
        "arn:aws:s3:::<your-bucket-name>/*"
      ],
      "Condition": {
        "Bool": {
          "aws:SecureTransport": "false"
        }
      }
    }
  ]
}
```

- **Server-side encryption:** Keep SSE-S3 (AES256) or SSE-KMS enabled by default.
- **No broad bucket policies:** Do not grant `Principal: "*"` any `Allow` permissions. Access should come strictly from the Media Service's IAM role/user.
- **Optional lifecycle rule:** If you enable versioning or want a safety net for abandoned multipart uploads, configure a lifecycle rule to abort incomplete multipart uploads after 1–7 days.

---

## 6. Create an IAM Identity With Least-Privilege Permissions

### Option A: Production (Recommended) — IAM Role

For EC2, ECS, EKS, App Runner, or other AWS workloads, create an **IAM Role** attached to the service runtime. Do **not** generate long-lived access keys for production.

### Option B: Local Development — Dedicated IAM User

Only if testing from your local workstation outside AWS:
1. Open **AWS Console → IAM → Policies → Create policy → JSON**.
2. Paste this least-privilege policy (replace `<your-bucket-name>`):

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Sid": "CircleUpMediaBucketObjects",
      "Effect": "Allow",
      "Action": [
        "s3:PutObject",
        "s3:GetObject",
        "s3:DeleteObject"
      ],
      "Resource": "arn:aws:s3:::<your-bucket-name>/*"
    },
    {
      "Sid": "CircleUpMediaBucketHead",
      "Effect": "Allow",
      "Action": [
        "s3:ListBucket"
      ],
      "Resource": "arn:aws:s3:::<your-bucket-name>"
    }
  ]
}
```

> **Why `s3:ListBucket`?** S3's `HeadObject` returns `404 NoSuchKey` for missing objects when the caller has `s3:ListBucket`; without it, S3 returns `403 AccessDenied`, which `S3MediaStorageClient.getObjectMetadata` treats as a service failure (`MediaStorageUnavailableException`) instead of `Optional.empty()`.

3. Name the policy (e.g., `CircleUpMediaServiceS3Access`).
4. Create a dedicated IAM user (e.g., `circleup-media-local-dev`) with **no console access**, and attach **only** that policy.
5. Under **Security credentials → Create access key**, select **Command Line Interface (CLI)** and save the key pair locally using `aws configure` (never paste keys into `.env`, source files, or Git).

*(If you use SSE-KMS encryption on the bucket, also grant `kms:GenerateDataKey` and `kms:Decrypt` on that specific KMS key ARN.)*

---

## 7. AWS CLI Setup for Local Development

1. Install **AWS CLI v2** on your machine.
2. Configure your local credentials file outside the repository:

```bash
aws configure
```

Enter:
- `AWS Access Key ID`: `<your-access-key-id>`
- `AWS Secret Access Key`: `<your-secret-access-key>`
- `Default region name`: `<your-aws-region>`
- `Default output format`: `json`

This stores credentials in your user home directory:
- **Windows:** `%USERPROFILE%\.aws\credentials` and `%USERPROFILE%\.aws\config`
- **macOS / Linux:** `~/.aws/credentials` and `~/.aws/config`

3. Verify your identity (do not share the output publicly):

```bash
aws sts get-caller-identity
```

4. Mount your host `.aws` directory **read-only** into the `media-service` container using a local-only override file (`docker-compose.local.yml`, never committed):

**Windows (PowerShell host):**
```yaml
services:
  media-service:
    ports:
      - "127.0.0.1:8087:8087"
    environment:
      STORAGE_PROVIDER: s3
      S3_BUCKET: <your-bucket-name>
      AWS_REGION: <your-aws-region>
      S3_PRESIGNED_URL_EXPIRY: 900s
      S3_DOWNLOAD_URL_EXPIRY: 900s
      S3_ENDPOINT: ""
      AWS_SHARED_CREDENTIALS_FILE: /aws/credentials
      AWS_CONFIG_FILE: /aws/config
    volumes:
      - type: bind
        source: "${USERPROFILE}/.aws"
        target: /aws
        read_only: true
```

**macOS / Linux:** replace `source: "${USERPROFILE}/.aws"` with `source: "${HOME}/.aws"`.

Keep `docker-compose.local.yml` excluded from Git via `.git/info/exclude` (or `.gitignore`).

---

## 8. Required Environment Variables

All names match `services/media-service/src/main/resources/application.properties` and `docker-compose.yml` verbatim.

### Storage Provider Selection
| Variable | Property | Default | Required | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| `STORAGE_PROVIDER` | `circleup.storage.provider` | `minio` | No | Selects `minio` or `s3`. Any other value fails startup. |

### Amazon S3 Variables (`STORAGE_PROVIDER=s3`)
| Variable | Property | Default | Required | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| `S3_BUCKET` | `circleup.s3.bucket` | *(empty)* | **Yes** | Target private S3 bucket name (`<your-bucket-name>`). |
| `AWS_REGION` | `circleup.s3.region` | `us-east-1` | **Yes** | AWS region code matching your bucket (e.g., `ap-south-1`, `us-east-1`). |
| `S3_PRESIGNED_URL_EXPIRY` | `circleup.s3.presigned-url-expiry` | `15m` | No | TTL for presigned `PUT` upload URLs (Spring `Duration`, e.g., `15m`, `900s`). |
| `S3_DOWNLOAD_URL_EXPIRY` | `circleup.s3.download-url-expiry` | `15m` | No | TTL for presigned `GET` download URLs (Spring `Duration`, e.g., `15m`, `900s`). |
| `S3_ENDPOINT` | `circleup.s3.endpoint` | *(empty)* | No | Optional custom endpoint override (e.g., LocalStack). Leave empty for real AWS S3; setting it enables path-style access. |
| `AWS_SHARED_CREDENTIALS_FILE` | *(AWS SDK)* | `~/.aws/credentials` | Local Docker only | Path inside the container to a read-only mounted credentials file. |
| `AWS_CONFIG_FILE` | *(AWS SDK)* | `~/.aws/config` | Local Docker only | Path inside the container to a read-only mounted config file. |

*(No `AWS_ACCESS_KEY_ID` or `AWS_SECRET_ACCESS_KEY` property exists in `application.properties`. `DefaultCredentialsProvider` automatically resolves credentials from IAM roles, environment variables, or the shared credentials file.)*

### MinIO Variables (`STORAGE_PROVIDER=minio`)
| Variable | Property | Default | Required | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| `MINIO_ENDPOINT` | `circleup.minio.endpoint` | `http://localhost:9000` (`http://minio:9000` in Compose) | **Yes** | Internal endpoint used by Media Service for `statObject`, `removeObject`, `putObject`, `getObject`. |
| `MINIO_PUBLIC_ENDPOINT` | `circleup.minio.public-endpoint` | `MINIO_ENDPOINT` (`http://localhost:9000` in Compose) | No | Browser-reachable endpoint embedded into presigned URLs. |
| `MINIO_ACCESS_KEY` | `circleup.minio.access-key` | *(empty)* | **Yes** | MinIO access key. |
| `MINIO_SECRET_KEY` | `circleup.minio.secret-key` | *(empty)* | **Yes** | MinIO secret key. |
| `MINIO_BUCKET` | `circleup.minio.bucket` | `circleup-media` | No | Target MinIO bucket name. |
| `MINIO_REGION` | `circleup.minio.region` | `us-east-1` | No | MinIO region name. |
| `MINIO_PRESIGNED_URL_EXPIRY` | `circleup.minio.presigned-url-expiry` | `15m` | No | TTL for presigned `PUT` upload URLs. |
| `MINIO_DOWNLOAD_URL_EXPIRY` | `circleup.minio.download-url-expiry` | `15m` | No | TTL for presigned `GET` download URLs. |

---

## 9. Configure S3 CORS for Local and Production Frontend Origins

Because the React frontend performs direct browser `fetch()` `PUT` and `GET` calls to S3 presigned URLs, your bucket **must** have a CORS rule allowing your frontend origins.

In **AWS Console → S3 → `<your-bucket-name>` → Permissions → Cross-origin resource sharing (CORS)**, configure:

```json
[
  {
    "AllowedHeaders": [
      "Content-Type"
    ],
    "AllowedMethods": [
      "GET",
      "PUT",
      "HEAD"
    ],
    "AllowedOrigins": [
      "http://localhost:5173",
      "http://127.0.0.1:5173",
      "https://<your-production-frontend-domain>"
    ],
    "ExposeHeaders": [
      "ETag"
    ],
    "MaxAgeSeconds": 3000
  }
]
```

Notes:
- **Remove localhost origins** (`http://localhost:5173`, `http://127.0.0.1:5173`) from your **production** bucket CORS policy.
- Do **not** use `"AllowedOrigins": ["*"]` if you only serve known frontend domains.
- The frontend sets `credentials: 'omit'` and sends only `Content-Type` on presigned uploads, so `Authorization` does not need to be in `AllowedHeaders`.

---

## 10. Running CircleUp With MinIO (Local Default)

1. Ensure your root `.env` has valid values for:
   - Shared PostgreSQL (`DB_HOST`, `DB_PORT`, `DB_NAME`, `MEDIA_DB_USERNAME`, `MEDIA_DB_PASSWORD`, `DB_SSL_MODE=require`)
   - Auth/JWT (`CIRCLEUP_JWT_SECRET`, `JWT_ISSUER`)
   - MinIO (`MINIO_ROOT_USER`, `MINIO_ROOT_PASSWORD`, `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY`, `MINIO_BUCKET`, `MINIO_ENDPOINT`, `MINIO_PUBLIC_ENDPOINT`)
   - Keep `STORAGE_PROVIDER=minio` (or omit it, since `minio` is the default).
2. Create the external Docker network once if missing:
   ```bash
   docker network create circleup-net
   ```
3. Start infrastructure and services with the `minio` Compose profile enabled:
   ```bash
   docker compose --profile minio up -d --build --wait
   ```
   *(If `.env` already sets `COMPOSE_PROFILES=minio`, plain `docker compose up -d --build --wait` also activates the `minio` profile automatically.)*
4. Ensure your local MinIO bucket (`circleup-media`) exists and allows CORS from `http://localhost:5173`.
5. Start the frontend (`frontend/member-web`):
   ```bash
   npm run dev
   ```
   *(Ensure `frontend/member-web/.env.local` sets `VITE_DEV_PROXY_TARGET=http://localhost:8085`.)*

---

## 11. Running CircleUp With AWS S3

1. Ensure your AWS bucket, IAM identity/policy, CORS policy, and local `~/.aws` credentials (or production IAM role) are configured per Sections 4–9.
2. In your local environment, create `docker-compose.local.yml` (Section 7) with your own `<your-bucket-name>` and `<your-aws-region>`.
3. Validate the merged Compose config (does not start containers):
   ```bash
   docker compose -f docker-compose.yml -f docker-compose.local.yml config --quiet
   ```
4. Start CircleUp in S3 mode **without** activating the `minio` profile (ensure `COMPOSE_PROFILES` is empty or unset in your `.env`/shell so MinIO is not started):
   ```bash
   docker compose -f docker-compose.yml -f docker-compose.local.yml up -d --build --wait
   ```
   *(Because `minio` has `profiles: ["minio"]` and `media-service.depends_on.minio.required: false`, Compose omits MinIO completely while still requiring Redis to be healthy. For production without `docker-compose.local.yml`, set `STORAGE_PROVIDER=s3`, `S3_BUCKET`, and `AWS_REGION` in your deployment environment and attach an IAM role to the runtime.)*
5. To switch back to MinIO locally, set `STORAGE_PROVIDER=minio` and `COMPOSE_PROFILES=minio` (or pass `--profile minio`) and run:
   ```bash
   docker compose --profile minio up -d --build --wait
   ```

---

## 12. Verify the Active Storage Provider

Check the resolved environment inside the running `circleup-media` container (never prints secret values):

```bash
docker exec circleup-media printenv STORAGE_PROVIDER S3_BUCKET AWS_REGION S3_ENDPOINT
```

Expected for S3:
- `STORAGE_PROVIDER=s3`
- `S3_BUCKET=<your-bucket-name>`
- `AWS_REGION=<your-aws-region>`
- `S3_ENDPOINT=` *(empty)*

Expected for MinIO:
- `STORAGE_PROVIDER=minio`

Check container health:

```bash
docker compose ps media-service
docker logs circleup-media --tail 50
```

Look for a clean startup with `Started MediaServiceApplication` and **no** `IllegalStateException` from `StorageProviderValidator` or `S3ClientConfig`.

*(If you want to run unit tests for provider selection without AWS credentials, run `.\mvnw.cmd test` inside `services/media-service` — `StorageProviderSelectionTest`, `S3ClientConfigTest`, and `S3MediaStorageClientTest` run completely offline.)*

---

## 13. Test Image Upload and Download Through the UI

1. Open the member frontend at `http://localhost:5173`.
2. Sign in with a valid CircleUp account that belongs to at least one group.
3. Navigate to the **Media** section, select your group, and create a temporary album.
4. Upload a small `image/png`, `image/jpeg`, or `image/webp` image (≤ 10 MB, default `MEDIA_IMAGE_MAX_SIZE_BYTES=10485760`).
5. Behind the scenes, the frontend executes:
   - `POST /api/media/upload-url` → receives `mediaId` and presigned S3/MinIO `PUT` URL.
   - Direct browser `PUT <presigned-url>` with `Content-Type` header and `credentials: 'omit'` (no JWT).
   - `POST /api/media/complete` → `media-service` calls `getObjectMetadata` (`HeadObject` on S3 / `statObject` on MinIO) and promotes the item to `READY`.
   - If the direct `PUT` fails, the frontend calls `POST /api/media/{mediaId}/cancel` to mark the pending upload `FAILED`.
6. Click **View** to verify the image preview loads via a presigned `GET` URL (`GET /api/media/{mediaId}/download-url`).
7. Click **Download** to verify the image downloads as a Blob with its original filename.
8. Delete the temporary test image (`DELETE /api/media/{mediaId}`) and confirm it disappears from both the UI and your S3 bucket.
9. Delete the temporary album (`DELETE /api/media/albums/{albumId}`).

---

## 14. Troubleshooting

| Symptom | Likely Cause | Fix |
| :--- | :--- | :--- |
| `Unsupported STORAGE_PROVIDER '...'` at startup | Invalid value for `STORAGE_PROVIDER`. | Set `STORAGE_PROVIDER` to exactly `minio` or `s3`. |
| `S3 bucket (S3_BUCKET) must be configured when circleup.storage.provider=s3` | `S3_BUCKET` is empty or missing. | Set `S3_BUCKET=<your-bucket-name>` and recreate `media-service`. |
| `401 UNAUTHORIZED — INVALID_TOKEN` on `/api/media/*` | Sending `CIRCLEUP_JWT_SECRET` instead of a user JWT, wrong issuer/secret, or expired token. | Log in via `POST http://localhost:8085/api/auth/login` and send the returned `accessToken` as `Authorization: Bearer <accessToken>`. |
| `401 TOKEN_REVOKED` | Missing/stale `circleup:auth:tv:<userId>` key in Redis, or password/role changed. | Log in again or refresh the session via Auth Service. |
| `503 AUTH_REVOCATION_UNAVAILABLE` | Redis is unreachable from `media-service` (fail-closed). | Verify `circleup-redis` is healthy and `REDIS_HOST`/`REDIS_PORT` match. |
| Browser console **CORS error** on presigned `PUT` or `GET` | Bucket CORS policy missing your frontend origin, method (`PUT`/`GET`/`HEAD`), or `Content-Type` header. | Update S3 CORS per Section 9. Confirm the exact scheme, host, and port (`http://localhost:5173` vs `http://127.0.0.1:5173`). |
| `403 AccessDenied` / `MediaStorageUnavailableException` on `HeadObject` or `PUT` | IAM policy missing `s3:PutObject`, `s3:GetObject`, `s3:DeleteObject`, or `s3:ListBucket` (or wrong bucket ARN / KMS key policy). | Verify the attached IAM policy matches Section 6 with the exact bucket name. |
| `Unable to load credentials from any of the providers in the chain` | In local Docker, `~/.aws` is not mounted or `AWS_SHARED_CREDENTIALS_FILE` is misconfigured; in cloud, no IAM role attached. | Check the read-only bind mount and `AWS_SHARED_CREDENTIALS_FILE` path (local), or attach an IAM role (prod). |
| `SignatureDoesNotMatch` on presigned `PUT` | Browser sent a different `Content-Type` header than the one used when generating the presigned URL, or container clock drift. | Ensure the upload `PUT` uses the exact `Content-Type` passed to `POST /api/media/upload-url`; verify system time sync (NTP). |
| `403 Request has expired` on presigned URL | URL exceeded `S3_PRESIGNED_URL_EXPIRY` / `S3_DOWNLOAD_URL_EXPIRY` (default `15m`). | Request a fresh presigned URL from `/api/media/upload-url` or `/api/media/{mediaId}/download-url`. |
| Uploaded image missing after switching providers | Objects are stored separately in MinIO vs S3. | Switch back to the original provider or migrate objects preserving exact keys (Section 2). |

---

## 15. Production Hosting Recommendations

- **Use IAM Roles, never static keys:** Attach an IAM role to your compute runtime (ECS task role, EKS IRSA, EC2 instance profile, or App Runner instance role). `DefaultCredentialsProvider` picks it up automatically with zero keys to rotate.
- **Keep buckets private & HTTPS-only:** Keep all four Block Public Access settings enabled and enforce `aws:SecureTransport: false` deny policy.
- **Restrict CORS origins:** Allow only your exact production HTTPS frontend domain(s). Remove `http://localhost:5173` and `http://127.0.0.1:5173`.
- **Short presigned URL TTLs:** Keep `S3_PRESIGNED_URL_EXPIRY` and `S3_DOWNLOAD_URL_EXPIRY` short (e.g., `5m`–`15m`).
- **Disable the MinIO profile in production:** Do not set `COMPOSE_PROFILES=minio` when deploying with `STORAGE_PROVIDER=s3` so the MinIO container is never started.
- **Enable S3 monitoring & protection:** Consider CloudTrail data events, S3 access logging, bucket versioning, and lifecycle rules for incomplete multipart uploads.
- **Secure secret management:** Store `CIRCLEUP_JWT_SECRET`, `MEDIA_DB_PASSWORD`, and Redis credentials in a secret manager (e.g., AWS Secrets Manager, SSM Parameter Store, or platform env secrets), never in Git.
- **Scheduled cleanup:** Keep `MEDIA_CLEANUP_ENABLED=true` so abandoned `PENDING` and retained `FAILED` uploads are cleaned up from both PostgreSQL and S3 automatically.
