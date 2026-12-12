# CircleUp — Master Project Plan

**Document purpose:** This is the shared source of truth for the CircleUp team and for the AI assistants helping each member. It defines the MVP scope, service ownership, development phases, integration checkpoints, testing expectations, and rules that keep independently developed repositories compatible.

**Audience:** All four team members, the project coordinator, and every AI assistant used for CircleUp development.

**Status:** Working master plan. Items explicitly marked **Decision required** must be agreed by the team and recorded in the shared API/architecture documents before affected implementation begins.

---

## 1. How to use this document

1. Every member must read this document and their own member workplan before writing code.
2. This document defines shared project-wide rules. A member workplan defines that member's detailed tasks and deliverables.
3. If a member workplan appears to conflict with this document, stop and raise the conflict with the project coordinator. Do not silently choose one interpretation.
4. Do not invent or independently change shared API contracts, identifier formats, JWT claims, database ownership, or service responsibilities.
5. Update the shared documents when the team formally approves an architecture or contract change.

The AI assistant should help the member complete the assigned phase, explain commands, review code, write tests, and identify risks. It must not expand the member's scope or make cross-service design decisions without team agreement.

## 2. Product overview

CircleUp is a group-first social networking platform. Its initial release (MVP) focuses on users, groups, shared expenses, and events, supported by a dedicated authentication service.

### 2.1 MVP capabilities

- User registration and authentication.
- User profiles and user-related information.
- Group creation and management, including group membership.
- Shared expense recording and expense-related group workflows.
- Event creation and event-related group workflows.
- Secure communication between the frontend, gateway, and backend services.

The exact feature list and acceptance criteria for each capability must be captured in the relevant member workplan and API contract before implementation.

### 2.2 Agreed technology direction

| Area | Technology |
|---|---|
| Frontend | React + TypeScript |
| Backend | Java 21 + Spring Boot + Maven |
| API gateway | Apache APISIX |
| Authentication/security | Spring Security, JWT, BCrypt password hashing |
| Database | MongoDB Atlas for shared development; local development options may be used where agreed |
| Messaging | RabbitMQ, introduced only for agreed asynchronous workflows |
| Real-time communication | WebSocket where required by an approved feature |
| Calls | WebRTC + LiveKit, deferred beyond the core MVP unless the team changes scope |
| Cache | Redis, introduced when a concrete use case is approved |
| Containers | Docker and Docker Compose |
| CI | GitHub Actions |
| Quality/security/observability | SonarQube, Trivy, Prometheus, Grafana, OpenTelemetry as the project needs and setup permits |

Use the technologies that are relevant to the current phase. Do not add infrastructure or dependencies merely because they appear in this list.

## 3. Repository and ownership model

### 3.1 Repository layout

Keep the existing `CircleUp` repository as the **central project, documentation, and integration repository**. Each independently deployable backend service has its own repository.

| Repository | Owner | Responsibility |
|---|---|---|
| `CircleUp` | Project coordinator / team | Master documentation, API contracts, integration environment, shared Docker Compose configuration, gateway configuration, and integration test orchestration |
| `circleup-auth-service` | Member 1 | Authentication and token-related functionality |
| `circleup-user-service` | Member 2 | User profile and user-related functionality |
| `circleup-group-service` | Member 2 | Group and group-membership functionality |
| `circleup-expense-service` | Member 3 | Shared expense functionality |
| `circleup-event-service` | Member 4 | Event functionality |

Member 2 owns two service repositories. Each service remains an independently buildable and testable application even when the same person owns both.

### 3.2 Suggested central repository structure

```text
CircleUp/
├── docs/
│   ├── architecture/
│   ├── api-contracts/
│   ├── database-design/
│   ├── development-guide/
│   └── team-workplans/
│       ├── CIRCLEUP_MASTER_PROJECT_PLAN.md
│       ├── MEMBER_1_AUTH_WORKPLAN.md
│       ├── MEMBER_2_USER_GROUP_WORKPLAN.md
│       ├── MEMBER_3_EXPENSE_WORKPLAN.md
│       └── MEMBER_4_EVENT_WORKPLAN.md
├── integration/
│   ├── docker-compose.yml
│   ├── apisix/
│   ├── tests/
│   └── scripts/
└── README.md
```

The integration folder may be introduced incrementally. Do not move or delete existing working files until their contents are safely committed and the team has agreed on the repository transition.

### 3.3 Important meaning of “merge” in this project

Because services live in separate repositories, service code is **not** merged into the central `CircleUp` repository.

- Each member merges their feature pull requests into the `develop` branch of their own service repository.
- The central integration repository then uses the selected versions/commits of all service repositories to run the combined system.
- Shared API contracts, integration configuration, and integration test scripts are maintained in the central `CircleUp` repository.

Separate repositories prevent ordinary source-code changes in one service from directly overwriting another service's files. They do **not** automatically prevent runtime integration errors. Shared contracts and regular integration tests are what control those risks.

## 4. Member responsibilities and service boundaries

### Member 1 — Auth Service

Owns registration credentials, password hashing, login, token creation and validation support, refresh/logout flows where included in the approved scope, and authentication-specific security logic.

Does not own user profile data or group, expense, or event business data. Auth should expose a stable identity reference so other services can identify the authenticated user.

### Member 2 — User Service and Group Service

**User Service** owns user profile and user-related information. It must not store or manage authentication secrets that belong to Auth Service.

**Group Service** owns group records, membership, and group-level roles/permissions as agreed in the group contract. It must not directly read or write another service's database.

Member 2 must keep the two services independently buildable, testable, configurable, and deployable.

### Member 3 — Expense Service

Owns expense records and expense-specific rules, such as participants, splits, contributions, balances, and expense history as defined by approved requirements. It references users and groups through agreed identifiers and contracts; it does not own their records.

### Member 4 — Event Service

Owns event records and event-specific workflows, such as event details, creator references, group association, and participation/RSVP data as defined by approved requirements. It references users and groups through agreed identifiers and contracts; it does not own their records.

### Shared ownership

No individual member may unilaterally change a shared contract. The project coordinator coordinates cross-service decisions, but affected service owners must review and approve changes to their contracts.

## 5. Non-negotiable architecture and collaboration rules

1. **One service owns its data.** A service may access its own database only. Other services must use that service's API or an explicitly approved asynchronous event contract.
2. **No shared database collections.** Do not let one service query or update another service's MongoDB collections directly.
3. **Use stable references.** Cross-service records store agreed user/group identifiers, not copied private database documents.
4. **Agree before coding.** Identifier format, API paths, request/response schemas, error format, authentication claims, and service ports are shared decisions.
5. **Version APIs.** Use the agreed versioned API convention (planned convention: `/api/v1/...`) unless the team records a different decision.
6. **Keep services independently runnable.** Each service must build and run without requiring the entire CircleUp system.
7. **Use configuration, not hard-coded secrets.** Never commit passwords, tokens, private keys, live connection strings, or personal `.env` files. Commit safe examples such as `.env.example` only.
8. **Do not bypass security for convenience.** Local test configuration may use controlled test credentials, but do not commit insecure production defaults.
9. **Document contract changes.** Update the OpenAPI/API contract and notify affected service owners before merging a breaking change.
10. **Keep changes focused.** A pull request should implement a reviewable piece of work and include tests and a clear description.

### 5.1 Shared decisions to record before dependent implementation

Create and maintain these decisions in `docs/api-contracts/` and `docs/architecture/`:

| Decision | Required agreement |
|---|---|
| Identifier format | Exact format and serialization for user, group, expense, and event IDs |
| JWT contract | Issuer, subject meaning, claim names, expiry expectations, and token validation approach |
| API response format | Success response structure and pagination convention, if needed |
| Error format | Common error fields, validation error representation, and HTTP status conventions |
| Service addresses/ports | Local ports and service discovery/base URL configuration |
| Database names/access | Separate database or namespace per service and least-privilege credentials |
| Inter-service communication | Which flows use synchronous REST and which, if any, use RabbitMQ |
| Contract ownership | Who approves changes to each endpoint/event schema |

These details are not guessed in this master plan. Mark each decision approved only after the team records the actual agreed value.

## 6. Phase-based development roadmap

Every member works on the same project phase at the same time, but performs their assigned tasks independently in their own service repository. The coordinator runs a combined integration checkpoint at the end of each phase.

### Phase 0 — Team alignment and contract baseline

**Goal:** Remove important design ambiguity before service implementation depends on it.

**All members:**
- Read the master plan and their role/workplan.
- Review the service boundaries and dependencies.
- Agree on identifiers, JWT claims, API conventions, response/error formats, ports, database ownership, and communication patterns.
- Review the initial API contracts for endpoints that the MVP requires.
- Confirm repository access, branch strategy, and local build instructions.

**Coordinator:**
- Maintain the central architecture and API contract documents.
- Record decisions, owners, and unresolved questions.
- Ensure all affected service owners approve contracts they depend on.

**Exit criteria:** The shared baseline decisions are documented; each member can explain their service boundary and dependencies; no unresolved contract question blocks Phase 1.

### Phase 1 — Repository and service foundation

**Goal:** Each service can be independently built, tested, started, and health-checked.

**Each service owner:**
- Prepare the Spring Boot project using Java 21 and Maven (select a Spring Boot version compatible with Java 21 and keep it consistent across services where practical).
- Establish a clear package structure (configuration, controller, DTO, model/document, repository, service, security, exception, and tests as needed).
- Configure application name, port, profiles, and environment-based configuration.
- Add a health endpoint using Actuator.
- Add a Dockerfile and safe `.env.example`/configuration documentation when required by the agreed setup.
- Add basic unit/build checks and a GitHub Actions workflow.
- Write a README with prerequisites, build/test/run commands, configuration variables, and service scope.

**Coordinator:**
- Prepare the central integration layout and an initial Compose file or documented local startup process.
- Add gateway route placeholders only after service ports and paths are agreed.
- Record the exact service repository commit being integrated.

**Exit criteria:** Every service builds successfully, tests pass, starts independently, reports healthy status, and has no committed secrets. The integration environment can start the available service skeletons or clearly records any external dependency that is not yet configured.

### Phase 2 — Data models and persistence

**Goal:** Each service has validated data models and working persistence isolated to its own database.

**Each service owner:**
- Implement only the collections/documents owned by that service.
- Add input validation and sensible database indexes where required.
- Configure the service's own MongoDB database/credentials through environment variables.
- Add repository tests and tests for persistence behavior.
- Document collection names, important fields, relationships by identifier, and constraints.

**Coordinator and affected owners:**
- Review cross-service identifier use against the approved contract.
- Check that no service directly accesses another service's collections.
- Verify the combined development environment can connect to the configured databases without sharing application credentials unnecessarily.

**Exit criteria:** Models match the approved designs, persistence tests pass, each service accesses only its own data, and data-contract changes are documented and approved.

### Phase 3 — Core service features and APIs

**Goal:** Each service implements its own MVP behavior behind documented APIs.

**Member 1:** Implement the agreed registration, login, password handling, token, and other in-scope authentication endpoints.

**Member 2:** Implement user profile APIs and group/group-membership APIs according to the agreed user and group contracts.

**Member 3:** Implement expense creation, retrieval, updates, participants/splits/contributions, and other approved expense workflows.

**Member 4:** Implement event creation, retrieval, updates, group association, participation/RSVP, and other approved event workflows.

**All members:**
- Use DTOs rather than exposing persistence documents directly.
- Add request validation and consistent error handling.
- Add service-layer business logic and unit tests.
- Publish/update OpenAPI specifications or the team's agreed API documentation.
- Add endpoint-level tests and verify HTTP status codes and response shapes.

**Exit criteria:** Each service's documented local API works independently; automated tests cover normal and important failure paths; the implementation matches the approved contract.

### Phase 4 — Cross-service integration and authorization

**Goal:** The MVP services work together without violating service ownership.

**All members:**
- Implement only the cross-service calls and event handling assigned in approved contracts.
- Validate authentication using the shared JWT contract.
- Check authorization using the correct service-owned rules and data.
- Handle dependency failures, missing referenced IDs, invalid responses, timeouts, and unavailable services appropriately.

**Coordinator:**
- Configure APISIX routes to the agreed service endpoints.
- Assemble the integration environment using pinned service versions/commits.
- Add integration tests for the main cross-service user journeys.
- Introduce RabbitMQ only for the asynchronous flows that the team has explicitly designed and documented.

**Exit criteria:** The agreed end-to-end flows work through the integration environment; services use APIs/events rather than another service's database; authentication and authorization behave consistently.

### Phase 5 — System testing, reliability, and security hardening

**Goal:** Find and fix defects before packaging the MVP.

**All members:**
- Fix bugs in their own services and add regression tests.
- Test invalid input, missing records, permission failures, duplicate requests where relevant, and dependency failures.
- Review logging and ensure secrets and sensitive credentials are not logged.
- Resolve security findings and dependency/build issues that affect the service.

**Coordinator:**
- Run the full test suite against the integrated versions.
- Check logs, gateway behavior, configuration, and service health.
- Record defects, affected commit/version, reproduction steps, owner, and verification result.

**Exit criteria:** Critical and high-priority defects agreed for the MVP are resolved or formally accepted as known limitations; regression tests pass; the team signs off on the release candidate.

### Phase 6 — Packaging, demonstration, and MVP release

**Goal:** Deliver a repeatable, documented working MVP.

**All members:**
- Confirm Docker/build instructions, environment variable documentation, tests, and service READMEs.
- Verify clean startup from the documented steps.
- Prepare a short explanation/demo of the service's features and design.

**Coordinator:**
- Pin the approved service versions/commits.
- Verify gateway, infrastructure, and frontend-to-backend configuration.
- Maintain the final system setup guide and known limitations.
- Tag or record the release candidate and final integrated baseline.

**Exit criteria:** A fresh setup following the documentation can run the MVP; core demo journeys pass; all service versions and configuration are recorded; the team approves the release.

### Deferred scope after the MVP

Advanced services such as Rule, Media, Location, Notification, Report, and Call/Signaling are not allowed to delay the core MVP. Their requirements, ownership, contracts, and phases will be approved after the MVP baseline is stable. Any provisional allocation discussed by the team must be confirmed in a later plan before implementation.

## 7. Required integration cycle at the end of EVERY phase

This is the central operating rule of CircleUp. Do not wait until all phases are finished to integrate.

<pre>
Members build the phase independently
              |
              v
Run local build + unit tests
              |
              v
Open Pull Requests in each service repository
              |
              v
Review contracts, code, tests, and CI results
              |
              v
Merge approved PRs into each service's develop branch
              |
              v
Record the exact service commits in the central integration repo
              |
              v
Start the combined integration environment
              |
              v
Run phase integration + regression tests
              |
        +-----+-----+
        |           |
      PASS         FAIL
        |           |
        v           v
Approve phase   Record/reproduce defect
and tag stable       |
baseline             v
        |        Identify owning service or
        |        shared contract/configuration
        |               |
        |               v
        |        Fix on a focused branch + add test
        |               |
        |               v
        |        Review, merge, and rerun tests
        |               |
        |        +------ repeat until pass ------+
        v
Start next phase only after phase approval
</pre>

### 7.1 Detailed integration procedure

1. **Phase completion declaration:** Each member reports the tasks completed, tests run, open issues, and the service commit intended for integration.
2. **Pull request review:** The member opens a PR into their own repository's `develop` branch. The PR includes its phase number, summary, test evidence, API/schema changes, configuration changes, and known limitations.
3. **Automated checks:** Build and service-level tests must pass before merge. Reviewers check for secrets, accidental scope changes, breaking contract changes, and missing tests.
4. **Merge per repository:** Approved code is merged into that service repository's `develop` branch. Do not copy service source code into the central repository.
5. **Pin the integration set:** Record the exact commit SHA for each service in a central integration manifest or phase report. This ensures the test result can be reproduced.
6. **Deploy together:** Start the combined services and required infrastructure using the central integration setup.
7. **Test the phase:** Run the phase's service integration tests, API contract tests, and relevant end-to-end journeys. Run regression tests for previously approved phases too.
8. **Triage failures:** Capture the failing test, request/response or relevant logs (with secrets removed), reproduction steps, affected service commits, and whether the failure is new or pre-existing.
9. **Fix at the source:** The owning member makes the fix in their service repository on a focused bugfix branch. If the issue is a shared contract, affected owners agree on the change before implementation.
10. **Retest:** Merge the fix after review, update the pinned commit, and rerun the failed test plus relevant regression tests.
11. **Approve and record:** When all required tests pass, the coordinator records the phase as integrated, records the tested commit SHAs, and marks the phase gate approved.
12. **Continue:** Members start the next phase from the approved baseline.

### 7.2 What to do when a phase fails

- Do not hide, skip, or mark the failing integration test as passed.
- Do not let every member make speculative changes at the same time.
- First reproduce the defect against the recorded integration commit set.
- Compare the failing behavior with the last known passing phase baseline.
- Identify whether it is a service-local bug, a changed API/schema contract, an environment/configuration issue, or a genuine cross-service behavior issue.
- Assign one owner for the fix. Involve other owners only when their contract or code is affected.
- Add a regression test that fails before the fix and passes after it.
- Rerun the affected tests and the regression suite before approving the phase.

The phase gate is not a reason to stop all useful work. Members may continue isolated work that does not depend on the failed or unapproved behavior only when the coordinator explicitly marks it safe. Do not build later-phase features on top of an unstable contract or failing integration baseline.

## 8. Testing strategy

Testing is performed continuously, not only at the end.

| Test level | Who runs it | When | What it checks |
|---|---|---|---|
| Unit tests | Each service owner | Every feature/PR | Business logic and validation in isolation |
| Repository/persistence tests | Each service owner | Phase 2 onward | Database mapping and repository behavior |
| API tests | Each service owner | Phase 3 onward | Endpoint status, request validation, and response contract |
| Contract tests | Affected owners + coordinator | On contract changes and phase gates | Producer/consumer agreement on paths, fields, types, and errors |
| Integration tests | Coordinator with service owners | Every phase gate | Real interaction between selected services and infrastructure |
| End-to-end tests | Coordinator/team | Phase 4 onward and release | Critical user journeys through the gateway/system |
| Regression tests | All affected owners | Every fix and phase gate | Previously working behavior remains working |

Tests must be repeatable. Record the command or workflow used, environment assumptions, and result. Do not place real secrets in test reports, logs, screenshots, or commits.

## 9. Git and pull request workflow

Use this branch pattern in every service repository:

- `main`: stable/release-ready code.
- `develop`: shared integration branch for that service.
- `feature/phase-N-short-description`: feature work for a phase.
- `bugfix/phase-N-short-description`: focused defect fixes.

Suggested workflow:

1. Update local `develop` from origin.
2. Create a feature or bugfix branch from `develop`.
3. Make one logical change at a time.
4. Run formatting/build/tests locally.
5. Commit with a meaningful message.
6. Push the branch and open a PR into that repository's `develop`.
7. Resolve review comments and wait for required checks.
8. Merge only after approval and passing checks.

Do not push unfinished work directly to `main`. Do not force-push shared branches. Do not commit `.env`, credentials, generated secrets, build output, or IDE-specific personal files.

Suggested commit style:

```text
feat(auth): add registration endpoint
feat(group): add group membership API
fix(expense): validate split totals
test(event): add RSVP service tests
```

Use the team's chosen commit convention consistently; correct the example's scope to the service being changed.

## 10. Phase reporting template

At the end of each phase, every member sends the coordinator a report in this format:

```text
Member:
Service/repository:
Phase:
Feature branch / PR:
Merged develop commit SHA:
Tasks completed:
API or data-contract changes:
Tests executed and results:
Configuration/infrastructure changes:
Known issues or limitations:
Dependencies/blockers:
Ready for integration: Yes / No
```

The coordinator maintains a central phase integration report:

```text
Phase:
Date tested:
Auth service commit SHA:
User service commit SHA:
Group service commit SHA:
Expense service commit SHA:
Event service commit SHA:
Integration environment/config version:
Tests executed:
Passed tests:
Failed tests:
Defects and owners:
Fix commit SHAs:
Retest result:
Phase status: Approved / Blocked
Approved by:
```

## 11. Definition of done

A task is complete only when:

- The implementation matches the agreed requirement and contract.
- Relevant tests are added and passing.
- The service builds and runs as documented.
- No secret or unrelated generated file is committed.
- API, schema, and configuration documentation is updated where necessary.
- The PR has been reviewed and merged into the correct service repository branch.

A phase is complete only when:

- All members' required phase deliverables are merged into their service repositories.
- CI and service-level tests pass for the integrated commits.
- The combined integration environment runs for the phase scope.
- Required contract, integration, and regression tests pass.
- Known failures are fixed or explicitly accepted by the team as out-of-scope limitations; critical blockers cannot be waived silently.
- The integration commit set and test results are recorded centrally.
- The coordinator and affected service owners approve the phase gate.

The project is ready for final MVP release only when the Phase 6 exit criteria are met and the team approves the release candidate.

## 12. Instructions for every AI assistant

Every AI assistant working on CircleUp must follow these rules:

1. Read this master plan and the member's individual workplan before proposing implementation changes.
2. Confirm which member, service, repository, and phase the task belongs to. Do not assume ownership.
3. Work only in the assigned service repository unless the user explicitly asks for a change in the central integration/documentation repository.
4. Do not edit another member's service or silently change a shared contract.
5. Before implementing a cross-service dependency, check the approved API contract. If it is missing or ambiguous, flag it for team agreement and use a clearly identified mock/stub only for isolated development.
6. Do not invent endpoint paths, field names, identifier formats, JWT claims, database names, or environment variable values. Read the approved project documents or ask the coordinator to resolve missing decisions.
7. Explain commands for the member's operating system and project setup. Do not claim a command succeeded unless its output confirms success.
8. Add or update tests with implementation changes. Prefer small, reviewable changes.
9. Keep secrets out of source control and responses. Never ask a member to paste live passwords, tokens, or private keys into chat.
10. At the end of a task, report changed files, behavior added, tests run and results, any contract impact, and the next task in the current phase.
11. Do not declare a phase complete. The team's integration gate and coordinator approval determine phase completion.
12. Do not start unrelated advanced services or features before the MVP scope and its phase gates are approved.

## 13. Project coordinator's control checklist

Before a phase starts:
- [ ] Previous phase gate is approved, or isolated work is explicitly authorized.
- [ ] Phase requirements and each member's deliverables are clear.
- [ ] Required API/data contracts are reviewed and versioned.
- [ ] Dependencies and owners are known.

At the phase integration gate:
- [ ] Each member has submitted a phase report and PR links.
- [ ] Required PRs are merged into the correct service `develop` branches.
- [ ] Service commit SHAs are recorded centrally.
- [ ] CI and service-level tests pass.
- [ ] Combined environment starts successfully.
- [ ] Contract, integration, and regression tests pass.
- [ ] Defects have owners, reproduction steps, and regression tests.
- [ ] Retests pass and phase status is recorded.
- [ ] The next phase is authorized.

---

## 14. Initial decisions register

Use this table as a live register. Fill in the agreed values; do not treat an empty cell as permission for an AI to guess.

| Decision | Agreed value | Owner | Status |
|---|---|---|---|
| User/group/expense/event ID format | To be agreed | All affected service owners | Decision required |
| JWT issuer, subject, and claims | To be agreed | Member 1 + all service owners | Decision required |
| Common success response structure | To be agreed | All service owners | Decision required |
| Common error response structure | To be agreed | All service owners | Decision required |
| Local service ports and base URLs | To be agreed | Coordinator + service owners | Decision required |
| Per-service MongoDB database names and credentials | To be agreed | Each service owner + coordinator | Decision required |
| REST vs RabbitMQ boundaries | To be agreed | Affected service owners | Decision required |
| API contract format and storage location | Proposed: versioned OpenAPI files in `CircleUp/docs/api-contracts/` | Coordinator + all service owners | Decision required |
| Integration environment startup command | To be agreed | Coordinator | Decision required |
| Phase approval authority | Proposed: coordinator plus affected service owners | Team | Decision required |

**End of master plan.** Individual member workplans must now expand the phase tasks for their assigned services while preserving the shared rules and phase gates above.
