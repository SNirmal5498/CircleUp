# CircleUp Report Service — End-to-End Feature Documentation

## Overview
- **Backend:** `services/report-service/` (`circleup-report:8090`, schema `report_service`, Flyway V1 & V2)
- **Gateway prefix:** `/api/reports` (NGINX edge IP limit `30r/m` on `POST`)
- **Member Web:** `frontend/member-web/src/features/reports/` (route `/reports`)
- **Admin Portal:** `frontend/admin-portal/src/features/reports/` (route `/reports`)

## Distributed Rate Limiting (Valkey)
- **Algorithm:** Atomic Lua sliding-window script over a Valkey sorted set (`ZREMRANGEBYSCORE`, `ZCARD`, `ZADD`, `PEXPIRE`).
- **Key format:** `circleup:report:rate:<userId>` (validated JWT `sub` UUID; configurable via `circleup.report.rate-limit.key-prefix`).
- **Defaults:** `10` requests per `1m` (`REPORT_RATE_LIMIT_ENABLED`, `REPORT_RATE_LIMIT_MAX_REQUESTS`, `REPORT_RATE_LIMIT_WINDOW`).
- **Exceeded:** HTTP `429 RATE_LIMIT_EXCEEDED`.
- **Fail-closed policy:** When Valkey is unavailable or returns null, returns HTTP `503 RATE_LIMITER_UNAVAILABLE` without exposing internal connection details.
- **Multi-instance safety:** All Report Service replicas share the same Valkey key and atomic Lua execution.

## PostgreSQL Role Isolation
- Draft least-privilege SQL plan: `docs/security/postgresql-least-privilege-plan.sql`.
- Current live roles verified on `circleup_wxgv`: `circleup_agent1..4` (`CREATEROLE=false`) and `circleup_wxgv_user` (`CREATEROLE=true`).
- Dedicated runtime roles (`circleup_media_app`, `circleup_call_app`, `circleup_report_app`) do not exist yet and require execution under `circleup_wxgv_user` outside this workspace `.env`.

## API Contract
- `POST /api/reports` — `201`, duplicate `409`, rate limit `429`, Valkey outage `503`
- `GET /api/reports/me?page=&size=` — caller paginated history (`PageResponse`)
- `GET /api/reports/{reportId}` — owner or `ROLE_ADMIN` with `moderationActions`
- `GET /api/reports?status=&targetType=&page=&size=` — `ROLE_ADMIN` moderation queue
- `POST /api/reports/{reportId}/review` — `ROLE_ADMIN` (`PENDING` → `UNDER_REVIEW`)
- `POST /api/reports/{reportId}/decision` — `ROLE_ADMIN` (`RESOLVED` | `REJECTED` + required `resolutionNote`)

## Supported Enums
- **Reasons:** `SPAM`, `HARASSMENT`, `INAPPROPRIATE_CONTENT`, `SCAM_FRAUD`, `IMPERSONATION`, `OTHER`
- **Statuses:** `PENDING`, `UNDER_REVIEW`, `RESOLVED`, `REJECTED`
- **Moderation Actions:** `START_REVIEW`, `RESOLVE`, `REJECT`

## Moderation State Transition Policy (F-02)
- `PENDING → UNDER_REVIEW` (`POST /review`, `START_REVIEW`) — allowed.
- `PENDING → RESOLVED` / `PENDING → REJECTED` (`POST /decision`, `RESOLVE`/`REJECT`) — **explicitly permitted** for direct triage of obvious reports, with required `resolutionNote` and append-only audit entry.
- `UNDER_REVIEW → RESOLVED` / `UNDER_REVIEW → REJECTED` — allowed.
- `UNDER_REVIEW → UNDER_REVIEW` — rejected (`409 Conflict`).
- Any transition from terminal states (`RESOLVED`, `REJECTED`) — rejected (`409 Conflict`).
- Terminal decisions clear `active_dedup_key` inside the same transaction so the reporter may submit a new report later if warranted.
