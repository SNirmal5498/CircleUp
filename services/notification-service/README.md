# CircleUp Notification Service

Standalone Phase 1 Spring Boot `4.2.0` (Java 21) microservice providing authenticated in-app notifications, per-user notification preferences, and idempotent internal notification creation.

## Port & Database
- Internal HTTP port: `8092`
- PostgreSQL database: `circleup_wxgv`
- Isolated schema: `notification_service`
- Migrations: Flyway `V1__create_notification_tables.sql` (`notifications`, `notification_preferences`)
- Hibernate mode: `ddl-auto=validate`

## External REST API (`/api/notifications`)
All endpoints require a valid HS256 `ACCESS` JWT verified against Valkey (`<prefix>:tv:<userId>`). Caller identity is derived strictly from the JWT `sub` claim.

- `GET /api/notifications?unreadOnly=false&page=0&size=20` — paginated list of caller's notifications
- `GET /api/notifications/unread-count` — caller's unread notification count
- `PATCH /api/notifications/{id}/read` — mark one owned notification as read (`404` if missing or owned by another user)
- `POST /api/notifications/read-all` — mark all unread notifications for the caller as read
- `GET /api/notifications/preferences` — get caller's preferences (returns defaults if not yet saved)
- `PUT /api/notifications/preferences` — update caller's notification preferences

## Internal Creation
`NotificationService#createNotification(CreateNotificationCommand)` provides validated, preference-aware, `dedup_key`-idempotent creation. No unauthenticated public creation endpoint is exposed.

## Running Tests
```powershell
..\media-service\mvnw.cmd -f pom.xml test
```
Tests run against an isolated in-memory H2 database in PostgreSQL compatibility mode with Flyway enabled and mocked Valkey stores.

## Phase 2 Dependencies
- Provision `notification_service` schema and apply Flyway V1
- Add `circleup-notification` to root `docker-compose.yml`
- Add `/api/notifications` route to NGINX Gateway
- Add CI build/test job
- Integrate event producers (gRPC+mTLS or RabbitMQ) and Member Web UI
