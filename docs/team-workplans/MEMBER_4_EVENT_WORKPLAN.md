# CircleUp — Member 4 Event Service Workplan

**Owner:** Member 4  
**Service:** Event Service  
**Target repository:** `circleup-event-service`  
**Shared source of truth:** `docs/team-workplans/CIRCLEUP_MASTER_PROJECT_PLAN.md`  
**Status:** Working plan. Event requirements and cross-service contracts must be approved before dependent implementation begins.

---

## 1. Purpose and how to use this plan

This document gives Member 4 and their AI assistant a phase-by-phase plan for designing, building, testing, integrating, and delivering the CircleUp Event Service.

Always use this workplan together with the CircleUp Master Project Plan. The master plan defines the product scope, service boundaries, repository rules, shared technology direction, integration cycle, and phase approval process. This workplan expands Member 4's responsibilities within those rules.

If this workplan conflicts with the master plan or an approved API, database, or architecture contract, stop and ask the project coordinator to resolve the conflict. Do not silently choose an interpretation, invent a shared contract, or change another service's responsibility.

**Important:** Member 4 owns one independently buildable service in one dedicated repository. Event Service must remain runnable and testable without requiring every other CircleUp service to be running; use approved mocks or test fixtures for isolated development.

## 2. CircleUp and the Event Service mission

CircleUp is a group-first social networking platform. Its MVP includes users, groups, shared expenses, and events, supported by a dedicated Auth Service.

The Event Service owns event records and event-specific workflows. It allows authorized users to create and manage events, associate events with groups when approved, and manage attendee participation or RSVP information according to the agreed requirements.

The exact MVP workflows must be confirmed in Phase 0. Do not assume that every possible event feature, reminder, calendar sync, map/location feature, chat, ticketing, payment, or notification integration is part of the MVP.

### 2.1 Member 4 owns

- Event records and their lifecycle, according to approved MVP requirements.
- Event creator/organizer references using the canonical user IDs approved by the team.
- Event-to-group association, if required by the approved product and API contracts.
- Event details such as title, description, start/end date-time, venue/location text, visibility, and status only to the extent approved for the MVP.
- Attendee/participant records and RSVP responses, if included in the approved scope.
- Event-specific validation, business rules, and authorization checks.
- Event capacity and attendance rules only if these are approved requirements.
- Event APIs, database collections, tests, API documentation, configuration, CI, and service deployment readiness.
- Event history/audit metadata required by the approved scope.

### 2.2 Member 4 does not own

- Passwords, login credentials, password hashes, access-token issuance, refresh-token sessions, or authentication account data (Auth Service owns these).
- User profiles or canonical user identity creation (User Service owns profiles; Auth/central contracts determine identity creation).
- Group records, group membership, or group-level roles/permissions (Group Service owns these).
- Expense records, split calculations, contributions, balances, or settlements (Expense Service owns these).
- Notification delivery, email/SMS/push provider integration, media storage, maps/geocoding, calendar synchronization, ticketing, or payment processing unless the team explicitly assigns and approves those features.
- APISIX gateway configuration or the central integration environment (coordinator owns these, with service-owner input).
- Another service's repository, database, or MongoDB collections.

### 2.3 Service boundaries and data ownership

1. Event Service accesses only its own MongoDB database and collections.
2. It stores canonical `userId` and, when applicable, `groupId` references as approved; it does not own full user profiles or group records.
3. It must never read or update User Service or Group Service MongoDB collections directly.
4. It uses Auth-issued identity through the shared JWT/security contract and applies event-specific authorization using Event-owned records and approved Group Service information where required.
5. User display details or group details must be retrieved only through approved APIs/contracts when genuinely needed. Do not copy entire foreign service documents into Event records.
6. It must not trust a client-supplied creator/organizer ID as proof of identity. Use the authenticated principal from the approved security context.
7. Expense Service integration is optional and must not be introduced unless an approved MVP requirement defines a concrete relationship between events and expenses.

## 3. Repository ownership and development rules

The master plan assigns Member 4 this dedicated repository:

| Repository | Purpose | Owner |
|---|---|---|
| `circleup-event-service` | Event records, event lifecycle, group association, and approved RSVP/participation workflows | Member 4 |

Keep Event Service independent from the other Spring Boot applications. Do not place its source code in the central `CircleUp` repository or in another member's repository.

### 3.1 Suggested repository contents

```text
circleup-event-service/
├── src/
│   ├── main/java/com/circleup/event/
│   │   ├── config/
│   │   ├── controller/
│   │   ├── dto/
│   │   ├── model/
│   │   ├── repository/
│   │   ├── service/
│   │   ├── security/
│   │   └── exception/
│   ├── main/resources/
│   │   └── application.properties
│   └── test/java/com/circleup/event/
├── .github/workflows/
├── .gitignore
├── Dockerfile                 # when required by the agreed setup
├── mvnw / mvnw.cmd
├── pom.xml
└── README.md
```

Adapt package names to the generated project where necessary, but keep controller, DTO, business-service, persistence, security, and exception responsibilities separated.

### 3.2 Branch rules

Inside `circleup-event-service`, use:

- `main`: stable/release-ready code.
- `develop`: shared integration branch for Event Service.
- `feature/phase-N-short-description`: phase feature work.
- `bugfix/phase-N-short-description`: focused defect fixes.

Create feature/bugfix branches from the latest `develop`. Open PRs into this repository's `develop`. Do not push unfinished work directly to `main`, and do not force-push shared branches.

### 3.3 How Member 4 reports and merges work

- Open Event Service PRs only in `circleup-event-service`.
- Run this repository's build and tests independently before requesting review.
- Do not copy Event Service source code into the central `CircleUp` repository.
- Send the coordinator the merged Event Service commit SHA for each phase.
- The coordinator pins that SHA with the Auth, User, Group, and Expense service SHAs in the central integration record.
- A successful merge into Event `develop` does not alone approve the combined CircleUp phase; the combined integration tests must pass.

## 4. Technology and implementation standards

Follow the technology direction in the master plan:

| Area | CircleUp direction for Event |
|---|---|
| Language | Java 21 |
| Backend | Spring Boot |
| Build | Maven |
| API style | REST; planned `/api/v1` prefix pending team confirmation |
| Database | MongoDB Atlas for shared development; controlled local/test options as agreed |
| Validation | Jakarta Bean Validation / Spring Validation |
| Security | Spring Security and JWT validation using the shared Auth contract |
| Health checks | Spring Boot Actuator |
| Packaging | Docker when required by the phase/integration setup |
| CI | GitHub Actions |

Select a Spring Boot version compatible with Java 21 and keep it consistent across services where practical. Use only dependencies needed for the current phase. Do not introduce RabbitMQ, Redis, WebSocket, mapping libraries, calendar integrations, or other infrastructure without an approved requirement.

### 4.1 Service port and configuration

The final local port and base URL are **Decision required** in Phase 0. Do not assume a port or add it to gateway/integration configuration before the coordinator records the agreed value.

Use environment-based configuration for the Event database URI, JWT validation settings, and any approved User/Group service base URLs. Spring Boot does not automatically load a `.env` file merely because it exists. Use OS environment variables locally or the team-approved configuration mechanism; Docker Compose must explicitly pass required variables into containers.

Never commit `.env`, credentials, tokens, private keys, live database URIs, or personal secret files. Commit safe `.env.example` placeholders only.

### 4.2 Date, time, and timezone standards

Event scheduling must be unambiguous across devices and timezones. These rules require team agreement before implementation:

- Decide whether event start/end values are stored as UTC instants, offset-aware values, or another documented representation. Prefer a representation that preserves the actual instant.
- Decide whether the event also stores an IANA timezone identifier (for example, a region-based timezone) so the intended local event time can be displayed correctly.
- Define whether an event must have an end time, whether end must be after start, and how all-day events are represented if they are needed.
- Define how recurring events and daylight-saving transitions are handled; defer recurrence unless it is explicitly approved for the MVP.
- Validate date-time values on the server and use one consistent API serialization format.
- Do not silently treat a client-local date-time as UTC. The API contract must make the timezone/offset expectations explicit.

The workplan does not choose the final date-time schema or timezone policy. Those are Phase 0 decisions to record centrally.

### 4.3 Database isolation

- Event Service must use its own database and least-privilege credentials.
- Exact database name, collection names, field definitions, and indexes are **Decision required** and must be recorded in the central database-design documents.
- Use a controlled test database or approved test containers/test setup. Never run destructive tests against shared development data.
- Do not store authentication secrets, full user profiles, group documents, or expense documents in Event collections.

---

## 5. Phase 0 — Team alignment and Event contract baseline

**Goal:** Agree on event behavior, date/time semantics, permissions, attendance rules, and dependencies before implementation depends on them.

### Member 4 tasks

1. Read the CircleUp Master Project Plan and this workplan.
2. Confirm access to `circleup-event-service` and the branch strategy with the coordinator.
3. Review MVP event use cases with the team. Separate essential event creation/management from optional features such as recurring schedules, reminders, calendar sync, maps, media attachments, ticketing, polls, and external invitations.
4. Agree on the canonical `userId` and `groupId` formats with Members 1 and 2. Do not invent or independently generate competing identifiers.
5. Agree whether all MVP events must belong to a group, may be personal, or support both. Confirm visibility and access implications.
6. Agree who may create an event, who may edit/cancel it, and whether permissions differ between a personal event and a group event.
7. Agree how the authenticated user is identified from the shared JWT contract. Do not accept a client-provided creator/organizer ID as proof of identity.
8. Agree whether attendees are limited to Group Service members, may include invited non-members, or are handled by another approved rule.
9. Agree whether RSVP/participation is in MVP scope and, if so, the supported response states (for example, attending, maybe, declined) and valid transitions.
10. Agree whether attendance is open, invitation-only, approval-based, or limited to the creator's group, if those concepts are required.
11. Agree whether events have a capacity limit, waitlist, attendance check-in, or participant limit. Defer these unless they are explicit MVP requirements.
12. Agree event lifecycle states and valid transitions (for example, draft, published, cancelled, completed only if needed).
13. Agree the policy for editing or cancelling an event after people have responded. Decide what happens to existing RSVPs and whether changes need an audit record.
14. Define event date-time semantics: required start/end, UTC/offset representation, timezone identifier, all-day behavior, and daylight-saving expectations.
15. Agree required/optional event fields, input length limits, venue/location text scope, visibility, and data privacy rules.
16. Review User and Group APIs/contracts with Members 1, 2, and the coordinator. Identify the minimum information Event needs and how it will obtain it without direct database access.
17. Coordinate with Member 3 only if an event-expense relationship is a confirmed MVP use case. Otherwise keep Expense Service out of Event's runtime dependencies.
18. Agree API prefix, request/response format, error format, pagination/filtering rules, service port, database name, collection names, and environment variable names.
19. Record approved decisions and unresolved questions in the central `CircleUp/docs/api-contracts/`, `docs/architecture/`, and `docs/database-design/` documents.

### 5.1 Decisions that must be recorded

| Decision | Questions to resolve | Affected owners |
|---|---|---|
| Event scope | Group-only, personal, or both? Which workflows are required for MVP? | Member 4, coordinator |
| Identity and IDs | Canonical `userId` and `groupId` formats and their source | Members 1, 2, 4 |
| Group validation | Must the group exist? Must the creator/attendees be group members? Which API verifies this? | Members 2 and 4 |
| Event permissions | Who may create, read, update, cancel, or delete? Are actions limited to creator/group roles? | Members 2 and 4, coordinator |
| Attendee model | Are attendees group members only? Can non-members be invited? | Members 2 and 4 |
| RSVP model | Is RSVP in MVP? Which states and transitions are supported? | Member 4, coordinator |
| Capacity/waitlist | Is capacity required? What happens when full? Is waitlisting in scope? | Member 4, coordinator |
| Event lifecycle | Status values, publish/cancel/complete behavior, and edit restrictions | Member 4, coordinator |
| Date/time model | Start/end requirements, UTC/offset format, IANA timezone, all-day and DST rules | Member 4, coordinator |
| Event visibility | Public/private/group-only and what each means, if needed | Member 4, coordinator |
| User/Group dependency | Which API calls are necessary to validate references or retrieve minimal display data? | Members 2 and 4 |
| Expense link | Is any event-expense association required in the MVP? | Members 3 and 4, coordinator |
| API conventions | Paths, response/error shapes, pagination and status codes | All affected owners |
| Service setup | Port, base URL, DB name, collections, configuration names | Member 4, coordinator |

### 5.2 Candidate API capabilities for contract review — not approved endpoints

These capabilities are design prompts only. They are not final routes, HTTP methods, request fields, response fields, or permission rules. Implement only the capabilities and contracts approved centrally.

| Candidate capability | Questions to resolve |
|---|---|
| Create an event | Is it personal or group-linked? Which fields are mandatory? Who is the creator? |
| Retrieve an event | Who may view it? Which fields are visible to attendees/non-members? |
| List events | By group, attendee, creator, date range, or status? What pagination/filtering is needed? |
| Update event details | Which fields are editable, by whom, and before/after publication? |
| Cancel/delete an event | Is cancellation preferred to deletion? What happens to existing RSVPs? |
| RSVP/respond | Which responses are allowed? Can a user change or withdraw a response? |
| List attendees/RSVPs | Who may view the attendee list and which attendee details are exposed? |
| Validate capacity | Is a capacity limit required? How are concurrent responses handled? |

Proposed route names should be added only after the team approves the central OpenAPI/API contract. Do not implement this table as an API specification.

### Phase 0 deliverables and exit checklist

- MVP Event use cases and explicit exclusions recorded.
- Event ownership, permissions, visibility, and lifecycle rules documented.
- RSVP/attendee scope and state transitions approved or explicitly deferred.
- Date-time, timezone, all-day, and end-time rules approved.
- Group association and membership validation approach agreed.
- Canonical user/group identifiers and required User/Group dependencies approved.
- Expense dependency either approved with a contract or explicitly excluded.
- Database ownership and API/error/configuration conventions recorded.

- [ ] Member 4 can explain exactly what Event owns and does not own.
- [ ] Event creator identity comes from the approved authenticated principal.
- [ ] User and Group data is not duplicated or accessed by direct database reads.
- [ ] Event permissions, visibility, lifecycle, and RSVP rules are agreed.
- [ ] Date-time and timezone behavior is unambiguous in the API contract.
- [ ] Members 2 and 3 have reviewed any User/Group/Expense dependencies that affect them.
- [ ] No unresolved contract question blocks Phase 1.

---

## 6. Phase 1 — Event repository and service foundation

**Goal:** Event Service builds, tests, starts, and reports healthy status independently.

### Member 4 tasks

1. Create or initialize the dedicated `circleup-event-service` repository.
2. Prepare a Spring Boot Maven application compatible with Java 21.
3. Establish the package layout described in Section 3.1, adapting it to the generated application.
4. Set the application name and the service port approved in Phase 0.
5. Add only required dependencies, typically Spring Web, Validation, Spring Data MongoDB, and Actuator for this stage. Add Spring Security/JWT validation according to the approved Auth integration contract.
6. Configure environment-based application properties and a distinct Event Service MongoDB connection placeholder.
7. Add an Actuator health endpoint and verify Event starts without User, Group, Auth, Expense, or the full CircleUp system running.
8. Add application context/build tests.
9. Add a GitHub Actions workflow that runs the Maven build and tests for pull requests.
10. Add a README explaining service ownership, prerequisites, Java/Maven commands, configuration variable names, health endpoint, and API-documentation location.
11. Add/verify `.gitignore` for `.env`, build output, IDE files, logs, and generated files.
12. Add a Dockerfile when required by the agreed Phase 1 integration setup, while keeping local execution working.
13. Confirm the repository contains no credentials, tokens, or live database connection strings.

### Useful commands (Windows PowerShell)

Run these from the Event repository root. Use the actual Maven Wrapper name present in the repository.

```powershell
.\mvnw.cmd test
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run
```

Do not claim a command passed unless its output confirms success.

### Phase 1 deliverables and exit checklist

- Dedicated Event repository created and initial code pushed.
- Service compiles and tests pass locally and in CI.
- Service starts independently and its health endpoint responds successfully.
- README and safe configuration example are present.
- No credentials or `.env` files are committed.
- Integration record includes the Event repository commit SHA.

- [ ] Maven tests pass.
- [ ] `clean verify` passes.
- [ ] Application starts without the whole CircleUp system.
- [ ] Health endpoint responds successfully.
- [ ] CI build passes on the PR.
- [ ] Configuration and README are understandable to another team member.

---

## 7. Phase 2 — Event data model and persistence

**Goal:** Implement Event-owned data models and verify persistence in the Event database only.

### 7.1 Candidate data model — subject to Phase 0 approval

The following are design prompts, not a final schema. Match the central database design after the team approves it.

**Event — possible fields:**
- Event document ID and canonical `eventId` representation, if distinct from MongoDB's internal ID.
- Canonical creator/organizer `userId`.
- Optional `groupId` when group association is approved.
- Title and description with agreed validation/length limits.
- Start/end date-time and optional IANA timezone identifier using the approved representation.
- Venue/location text only if required; coordinates/maps are deferred unless approved.
- Visibility and event lifecycle status using approved enumerations.
- Capacity only if the MVP requires it.
- Created/updated timestamps and any required audit/version metadata.

**Event participation/RSVP — only if approved for MVP:**
- Event reference and canonical attendee `userId`.
- Approved RSVP response/status and response timestamps.
- Optional invitation/decision metadata only if invitation workflows are approved.
- Constraints/indexes needed to prevent duplicate active responses for the same event/user pair.

Do not store full user profiles, group documents, authentication credentials, payment information, or Expense records in Event collections.

### Member 4 tasks

1. Confirm collection names, required fields, data types, indexes, and constraints with the central database design before implementation.
2. Implement Spring Data MongoDB document classes and repositories for approved Event collections only.
3. Use only the agreed ID representation and date-time serialization.
4. Add indexes for approved lookup patterns, such as group, creator, start time, status, or RSVP uniqueness, only when supported by expected queries.
5. Add server-side validation for required fields, date-time ordering, permitted status values, and approved capacity/RSVP constraints.
6. Configure Event's own MongoDB database and least-privilege credentials using environment variables.
7. Verify database connectivity from Event Service using the agreed development environment. Do not run destructive tests against shared data.
8. Add repository/persistence tests using a controlled test database or approved test setup.
9. Document collection ownership, important fields, date-time semantics, indexes, and constraints.

### Phase 2 deliverables and exit checklist

- Approved Event MongoDB models and repositories.
- Database connection confirmed in the intended development environment.
- Persistence tests for save, lookup, update, uniqueness, and invalid cases.
- Database design documentation updated.
- Evidence that Event accesses only its own database/collections.

- [ ] Models match the approved database design.
- [ ] User/group references use the approved ID formats.
- [ ] Date-time values serialize and persist consistently.
- [ ] Event/RSVP indexes and uniqueness rules work as specified.
- [ ] Persistence tests pass.
- [ ] Database connection works without hard-coded credentials.
- [ ] No cross-service collection access exists.
- [ ] Integrated phase tests pass with the recorded service commit set.

---

## 8. Phase 3 — Core Event business logic and APIs

**Goal:** Implement the approved Event API contract with business logic, authorization, and meaningful automated tests.

### 8.1 Event creation and retrieval

When approved for the MVP:

- Validate event title, description, dates, and other required fields at the API boundary.
- Derive creator/organizer identity from the authenticated principal, not an arbitrary client-supplied ID.
- Validate a referenced group through the approved Group Service contract when required. Do not query Group Service's database.
- Apply the approved default visibility and initial lifecycle status.
- Return only fields the caller is allowed to see.
- Implement list filters and pagination only as approved; avoid unbounded result sets.

### 8.2 Event updates and cancellation

- Define which fields can be changed and by which event/group roles.
- Enforce lifecycle restrictions on the server, not only in the frontend.
- Implement cancellation or deletion exactly as agreed; preserve historical information if the contract requires it.
- Define how a cancellation or significant update affects existing RSVP responses.
- Add audit metadata only to the extent approved.

### 8.3 RSVP and attendee workflows — only if approved

- Validate the authenticated attendee identity and event visibility/eligibility.
- Implement only the approved response states and transitions.
- Prevent duplicate RSVP records for the same event/user according to the agreed idempotency rule.
- Enforce capacity limits and waitlist behavior only if explicitly approved.
- Define whether a user can withdraw or change a response and what happens after event cancellation.
- Restrict attendee-list visibility according to the approved privacy rules.

### 8.4 Date-time and scheduling behavior

- Parse and validate date-time input according to the published contract.
- Reject invalid ranges such as an end instant that is not after the start instant when an end is required.
- Preserve the intended instant and timezone display context according to the approved model.
- Cover daylight-saving boundary cases if the selected timezone behavior makes them relevant.
- Do not implement reminders, scheduled jobs, recurring events, or calendar integrations unless approved as separate features.

### 8.5 Code responsibilities

- **Controller:** HTTP mapping, endpoint-level authentication/authorization declarations, request/response DTO handling, and status codes.
- **DTO:** Validated request types and safe response shapes; do not expose MongoDB documents.
- **Service:** Event business rules, lifecycle, permissions, RSVP rules, and scheduling validation.
- **Repository:** Event-owned persistence only.
- **Security/config:** JWT validation and authenticated-principal mapping according to the shared contract.
- **Client/integration component:** Calls only approved User/Group APIs when necessary, with timeouts and safe error handling.
- **Exception:** Maps domain/validation/dependency failures to the agreed common error response format.

### 8.6 API and implementation standards

- Every implemented endpoint must exist in the approved central API contract.
- Use request/response DTOs; never return persistence documents directly.
- Validate all client input on the server.
- Use the shared API version prefix, response structure, error structure, and status-code conventions.
- Use the agreed pagination/filtering format for list endpoints.
- Keep business logic in service classes rather than controllers.
- Use canonical IDs and never trust arbitrary client-provided identity values.
- Do not introduce User, Group, or Expense database access.
- Document every approved API in OpenAPI or the team's chosen format.

### Minimum API/business tests (adapt to approved scope)

- An authorized user can create a valid event.
- Missing/invalid authentication is rejected.
- Invalid group references follow the approved error contract.
- A user cannot view or modify an event outside their approved permissions.
- A non-organizer cannot perform organizer-only actions unless an approved group role permits it.
- Invalid date-time ranges are rejected.
- Date-time serialization preserves the intended event instant/timezone behavior.
- Every approved RSVP state and transition behaves correctly.
- Duplicate RSVP requests follow the agreed conflict/idempotency rule.
- Capacity behavior is correct if capacity is in scope.
- Cancellation/update effects on RSVP are correct if those workflows are in scope.
- No API response exposes internal persistence fields or unapproved user/group profile information.

### Phase 3 deliverables and exit checklist

- Approved Event APIs implemented and documented.
- Event business rules, date-time validation, and RSVP logic (if approved) covered by tests.
- Authorization and validation work on the backend.
- CI and local builds pass.
- Event runs independently and uses only approved cross-service contracts.

- [ ] Every implemented route exists in the central API contract.
- [ ] Event creator identity comes from the authenticated principal.
- [ ] Event/group permissions are enforced server-side.
- [ ] Date-time and timezone behavior matches the contract.
- [ ] RSVP/attendee rules match approved scope, if implemented.
- [ ] DTOs are used; database documents are not exposed.
- [ ] User/Group data is accessed only through approved APIs/contracts.
- [ ] API, business, and security tests pass.
- [ ] The Event commit passes the Phase 3 integration gate.

---

## 9. Phase 4 — Cross-service integration and authorization

**Goal:** Ensure Event Service works with Auth, User, and Group through approved contracts, without sharing databases.

### Member 4 tasks

1. Coordinate with Member 1 to verify Event accepts Auth-issued JWTs using the agreed issuer, subject, claims, and signature-validation approach.
2. Confirm Event extracts the canonical authenticated `userId` consistently and does not trust identity values submitted by the client.
3. Coordinate with Member 2 to verify group existence, membership, and role checks use the approved Group Service API/contract where required.
4. Coordinate with Member 2 on any User Service lookups required for approved display fields; do not introduce lookups when stable IDs are sufficient.
5. Implement approved service-to-service calls with configured base URLs, connection/read timeouts, safe error handling, and tests.
6. Provide Event API documentation and test fixtures/mocks so other members and the coordinator can integrate before Event is fully implemented.
7. Coordinate with Member 3 only if an approved event-expense use case exists. Otherwise keep Expense Service out of Event's runtime dependency graph.
8. Test behavior for missing/invalid references, unavailable dependencies, timeouts, malformed dependency responses, and unauthorized requests.
9. Support the coordinator's APISIX/gateway integration checks; gateway ownership remains with the coordinator.
10. Add/support contract tests and end-to-end tests for agreed event journeys.

### Integration scenarios (exact paths depend on approved contracts)

- An authenticated user creates an event and the creator identity matches the Auth-issued user identity.
- A group-linked event references a valid group according to the approved Group Service validation approach.
- Only authorized users can view, update, or cancel events.
- An attendee can create or change an RSVP according to the approved eligibility rules, if RSVP is in scope.
- User and group references are consistent across Event, User, and Group services.
- Invalid/missing user or group references are handled using the common error contract.
- An unavailable User or Group dependency produces the approved controlled failure behavior; Event does not fabricate successful validation.
- Other services can rely on the published Event API contract without accessing Event's database.
- Gateway routing and Authorization-header handling work in the central integration environment.
- If event-expense association was approved, the related workflow uses published contracts and is covered by integration tests.

### Phase 4 deliverables and exit checklist

- Event JWT validation verified against the shared contract.
- Required User/Group dependency behavior integrated and tested.
- Event API documentation and mocks/fixtures are available to affected teams.
- Gateway routing verified with the coordinator.
- Contract, integration, and relevant end-to-end tests pass.
- No direct cross-service database access exists.

- [ ] Auth identity is consumed according to the shared JWT contract.
- [ ] Group existence/membership/role validation uses the approved approach.
- [ ] User profile information is fetched only when required and through approved APIs.
- [ ] Dependency timeout/failure behavior is tested.
- [ ] Event exposes a stable, documented contract for any downstream consumer.
- [ ] Expense integration is included only if approved.
- [ ] Phase integration and regression tests pass.

---

## 10. Phase 5 — Reliability, security, and regression hardening

**Goal:** Make Event Service robust, secure, and predictable before the MVP release candidate.

### Member 4 tasks

1. Review Event service boundaries and verify it accesses only its own database/collections.
2. Test malformed requests, invalid event details, missing events/groups, duplicate requests, and invalid lifecycle transitions.
3. Review authorization for creators/organizers, group roles, attendees, and other viewers according to approved visibility rules.
4. Test event date/time edge cases, including invalid ranges, timezone offsets, all-day representation, and daylight-saving boundaries where relevant to the approved design.
5. Verify RSVP uniqueness, state transitions, withdrawal/change behavior, and capacity handling if applicable.
6. Verify update/cancellation effects on existing attendee responses follow the approved rules.
7. Test unavailable User/Group dependencies, timeouts, invalid responses, and retry behavior where retries are approved.
8. Ensure logs do not expose JWTs, database credentials, private event details, attendee lists, or sensitive request payloads.
9. Add regression tests for every Event defect fixed.
10. Review dependency, build, and security/static-analysis results available to the project; fix or report findings.
11. Verify Actuator/operational endpoints do not expose secrets or sensitive configuration.
12. Check for duplicate/concurrent RSVP or capacity updates that could violate approved constraints; implement concurrency/version controls only as required by the approved design.
13. Document accepted limitations, scheduling assumptions, and required environment variables.
14. Confirm Event still starts and passes its own tests independently after integration fixes.

### Phase 5 deliverables and exit checklist

- Event regression and security tests passing.
- Date/time and attendee behavior tested against approved rules.
- No known critical Event blocker left unresolved without explicit team acceptance.
- Security, dependency, and reliability findings documented.
- Safe logging and configuration reviewed.
- Known limitations and scheduling behavior documented.

- [ ] No secrets or sensitive attendee/event information appear in logs.
- [ ] Unauthorized event access and modification are rejected.
- [ ] Date-time values preserve approved instant/timezone semantics.
- [ ] RSVP/capacity/lifecycle behavior matches approved rules, if implemented.
- [ ] Dependency failures do not create silent or inconsistent data.
- [ ] Regression tests pass against the integrated baseline.

---

## 11. Phase 6 — Packaging, demo, and MVP release

**Goal:** Deliver a repeatable Event Service that can be started and demonstrated as part of CircleUp.

### Member 4 tasks

1. Verify Event Service builds from a clean checkout using the documented commands.
2. Verify the Docker image builds and starts when Docker packaging is included in the release setup.
3. Verify required environment variables are documented with safe placeholder examples.
4. Confirm health checks, logs, and failure messages are useful and do not expose secrets or private information.
5. Give the coordinator the repository URL, final release tag/commit SHA, port, health endpoint, required configuration names, API documentation location, and any required User/Group base URL settings.
6. Prepare a short demonstration of the approved event workflow, such as creating an event, retrieving/listing it, and updating or cancelling it according to the MVP rules.
7. Demonstrate the approved RSVP/attendee workflow if it is included in the MVP.
8. Demonstrate the approved group membership/role restrictions and event visibility behavior.
9. Explain the date-time/timezone behavior and any intentionally deferred scheduling features.
10. List known limitations and intentionally deferred features (for example, recurring events, reminders, calendar sync, maps, or notification delivery if not included).
11. Do not merge directly to `main` or declare the service released until the team approves the integrated release candidate.

### Phase 6 deliverables and exit checklist

- Clean build and documented startup verified.
- Docker/package readiness confirmed as required.
- Final Event API and database documentation complete.
- Scheduling assumptions, demo steps, and known limitations supplied.
- Final tested Event commit/tag recorded in central release notes.

- [ ] Fresh checkout builds and passes tests.
- [ ] Event starts using documented configuration.
- [ ] Health check passes.
- [ ] Event demo works in the integrated MVP environment.
- [ ] Date-time/timezone behavior is documented and demonstrated.
- [ ] Final commit/tag and configuration requirements are recorded centrally.
- [ ] Team approves the integrated MVP release candidate.

---

## 12. Required build → merge → integrate → test → fix cycle

Member 4 must follow the master plan's integration cycle at the end of **every phase**. Do not wait until Event Service or the entire MVP is finished.

1. Complete only the Event tasks assigned to the current phase.
2. Run the Event Maven build and relevant automated tests locally.
3. Review API, database, identity, date-time, RSVP, authorization, and dependency contracts; identify proposed changes before merging.
4. Open a focused PR into `develop` in `circleup-event-service`.
5. Include the phase number, summary, API/schema/scheduling/configuration changes, tests and results, known limitations, and cross-service impact.
6. Wait for review and passing CI; merge only after approval.
7. Send the coordinator the merged Event commit SHA and phase report.
8. The coordinator pins the Event SHA with the other service SHAs in the central integration record.
9. Run the combined phase integration and regression tests against the recorded commit set.
10. If a test fails, reproduce it against the pinned commits. Identify whether the cause is in Event, another service, a shared contract, or the environment/configuration.
11. Fix Event-owned defects on a focused `bugfix/*` branch and add a regression test. For shared contract or scheduling-rule changes, obtain agreement from affected owners first.
12. Open the fix PR, merge after review, update the pinned commit, and rerun the failed test plus relevant regression tests.
13. Continue to the next phase only when the coordinator records the phase gate as approved, or explicitly authorizes safe isolated work that does not depend on the failing behavior.

A merged Event PR does not by itself mean the overall CircleUp phase is approved. Approval happens only after the combined system passes the required phase tests.

### 12.1 Member 4 phase report template

Submit this report at every phase gate:

```text
Member: 4
Service: Event Service
Repository:
Phase:
Feature branch / PR links:
Merged develop commit SHA:
Tasks completed:
Endpoints added/changed:
Data model/database changes:
Date-time/timezone/scheduling changes:
RSVP/attendee/capacity/lifecycle changes:
JWT/identity/authorization contract impact:
User/Group/Expense dependency changes:
Tests executed and results:
CI result:
Configuration/infrastructure changes:
Known issues or limitations:
Dependencies/blockers:
Ready for integration: Yes / No
```

---

## 13. AI assistant instructions for Member 4

Copy the following prompt into the AI assistant conversation used for Event Service development, together with the CircleUp Master Project Plan and this workplan.

```text
You are helping Member 4 develop the CircleUp Event Service.

Before proposing code changes:
1. Read CIRCLEUP_MASTER_PROJECT_PLAN.md and MEMBER_4_EVENT_WORKPLAN.md.
2. Confirm the current phase and exact task.
3. Work only in the circleup-event-service repository unless the project coordinator explicitly assigns a central documentation/integration task.
4. Check the approved userId, groupId, JWT, Event API, database, event lifecycle, RSVP, visibility, date-time/timezone, authorization, and error contracts before using shared field names, paths, claims, roles, statuses, date formats, ports, collection names, or configuration variables.

Project constraints:
- Event Service owns event records and event-specific behavior only.
- It does not own passwords, authentication accounts, user profiles, group records, expense records, or notification delivery.
- Access only Event's own MongoDB database and collections. Never query or update Auth, User, Group, or Expense database collections directly.
- Use canonical userId/groupId values exactly as approved. Do not invent another ID format.
- Derive the acting user's identity from the approved authenticated principal. Do not trust a client-supplied creator/organizer ID as proof of identity.
- Do not independently change API paths, request/response fields, error formats, JWT claims, access rules, event lifecycle, RSVP states, visibility, date-time serialization, timezone policy, database names, or service ports.
- If a required decision is missing, explain the ambiguity and ask Member 4 to obtain a team decision. Use clearly labelled mocks only for isolated development; never present mock behavior as an approved contract.
- Use Java 21, Spring Boot, Maven, Spring Web, Validation, Spring Data MongoDB, Actuator, and Spring Security/JWT as appropriate to the approved design.
- Treat date-time values carefully. Follow the approved representation and timezone semantics; never silently interpret a local date-time as UTC. Do not invent a recurrence or daylight-saving policy.
- Implement RSVP, capacity, waitlist, invitation, reminders, calendar sync, maps, notification delivery, or event-expense integration only when explicitly approved for the MVP.
- Never hard-code or request live secrets. Never commit .env files, database passwords, tokens, signing keys, or live database URIs.
- Do not expose persistence documents, private user/group details, attendee lists beyond approved visibility, internal exception data, or secrets through APIs or logs.
- Add or update automated tests with every meaningful behavior change, especially for authorization, date-time boundaries, RSVP transitions, and duplicate/concurrent requests.
- Make small, reviewable changes. Explain commands for Windows PowerShell when relevant.

Working method:
- Help complete the current phase before suggesting later-phase or optional features.
- Explain the purpose of important files and code changes.
- Do not claim code, tests, builds, database connections, or deployments succeeded unless actual command output confirms it.
- Do not declare a CircleUp phase complete. The coordinator approves the phase only after the combined integration tests pass.
- At the end of each task, report changed files, behavior, tests and results, scheduling/contract impact, remaining issues, and the next task in the current phase.

When the user shares an error, inspect the exact error and relevant code/configuration first. Reproduce or isolate the cause, make the smallest safe fix in the Event repository, and add a regression test where practical. Do not randomly change multiple services or shared contracts.
```

---

## 14. Member 4's first actions

Complete these in order. Do not jump to endpoint implementation before the Phase 0 contracts are agreed.

- [ ] Read the CircleUp Master Project Plan and this workplan.
- [ ] Confirm the dedicated `circleup-event-service` repository and access.
- [ ] Review the exact MVP event workflows and explicit exclusions with the coordinator.
- [ ] Agree on canonical user/group IDs with Members 1 and 2.
- [ ] Agree event creation, visibility, organizer permissions, group membership rules, and lifecycle.
- [ ] Agree whether RSVP, capacity, waitlist, or invitations are required for the MVP.
- [ ] Agree date-time representation, timezone, all-day, and end-time rules.
- [ ] Review required User/Group API contracts with Member 2 and the JWT contract with Member 1.
- [ ] Agree with Member 3 whether any event-expense association is required; otherwise keep the services independent.
- [ ] Record approved API/database/scheduling decisions in the central `CircleUp` repository.
- [ ] Begin Phase 1 repository foundation only after the target repository and configuration decisions are confirmed.

**Important:** Do not assume recurring events, reminders, notification delivery, calendar sync, maps/geolocation, ticketing, payments, waitlists, or event-expense integration are part of the MVP. Do not treat candidate APIs or model fields in this workplan as approved contracts. Confirm them in the central project documents first.

**End of Member 4 workplan.**
