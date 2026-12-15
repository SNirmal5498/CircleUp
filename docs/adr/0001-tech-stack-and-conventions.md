# ADR 0001: Technology Stack, Communication Patterns, and Platform Conventions

- **Status:** Accepted (Core Stack Decisions) / Proposed (Marked Conventions Pending Team Approval)
- **Date:** 2026-12-14
- **Author:** Agent 1 (Platform, Auth, Gateway, and Integration Lead)
- **Related Documents:** [CircleUp Four-Agent, Four-Sprint Development Plan](../CircleUp_Four_Agent_Four_Sprint_Development_Plan.md)

---

## 1. Context

CircleUp is a web-first microservices platform built in parallel by four independent developers/agents across four sprints. Inspection of the repository revealed an initial `services/auth-service` skeleton configured with Spring Boot `4.2.0`, Java `21`, and `spring-boot-starter-data-mongodb`, alongside placeholder infrastructure directories (`mongodb/`, `rabbitmq/`, `redis/`). Meanwhile, the project plan defines PostgreSQL, Spring Data JPA + Hibernate, and Flyway/Liquibase as the target persistence baseline.

To unblock parallel development across all four agents without merge conflicts, drift, or premature distributed complexity, this ADR establishes the authoritative technology stack, clarifies the migration path for `auth-service`, explains the roles of REST, gRPC, and Protobuf, defines Agent 1's ownership boundaries, and publishes initial conventions (explicitly distinguishing **approved decisions** from **proposed conventions pending team approval**).

---

## 2. Approved Architecture Decisions

The following stack and platform decisions are **approved** for CircleUp:

| # | Area | Approved Decision | Notes / Implementation Context |
| :--- | :--- | :--- | :--- |
| 1 | **Backend Runtime & Framework** | **Java 21 + Spring Boot** | Target JDK is Java 21 LTS. The existing `services/auth-service/pom.xml` uses Spring Boot `4.2.0`; all services should align on a consistent Spring Boot major/minor baseline. |
| 2 | **Primary Database** | **PostgreSQL** (NOT MongoDB) | Replaces the temporary MongoDB configuration found in the initial `auth-service` skeleton. Each microservice owns its own logical database or isolated schema. |
| 3 | **ORM / Data Access** | **Spring Data JPA + Hibernate** | Standard relational persistence layer across backend services. |
| 4 | **Database Migrations** | **Flyway** | Versioned, repeatable SQL migrations owned independently by each service (no shared cross-service migrations or cross-database foreign keys). |
| 5 | **Security & Identity** | **Spring Security + JWT** | Stateless authentication at the edge and across services using signed JSON Web Tokens. |
| 6 | **Auth Service Database** | **`circleup_auth`** | Dedicated PostgreSQL database for `auth-service`. **Important:** The existing `services/auth-service` project will be **reused and migrated** from MongoDB to PostgreSQL (`circleup_auth`), not recreated from scratch. |
| 7 | **Frontend-to-Backend Communication** | **REST + JSON** | External browser clients communicate exclusively over HTTP/REST with JSON payloads through the API gateway. |
| 8 | **API Gateway** | **NGINX** | Single reverse proxy / API entry point routing external traffic to backend services and web apps. |
| 9 | **Internal Service Communication (Initial)** | **REST initially** | Synchronous service-to-service calls use REST + JSON in Sprints 1–4 unless a specific service pair justifies otherwise. |
| 10 | **Internal Service Communication (Future)** | **gRPC + Protocol Buffers (Protobuf)** | Introduced **only where justified and explicitly agreed** by the team via an updated ADR and contract. |
| 11 | **Asynchronous Messaging** | **RabbitMQ** | Event-driven, decoupled background workflows (e.g., notifications, async domain events) introduced per sprint milestones. |
| 12 | **Containerization** | **Docker + Docker Compose** | Standardized local development and integration runtime across all agents. |
| 13 | **CI/CD** | **GitHub Actions** | Automated build, test, and validation gates on feature PRs to `develop` and releases to `main`. |

### Logical Database Ownership (Baseline Alignment)

Per the development plan, each service connects **only** to its own PostgreSQL database (no shared tables, no cross-service foreign keys):

- `auth-service` → `circleup_auth` *(Approved)*
- Other domain services follow the database-per-service pattern defined in Section 11 of the development plan (`circleup_users`, `circleup_groups`, `circleup_expenses`, `circleup_events`, `circleup_rules`, `circleup_media`, `circleup_locations`, `circleup_notifications`, `circleup_reports`, `circleup_calls`) — *[PROPOSED / Plan Baseline — Confirmed per service owner]*.

---

## 3. Communication Protocols: REST, gRPC, and Protobuf in CircleUp

CircleUp distinguishes between **external API traffic**, **initial synchronous internal calls**, and **potential future high-performance internal RPC**.

### 3.1 Responsibilities of Each Technology

| Technology | Role & Responsibility in CircleUp | Scope |
| :--- | :--- | :--- |
| **REST + JSON** | Standard HTTP resource-oriented APIs (`GET`, `POST`, `PUT`, `PATCH`, `DELETE`) with JSON payloads. Used for all browser-to-gateway traffic (React frontends → NGINX → services) and all initial synchronous internal service-to-service calls. | External & Initial Internal |
| **Protocol Buffers (Protobuf)** | Language-neutral Interface Definition Language (IDL) and compact binary serialization format (`.proto` schemas). Defines strongly typed request/response messages and service interfaces when gRPC is used. | Future Internal Only (Schema/Serialization) |
| **gRPC** | High-performance RPC framework built on HTTP/2 using Protobuf contracts. Supports strongly typed service stubs, low-latency binary transport, deadlines, and streaming between backend services. | Future Internal Only (Transport/RPC) |

### 3.2 Why REST Is Used Initially

1. **Browser & NGINX compatibility:** Web frontends (`member-web`, `admin-portal`) natively consume REST + JSON without needing gRPC-Web proxies or extra client code generation.
2. **Low onboarding and debugging overhead:** REST endpoints can be inspected directly via `curl`, Postman, browser DevTools, and OpenAPI/Swagger, enabling faster Sprint 1–2 vertical slices across four parallel agents.
3. **Clear contract-first workflow:** Textual HTTP/JSON contracts in `docs/api-contracts/` are easy for all four agents to review and stub before full implementations exist.
4. **Avoids premature infrastructure complexity:** Aligns with the project rule against introducing gRPC, mTLS, or multi-tier infrastructure before core REST contracts, database boundaries, and tests are proven.

### 3.3 When gRPC + Protobuf Should Be Introduced

gRPC + Protobuf will **only** be introduced when **all** of the following conditions are met:

1. **Measured or clear architectural justification:** An internal synchronous call path exhibits high frequency, strict latency requirements, payload overhead, or streaming needs where REST/JSON becomes a demonstrated bottleneck (for example, repeated high-volume authorization/membership lookups or internal real-time coordination).
2. **Backend-to-backend scope only:** External frontend traffic continues to use REST + JSON (or WebSocket for browser real-time updates) via NGINX.
3. **Explicit team agreement:** Both the calling and owning agents agree on the `.proto` contract, versioning strategy, and error mapping, documented in a dedicated follow-up ADR before implementation begins.

---

## 4. Agent 1 Ownership Boundaries

Agent 1 serves as **Platform, Auth, Gateway, and Integration Lead**. Permanent workspace boundaries prevent merge conflicts during parallel sprint work.

### 4.1 Paths Owned Exclusively by Agent 1

- `gateway/nginx/**` — NGINX reverse proxy configuration, route mappings, and gateway container setup.
- `services/auth-service/**` — Auth Service codebase, PostgreSQL/Flyway migration from MongoDB, Spring Security, JWT issuance/validation, and Auth tests.
- `platform/devops/**` — Platform scripts, shared dev/build/health tooling, and integration helpers.
- `docs/architecture/**` — System architecture diagrams, port/routing tables, and cross-service conventions.
- `docs/adr/**` — Architecture Decision Records.
- `.github/workflows/**` — GitHub Actions CI/CD pipelines and quality gates.
- `docker-compose.yml` — Root container orchestration file (other agents submit container/port/env requirements to Agent 1).
- `.env.example` — Root environment variable template (no real secrets or credentials).
- `frontend/member-web/src/app/**` — Member Web application shell, global providers, auth context, and route registry.
- `frontend/member-web/src/shared/**` — Shared frontend API client, HTTP interceptors, and shared types.
- *(Per the development plan, Agent 1 also coordinates `frontend/admin-portal/src/app/**`, `docs/api-contracts/` indexing, and root `README.md` via PR coordination.)*

### 4.2 Boundaries Agent 1 Must Respect

Agent 1 **must NOT** directly implement or modify domain service folders owned by Agents 2, 3, or 4:
- **Agent 2:** `services/user-service/`, `services/group-service/`, and `frontend/member-web/src/features/{profile,groups,invitations}/`
- **Agent 3:** `services/expense-service/`, `services/event-service/`, `services/rule-service/`, `frontend/member-web/src/features/{expenses,events}/`, `frontend/admin-portal/src/features/rules/`
- **Agent 4:** `services/media-service/`, `services/location-service/`, `services/notification-service/`, `services/report-service/`, `services/call-service/`, `infrastructure/**`, and `frontend/{member-web,admin-portal}/src/features/{media,location,notifications,calls,reports}/`

Cross-cutting changes (routes, Compose entries, `.env.example` variables, frontend route registration) are requested by feature owners and integrated by Agent 1.

---

## 5. Service Port Conventions

> **Approval Status Notice:** Port `8081` is already configured in the existing `services/auth-service/src/main/resources/application.properties`. All other port assignments below are **[PROPOSED — Pending Team Approval]** and must be confirmed by service owners before configuring Docker Compose or NGINX routes.

### 5.1 Gateway & Frontend Ports

| Component | Port | Status | Purpose |
| :--- | :--- | :--- | :--- |
| **NGINX API Gateway** | `80` (container) / `8080` (host mapping) | **PROPOSED** | Unified external HTTP entry point for APIs and frontend routing |
| **Member Web App** (`member-web`) | `5173` (Vite dev) / `3000` (container) | **PROPOSED** | Member-facing React + TypeScript application |
| **Admin Portal** (`admin-portal`) | `5174` (Vite dev) / `3001` (container) | **PROPOSED** | Admin/moderation React + TypeScript application |

### 5.2 Backend Microservice Ports

| Service | Owner | Port | Status |
| :--- | :--- | :--- | :--- |
| `auth-service` | Agent 1 | **`8081`** | **Configured** in existing `application.properties` |
| `user-service` | Agent 2 | `8082` | **PROPOSED** |
| `group-service` | Agent 2 | `8083` | **PROPOSED** |
| `expense-service` | Agent 3 | `8084` | **PROPOSED** |
| `event-service` | Agent 3 | `8085` | **PROPOSED** |
| `rule-service` | Agent 3 | `8086` | **PROPOSED** |
| `media-service` | Agent 4 | `8087` | **PROPOSED** |
| `location-service` | Agent 4 | `8088` | **PROPOSED** |
| `notification-service` | Agent 4 | `8089` | **PROPOSED** |
| `report-service` | Agent 4 | `8090` | **PROPOSED** |
| `call-service` | Agent 4 | `8091` | **PROPOSED** |

### 5.3 Infrastructure Ports (Local Docker Compose)

| Component | Default Port | Status | Notes |
| :--- | :--- | :--- | :--- |
| **PostgreSQL** | `5432` | **PROPOSED** | Single local server hosting isolated per-service databases |
| **RabbitMQ** | `5672` (AMQP) / `15672` (Management UI) | **PROPOSED** | Asynchronous messaging broker |
| **Redis** | `6379` | **PROPOSED** | Optional cache / ephemeral state when justified |
| **MinIO** (S3-compatible) | `9000` (API) / `9001` (Console) | **PROPOSED** | Local object storage for media binaries |
| **LiveKit** | `7880` (HTTP/WS) | **PROPOSED** | Audio/video SFU for call integration |

---

## 6. Health Endpoint Conventions

> **Approval Status Notice:** Existing `auth-service` exposes `management.endpoints.web.exposure.include=health,info`. The standardized health path structure and response expectations below are **[PROPOSED — Pending Team Approval]**.

1. **Spring Boot Actuator Baseline (PROPOSED):**
   - Every Java/Spring Boot service enables `spring-boot-starter-actuator` and exposes `/actuator/health` and `/actuator/info`.
   - Docker Compose `healthcheck` directives and CI readiness checks poll `http://<service>:<port>/actuator/health` (expecting HTTP `200` and `"status": "UP"`).
   - Detailed health components (`management.endpoint.health.show-details=when_authorized` or `never` externally) should **not** leak internal DB credentials or host details to unauthenticated callers through NGINX.
2. **Gateway Health Endpoint (PROPOSED):**
   - NGINX exposes a lightweight `GET /health` returning `200 OK` so Compose and CI can verify the gateway independently of downstream services.
3. **Public Service Health Route Convention (PROPOSED):**
   - If services expose a domain-prefixed health check or if NGINX routes health probes for verification, follow `GET /api/<domain>/health` (e.g., `GET /api/auth/health`) or keep `/actuator/health` internal to the Docker network and expose only safe status summaries publicly. *(Team to confirm whether `/api/<domain>/health` is required alongside `/actuator/health`.)*

---

## 7. Proposed JWT Claims and API Error Response Conventions

> **IMPORTANT — PROPOSED CONVENTIONS ONLY:**  
> The specifications in Sections 7.1 and 7.2 are **proposed conventions** drafted by Agent 1 for team review. They are **NOT** finalized API contracts. Service owners and consuming agents must review and approve them in `docs/api-contracts/` before dependent implementation begins.

### 7.1 Proposed JWT Claims Convention *(PROPOSED — Pending Team Approval)*

**Token Architecture (PROPOSED):**
- **Access Token:** Short-lived signed JWT (e.g., `15` minutes TTL) sent in the HTTP header `Authorization: Bearer <access-token>`.
- **Refresh Token:** Longer-lived token (e.g., `7` days TTL) handled exclusively by `auth-service` for obtaining new access tokens and supporting revocation/rotation.
- **Signing Algorithm:** Asymmetric (`RS256` with public key/JWKS verification) or symmetric (`HS256` with shared secret via env vars for early MVP) — *exact algorithm to be finalized with the team before Sprint 2 Auth implementation*.

**Proposed Access Token Payload Claims:**

```json
{
  "iss": "circleup-auth-service",
  "sub": "550e8400-e29b-41d4-a716-446655440000",
  "email": "member@example.com",
  "roles": ["ROLE_USER"],
  "tokenType": "ACCESS",
  "iat": 1765700000,
  "exp": 1765700900,
  "jti": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d"
}
```

| Claim | Type | Proposed Meaning |
| :--- | :--- | :--- |
| `iss` | String | Token issuer identifier (`circleup-auth-service`) |
| `sub` | String (UUID) | Authoritative CircleUp User/Account ID generated by `auth-service` |
| `email` | String | Authenticated primary email (convenience claim; mutable profile attributes remain owned by `user-service`) |
| `roles` | String[] | Platform-level roles (proposed baseline: `ROLE_USER`, `ROLE_ADMIN`; group-level roles remain owned by `group-service`) |
| `tokenType` | String | Distinguishes `ACCESS` vs. `REFRESH` tokens so refresh tokens cannot be used as bearer access tokens |
| `iat` / `exp` | Number (Epoch sec) | Issued-at and expiration timestamps |
| `jti` | String (UUID) | Unique token identifier for audit/revocation tracking |

### 7.2 Proposed API Error Response Convention *(PROPOSED — Pending Team Approval)*

All backend services and gateway error handlers should return a consistent JSON error structure (aligned with RFC 7807 / Spring ProblemDetail-style semantics or a unified CircleUp error envelope) so the React frontend and other services can parse failures uniformly.

**Proposed Error JSON Envelope:**

```json
{
  "timestamp": "2026-12-14T12:00:00Z",
  "status": 400,
  "error": "Bad Request",
  "code": "VALIDATION_ERROR",
  "message": "Request validation failed.",
  "path": "/api/auth/register",
  "details": [
    {
      "field": "email",
      "message": "must be a well-formed email address"
    }
  ],
  "correlationId": "req-7f9c2a1b"
}
```

| Field | Required | Proposed Semantics |
| :--- | :--- | :--- |
| `timestamp` | Yes | ISO-8601 UTC timestamp when the error occurred |
| `status` | Yes | Standard HTTP status code (`400`, `401`, `403`, `404`, `409`, `422`, `500`, `503`) |
| `error` | Yes | Standard HTTP reason phrase |
| `code` | Yes | Stable machine-readable application error code (e.g., `INVALID_CREDENTIALS`, `TOKEN_EXPIRED`, `FORBIDDEN`, `RESOURCE_NOT_FOUND`, `CONFLICT`, `VALIDATION_ERROR`) |
| `message` | Yes | Safe, human-readable summary suitable for logs/UI (never expose stack traces, SQL errors, or secrets) |
| `path` | Yes | Request URI path |
| `details` | Optional | Array of field-level validation errors (`field`, `message`) for `400`/`422` responses |
| `correlationId` | Optional | Request trace/correlation ID propagated from NGINX (`X-Request-Id`) for cross-service debugging |

---

## 8. Consequences and Next Steps

1. **Migration of Existing `auth-service`:** Because MongoDB is replaced by PostgreSQL, `services/auth-service` will keep its existing Maven wrapper, package structure, and application entrypoint, and migrate its dependencies and properties from `spring-boot-starter-data-mongodb` to PostgreSQL (`postgresql` JDBC driver), `spring-boot-starter-data-jpa`, and `flyway-core` targeting `circleup_auth`.
2. **Team Review Required Before Contracts Lock:** Agents 2, 3, and 4 should review and approve the **proposed** service ports (Section 5), health route policy (Section 6), JWT claims (Section 7.1), and error response envelope (Section 7.2) before implementing cross-service integrations.
3. **Follow-up ADRs:** Any future proposal to introduce gRPC + Protobuf between specific services, change token signing strategies, or add caching tiers (Redis) must be recorded in a new ADR before changing the shared baseline.
