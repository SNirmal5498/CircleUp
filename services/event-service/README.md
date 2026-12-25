# CircleUp Event Service

Independent Spring Boot microservice (`port 8085`, PostgreSQL schema `event_service`) responsible for group event scheduling, embedded event/RSVP business rules, RSVP management, and concurrency-safe attendee capacity enforcement.

---

## 1. Core Capabilities

1. **Event CRUD & Cancellation:** Create, list by group, inspect, update, and cancel group events (`SCHEDULED`, `CANCELLED`).
2. **Embedded Event & RSVP Rules:**
   - Start time must be in the future; optional `endTime` must be after `startTime`; optional `rsvpDeadline` must be before `startTime`.
   - Cancelled events cannot be updated, re-cancelled, or RSVPed to.
   - RSVPs cannot be submitted after `startTime` or `rsvpDeadline`.
   - `maxAttendees` capacity is enforced atomically using a pessimistic write lock (`SELECT ... FOR UPDATE` on `event_service.events`), and event updates cannot lower `maxAttendees` below confirmed `GOING` RSVPs.
3. **Security & Authorization:**
   - Stateless HS256 JWT validation matching Auth Service (`CIRCLEUP_JWT_SECRET`, `iss`, `tokenType == "ACCESS"`, UUID `sub`, `roles`, `ver`).
   - Mandatory fail-closed Redis token-version validation (`circleup:auth:tv:<userId>`), returning `503` if Redis is unavailable and `401 TOKEN_REVOKED` if missing/disabled/mismatched.
   - Group Service membership check (`GET /api/groups/{groupId}`) forwarding the caller's Bearer token; only active group members can read/create/RSVP to events, and only the event creator or a group `OWNER` can update or cancel an event.

---

## 2. REST API Endpoints

All `/api/events/**` endpoints require `Authorization: Bearer <accessToken>` and active group membership.

| Method | Path | Description | Success Status |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/events` | Create a new group event | `201 Created` |
| `GET` | `/api/events/group/{groupId}` | List group events ordered by `startTime` | `200 OK` |
| `GET` | `/api/events/{eventId}` | Get event details | `200 OK` |
| `PUT` | `/api/events/{eventId}` | Update event (creator or group `OWNER`) | `200 OK` |
| `DELETE` | `/api/events/{eventId}` | Cancel event (creator or group `OWNER`) | `200 OK` |
| `POST` | `/api/events/{eventId}/rsvps` | Submit or update RSVP (`GOING`, `MAYBE`, `NOT_GOING`) | `200 OK` |
| `GET` | `/api/events/{eventId}/rsvps` | List all RSVPs for an event | `200 OK` |
| `GET` | `/api/events/{eventId}/rsvps/me` | Get caller's RSVP for an event | `200 OK` |

---

## 3. Running & Testing Locally

### Automated Tests (H2 PostgreSQL Mode + Flyway + Embedded Redis)
```powershell
cd services/event-service
.\mvnw.cmd test
```

### Run Service Against PostgreSQL & Redis
Required environment variables: `DB_HOST`, `DB_PORT`, `DB_NAME`, `EXPENSE_DB_USERNAME` (or `EVENT_DB_USERNAME`), `EXPENSE_DB_PASSWORD` (or `EVENT_DB_PASSWORD`), `CIRCLEUP_JWT_SECRET`, `REDIS_HOST`, `REDIS_PORT`, `GROUP_SERVICE_URL`.

```powershell
cd services/event-service
.\mvnw.cmd spring-boot:run
```

Verify health: `GET http://localhost:8085/actuator/health` → `{"groups":["liveness","readiness"],"status":"UP"}`.

### Docker Build
```powershell
cd services/event-service
docker build -t circleup-event-service:1.0 .
```
