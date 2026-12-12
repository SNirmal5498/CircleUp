# CircleUp — Member 2 User and Group Services Workplan

**Owner:** Member 2  
**Services:** User Service and Group Service  
**Target repositories:** `circleup-user-service` and `circleup-group-service`  
**Shared source of truth:** `docs/team-workplans/CIRCLEUP_MASTER_PROJECT_PLAN.md`  
**Status:** Working plan. Shared identity, API, authorization, and data contracts must be approved before dependent implementation begins.

---

## 1. Purpose and how to use this plan

This document gives Member 2 and their AI assistant a complete phase-by-phase plan for designing, building, testing, integrating, and delivering the CircleUp User Service and Group Service.

This workplan must always be used together with the CircleUp Master Project Plan. The master plan controls project-wide architecture, repository rules, service boundaries, phase gates, and integration procedures. This document expands Member 2's responsibilities within those rules.

If this document appears to conflict with the master plan or an approved API/architecture contract, stop and ask the project coordinator to resolve the conflict. Do not silently choose a design, invent a shared contract, or change another service's responsibility.

**Important:** Member 2 owns two services, but they are two independent applications in two separate repositories. They must each be buildable, testable, configurable, deployable, and integratable on their own.

## 2. CircleUp and Member 2's mission

CircleUp is a group-first social networking platform. Its MVP includes user profiles, groups and group membership, shared expenses, and events, supported by a dedicated Auth Service.

Member 2 develops the two services that manage user-facing profile information and group collaboration:

- **User Service:** owns user profile and user-related information. It does not own passwords, login credentials, or token issuance.
- **Group Service:** owns groups, group membership, and group-level roles/permissions according to the approved requirements. It does not own user profiles or authentication credentials.

The Expense and Event services will refer to users and groups using the agreed IDs and APIs/contracts. They must not read User or Group MongoDB collections directly.

### 2.1 Member 2 owns

**User Service**
- User profile records and profile-related business rules approved for the MVP.
- Profile creation/update/read behavior as defined by the approved registration and profile lifecycle contract.
- Validation of profile fields and safe handling of user-visible profile information.
- User-specific API documentation, tests, configuration, and deployment readiness.

**Group Service**
- Group records and group-level settings approved for the MVP.
- Group membership records and membership lifecycle.
- Group-level roles and permissions, such as owner/admin/member, only as agreed in the group contract.
- Rules for creating, viewing, updating, joining, leaving, or managing a group, only to the extent approved in the requirements.
- Group-specific API documentation, tests, configuration, and deployment readiness.

**Both services**
- Their own MongoDB database/collections and credentials.
- Their own Spring Boot application, build, tests, CI workflow, Docker configuration when required, README, and release/commit reporting.

### 2.2 Member 2 does not own

- Passwords, password hashes, login credentials, access-token generation, refresh tokens, or authentication account/session data (Auth Service owns these).
- Expense records, split calculations, contributions, balances, or expense history (Expense Service owns these).
- Event records, event scheduling, invitations/RSVPs, or event participation records (Event Service owns these).
- APISIX gateway configuration or the central integration environment (coordinator owns these, with service-owner input).
- Another service's database collections or repository.

### 2.3 Service boundaries and data ownership

1. User Service accesses only its own database and collections.
2. Group Service accesses only its own database and collections.
3. User Service and Group Service must not share MongoDB collections or use each other's database credentials.
4. Group Service stores references to users using the approved canonical `userId`; it does not duplicate or own full user profile records.
5. Expense and Event services store references to users/groups using approved IDs; they do not access Member 2's databases directly.
6. Cross-service data is obtained through an approved API or explicitly approved event contract. Do not introduce direct database access for convenience.
7. Auth credentials remain in Auth Service. User Service must never store a password or password hash.

## 3. Repository ownership and development rules

The master plan assigns Member 2 two dedicated repositories:

| Repository | Purpose | Owner |
|---|---|---|
| `circleup-user-service` | User profile and user-related information | Member 2 |
| `circleup-group-service` | Groups, membership, and group-level roles/permissions | Member 2 |

Keep these applications separate. Do not place both Spring Boot applications in one repository unless the team formally changes the master architecture.

### 3.1 Suggested repository contents

Each repository should have its own application source, tests, Maven Wrapper, `pom.xml`, configuration, Dockerfile when required, CI workflow, and README.

**User Service example:**

```text
circleup-user-service/
├── src/
│   ├── main/java/com/circleup/user/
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
│   └── test/java/com/circleup/user/
├── .github/workflows/
├── .gitignore
├── Dockerfile                 # when required by the agreed setup
├── mvnw / mvnw.cmd
├── pom.xml
└── README.md
```

**Group Service example:**

```text
circleup-group-service/
├── src/
│   ├── main/java/com/circleup/group/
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
│   └── test/java/com/circleup/group/
├── .github/workflows/
├── .gitignore
├── Dockerfile                 # when required by the agreed setup
├── mvnw / mvnw.cmd
├── pom.xml
└── README.md
```

Adapt package names to the actual generated project, but keep the two applications independent.

### 3.2 Branch rules

Use the same branch policy in **each** repository:

- `main`: stable/release-ready code.
- `develop`: shared integration branch for that service.
- `feature/phase-N-short-description`: phase feature work.
- `bugfix/phase-N-short-description`: focused defect fixes.

Create feature/bugfix branches from the latest `develop`. Open PRs into that repository's `develop`. Do not push unfinished work directly to `main`, and do not force-push shared branches.

### 3.3 How Member 2 reports and merges work

Because Member 2 owns two repositories:

- Open and review User Service PRs in `circleup-user-service`.
- Open and review Group Service PRs in `circleup-group-service`.
- Run each repository's build and tests independently.
- Submit both commit SHAs in the phase report when both services are part of that phase.
- Do not copy either service's source code into the central `CircleUp` repository.
- The coordinator pins the selected User and Group commit SHAs in the central integration record.

A successful merge in one repository does not mean the other repository is complete, and neither merge alone approves the combined CircleUp phase.

## 4. Technology and implementation standards

Follow the technology direction in the master plan:

| Area | CircleUp direction |
|---|---|
| Language | Java 21 |
| Backend | Spring Boot |
| Build | Maven |
| API style | REST; planned `/api/v1` prefix pending team confirmation |
| Database | MongoDB Atlas for shared development; local test options as agreed |
| Validation | Jakarta Bean Validation / Spring Validation |
| Health checks | Spring Boot Actuator |
| Security | Spring Security and JWT validation using the shared Auth contract |
| Packaging | Docker when required by the phase/integration setup |
| CI | GitHub Actions |

Select a Spring Boot version compatible with Java 21 and keep it consistent across services where practical. Use only dependencies needed by the current phase. Do not introduce RabbitMQ, Redis, WebSocket, or other infrastructure without an approved requirement.

### 4.1 Service ports and configuration

The final local ports and service base URLs are **Decision required** in Phase 0. Do not assume port numbers or publish a port in gateway/integration configuration before the coordinator records the agreed value.

Use environment-based configuration for database URIs, service URLs, JWT validation settings, and other environment-specific values. Spring Boot does not automatically load a `.env` file merely because one exists. Use OS environment variables locally or the team-approved configuration mechanism; Docker Compose must explicitly pass required variables into containers.

Never commit `.env`, credentials, tokens, private keys, live database URIs, or personal secret files. Commit safe `.env.example` placeholders only.

### 4.2 Database isolation

- User Service must have its own database/least-privilege credentials.
- Group Service must have its own database/least-privilege credentials.
- Exact database names, collection names, and credential setup are **Decision required** with the coordinator and must be recorded in the database-design documents.
- Never run destructive tests against shared development data. Use a controlled test database or approved test environment.

---

## 5. Phase 0 — Team alignment and User/Group contract baseline

**Goal:** Agree on identity, profile ownership, group behavior, and cross-service contracts before implementation depends on them.

### Member 2 tasks

1. Read the CircleUp Master Project Plan and this workplan.
2. Confirm access to both dedicated repositories and agree on the initial repository setup/migration plan with the coordinator.
3. Review the MVP user-profile requirements and group-management requirements with the team. Separate required MVP behavior from optional enhancements.
4. Agree on the canonical `userId` format with Member 1 and the coordinator. Do not independently generate a competing user identity.
5. Agree on the Auth-to-User profile lifecycle with Member 1: who creates the profile, which API or orchestration flow is used, how duplicate/retry requests behave, and how partial failures are handled.
6. Agree which profile fields are required, optional, public, private, editable by the user, or immutable. Do not assume that Auth login details belong in the profile.
7. Agree on the `groupId` format and how it is serialized in API requests/responses.
8. Agree on group creation rules, visibility/discoverability if needed, membership lifecycle, invitation/join behavior, and group-level roles/permissions.
9. Agree whether the MVP allows open joining, invitation-only membership, join requests/approval, or a limited subset. Do not build every possible membership workflow by assumption.
10. Agree how Group Service verifies that a user identity is valid, if verification is required: approved User Service API, another explicit flow, or another documented approach. Never query User Service's database directly.
11. Agree what information Expense and Event services need from Group Service and what user display information they need from User Service. Provide stable API contracts, not database access.
12. Agree the API prefix, request/response format, error format, pagination rules (if needed), service ports, database names, collection names, and configuration variable names.
13. Record the approved contracts and unresolved questions in the central `CircleUp/docs/api-contracts/`, `docs/architecture/`, and `docs/database-design/` documents.

### 5.1 Decisions that must be recorded

| Decision | Questions to resolve | Affected owners |
|---|---|---|
| Canonical user ID | Which component creates it? What exact format and representation are used? | Member 1, Member 2, coordinator |
| Profile lifecycle | How is a profile created after account registration? What happens on retries or partial failure? | Member 1, Member 2 |
| Profile fields | Required/optional fields, visibility, edit permissions, normalization, and validation | Member 2, coordinator |
| User API | Which profile endpoints and fields are required by the MVP and by other services? | Member 2, Members 3 and 4 |
| Group ID | Exact format and serialization | Member 2, coordinator |
| Group model | Required group fields, settings, visibility, and ownership | Member 2, coordinator |
| Membership model | Membership statuses, join/leave/invite/approval behavior, and uniqueness rules | Member 2, coordinator |
| Group roles | Which roles exist and what each role may do? | Member 2, coordinator |
| User lookup | How Group Service verifies or retrieves required user information | Member 1, Member 2 |
| Expense/Event dependency | Which Group and User APIs do downstream services require? | Members 2, 3, and 4 |
| API conventions | Paths, response/error shape, pagination, status codes | All affected service owners |
| Service setup | Ports, base URLs, DB names, collections, environment variable names | Member 2, coordinator |

### 5.2 Candidate API areas for contract review — not approved endpoints

The following are design prompts only. They are not final routes, methods, fields, or permission rules. Implement only what is approved and recorded centrally.

**User Service candidates**

| Candidate capability | Questions to resolve |
|---|---|
| Create/initialize a user profile | Is profile creation initiated by Auth, the frontend/orchestrator, or another approved flow? Is it an internal endpoint? |
| Retrieve the current user's profile | Which authenticated identity claim is used? Which fields may be returned? |
| Update the current user's profile | Which fields are editable? Are any fields immutable or moderated? |
| Retrieve a profile by `userId` | Which fields are public to other users/services? What authorization is required? |
| Search/list users | Is this required for the MVP, or should it be deferred? What pagination/privacy rules apply? |

**Group Service candidates**

| Candidate capability | Questions to resolve |
|---|---|
| Create a group | Who may create a group? What fields and default role are assigned? |
| Retrieve/list groups | Which groups are visible to a user? What filters/pagination are required? |
| Update group details | Which group roles may update which fields? |
| Add/invite a member or request to join | Which membership workflow is approved for the MVP? |
| List group members | Which profile details are needed and how are they fetched safely? |
| Change membership role/status | Which roles may perform this action? What audit/validation is required? |
| Leave/remove a member | Who may leave/remove, and what happens to the last owner? |

### Phase 0 deliverables and exit checklist

- User Service ownership and profile lifecycle documented.
- Group Service ownership, membership lifecycle, and group roles documented.
- Canonical user ID and group ID decisions recorded.
- User/Auth registration-profile flow approved with Member 1.
- Required User/Group API contracts reviewed by affected downstream owners.
- Database ownership, ports, configuration, response/error conventions recorded or assigned with a clear decision deadline.

- [ ] Member 2 can explain the boundary between Auth and User.
- [ ] Member 2 can explain the boundary between User and Group.
- [ ] User Service never owns passwords or authentication secrets.
- [ ] Group Service stores agreed user references and does not access User database collections.
- [ ] Membership workflows and group permissions are agreed for MVP scope.
- [ ] Members 3 and 4 have reviewed the User/Group contracts they depend on.
- [ ] No unresolved contract question blocks Phase 1.

---

## 6. Phase 1 — User and Group repository/service foundations

**Goal:** Both services build, test, start, and report healthy status independently.

### 6.1 User Service tasks

1. Create or initialize the dedicated `circleup-user-service` repository as agreed with the coordinator.
2. Generate/prepare a Spring Boot Maven application compatible with Java 21.
3. Establish a clear package layout based on the example in Section 3.1.
4. Set the application name and the locally agreed port.
5. Add Spring Web, Validation, Spring Data MongoDB, and Actuator as needed for the approved design. Add Spring Security/JWT validation when required by the agreed security setup; do not invent JWT claim names or signing configuration.
6. Configure environment-based properties and a distinct User Service MongoDB connection placeholder.
7. Add an Actuator health endpoint and verify that the service starts without Group Service or the full CircleUp system.
8. Add application context/build tests.
9. Add a GitHub Actions workflow for Maven build and tests.
10. Add a README containing purpose, scope, prerequisites, build/test/run commands, health endpoint, configuration variable names, and API documentation location.
11. Add/verify `.gitignore` for `.env`, build output, IDE files, logs, and generated files.
12. Add a Dockerfile when required by the agreed Phase 1 integration setup, while keeping local execution working.

### 6.2 Group Service tasks

1. Create or initialize the dedicated `circleup-group-service` repository as agreed with the coordinator.
2. Generate/prepare a separate Spring Boot Maven application compatible with Java 21.
3. Establish a clear package layout based on the example in Section 3.1.
4. Set the application name and the separately agreed local port.
5. Add Spring Web, Validation, Spring Data MongoDB, and Actuator as needed. Add Spring Security/JWT validation when required by the agreed security setup.
6. Configure environment-based properties and a distinct Group Service MongoDB connection placeholder.
7. Add an Actuator health endpoint and verify the service starts without User Service or the full CircleUp system.
8. Add application context/build tests.
9. Add its own GitHub Actions workflow for Maven build and tests.
10. Add a README containing purpose, scope, prerequisites, build/test/run commands, health endpoint, configuration variable names, and API documentation location.
11. Add/verify `.gitignore` for `.env`, build output, IDE files, logs, and generated files.
12. Add a Dockerfile when required by the agreed Phase 1 integration setup, while keeping local execution working.

### 6.3 Useful commands (Windows PowerShell)

Run these from the root of the relevant repository. Use the actual Maven Wrapper available in that repository.

```powershell
.\mvnw.cmd test
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run
```

Run the commands separately in both repositories. Do not claim a command passed unless its output confirms success.

### Phase 1 deliverables and exit checklist

- `circleup-user-service` and `circleup-group-service` exist as separate repositories.
- Both have independent Maven builds, tests, CI workflows, README files, and safe configuration examples.
- Both start independently and their health endpoints respond successfully.
- Both use their own configuration and database placeholders.
- No `.env` files, live credentials, or secrets are committed.
- The central integration record identifies the exact commit SHA for each repository.

- [ ] User Service `test` and `clean verify` pass locally.
- [ ] Group Service `test` and `clean verify` pass locally.
- [ ] Both CI workflows pass on their PRs.
- [ ] Each service starts without requiring the other service.
- [ ] Each health endpoint responds successfully.
- [ ] README and configuration examples are complete.
- [ ] The two repositories have no accidental shared source/build dependency.

---

## 7. Phase 2 — User and Group data models and persistence

**Goal:** Implement only approved User-owned and Group-owned data models, with persistence isolated in each service's own database.

All models and collection names below are **candidate design elements**, not final schema decisions. Confirm them against the approved central database design before coding.

### 7.1 User Service candidate model

A `UserProfile` record may contain fields such as:

- The canonical CircleUp `userId` reference using the exact ID agreed with Auth and the team.
- Display name or other approved profile name fields.
- Optional biography/about text if included in MVP scope.
- Optional avatar/media reference only if the media strategy is approved; do not build a Media Service dependency for MVP by assumption.
- Approved profile visibility or preference fields, if required.
- Created and updated timestamps.

Do not place passwords, password hashes, refresh tokens, login secrets, or Auth-owned account/session state in this model. Do not duplicate email or phone fields unless the team specifically approves which service is authoritative and why they are needed.

### User Service tasks

1. Confirm the profile fields, types, required/optional status, visibility, and ownership in the central database design.
2. Implement the approved MongoDB document/model and repository.
3. Decide and implement the agreed uniqueness strategy for canonical `userId`.
4. Add validation for required fields, maximum lengths, normalization, and allowed values as specified by the contract.
5. Add useful indexes only for approved lookup/query patterns.
6. Configure the service's own MongoDB database and least-privilege credentials through environment variables.
7. Verify persistence using a controlled test database or approved test setup.
8. Add repository tests for save, lookup, update, uniqueness, and invalid cases.
9. Document collection names, field meaning, validation, indexes, and data ownership.

### 7.2 Group Service candidate models

A `Group` record may contain:

- The agreed `groupId`.
- Group name and approved description/details.
- The creator/owner's canonical `userId` reference.
- Approved group settings, such as visibility, only if the MVP requirements include them.
- Created and updated timestamps.

A `GroupMembership` record may contain:

- The agreed group reference (`groupId`).
- The canonical user reference (`userId`).
- Approved membership role, such as owner/admin/member, if these roles are confirmed.
- Approved membership status, if the workflow needs states such as active/pending/invited.
- Joined/created/updated timestamps as required.

The team must decide whether memberships are stored as separate records or embedded in a group document. A separate membership collection is a reasonable starting proposal when memberships need independent queries and updates, but it is not a final choice until the data design is approved. Enforce the approved uniqueness rule so the same user cannot accidentally have duplicate active membership in the same group.

### Group Service tasks

1. Confirm group fields, membership representation, role names, statuses, and lifecycle rules with the coordinator.
2. Implement the approved Group model and repository.
3. Implement the approved GroupMembership model/repository or the approved embedded design.
4. Add validation for group name, allowed settings, roles, statuses, and membership constraints.
5. Add indexes for approved access patterns, such as group lookup and membership lookup by user/group, where justified by requirements.
6. Configure Group Service's own MongoDB database and least-privilege credentials through environment variables.
7. Verify persistence using a controlled test database or approved test setup.
8. Add repository tests for create, lookup, update, duplicate membership prevention, and invalid cases.
9. Document collections, field meaning, constraints, indexes, and data ownership.

### Phase 2 integration checks

- Confirm Group references use the exact canonical `userId` format.
- Confirm all user/group references in the planned Expense and Event contracts use the same serialized IDs.
- Confirm User Service and Group Service use separate databases/credentials.
- Confirm neither service accesses Auth, Expense, Event, or the other's MongoDB collections.
- Verify both services can connect to their intended development databases without exposing secrets.

### Phase 2 deliverables and exit checklist

- Approved User profile model and persistence tests.
- Approved Group and membership model and persistence tests.
- Database design documentation updated for both services.
- Separate database access and least-privilege configuration verified.

- [ ] User profile contains no password/authentication secret.
- [ ] User fields match the approved profile contract.
- [ ] Group and membership fields match the approved group contract.
- [ ] User and Group use the canonical ID formats.
- [ ] Duplicate/uniqueness constraints behave as agreed.
- [ ] Persistence tests pass in both repositories.
- [ ] No cross-service database access exists.
- [ ] The integrated Phase 2 test gate passes with pinned service commits.

---

## 8. Phase 3 — Core User and Group business logic and APIs

**Goal:** Implement approved profile and group workflows behind documented APIs, with service-layer logic and automated tests.

Only implement routes, fields, status codes, and permissions present in the approved central API contracts. Candidate capabilities in Phase 0 must not be treated as authorization to build unapproved endpoints.

### 8.1 User Service behavior

Implement only the approved MVP profile capabilities. Depending on the Phase 0 decisions, this may include:

- Creating/initializing a profile from the approved registration flow.
- Retrieving the current authenticated user's profile.
- Updating permitted profile fields.
- Retrieving a profile by canonical `userId` for approved use cases.
- Searching/listing users only if this is explicitly included in MVP scope.

### User Service implementation tasks

1. Implement approved request/response DTOs with validation.
2. Implement controller methods for approved profile endpoints.
3. Implement service-layer rules for profile creation, retrieval, updates, and visibility.
4. Ensure the authenticated user's identity is taken from the approved JWT/security context, not blindly trusted from a client-supplied `userId` for self-service operations.
5. Apply authorization to fields and operations according to the approved contract.
6. Make profile creation safe for the agreed retry/duplicate behavior. Do not invent a distributed transaction with Auth.
7. Implement the agreed error response mapping for missing profiles, invalid fields, conflicts, and permission failures.
8. Keep MongoDB documents internal; return response DTOs rather than persistence documents.
9. Publish/update the User Service OpenAPI specification or agreed API documentation.
10. Add unit, controller/API, and repository tests for success and failure paths.

### 8.2 Group Service behavior

Implement only the approved MVP group and membership capabilities. Depending on Phase 0 decisions, this may include:

- Creating a group and assigning the initial owner/creator.
- Retrieving a group and listing groups visible to the requester.
- Updating permitted group details.
- Adding/inviting a member or accepting a join request, if that workflow is approved.
- Listing a group's members.
- Leaving a group or removing a member, subject to approved rules.
- Changing group-level membership roles/statuses where approved.

### Group Service implementation tasks

1. Implement approved request/response DTOs with validation.
2. Implement controller methods for approved group and membership endpoints.
3. Implement service-layer business rules for group ownership, membership lifecycle, duplicate membership, and role-based actions.
4. Resolve the authenticated user's identity from the approved JWT/security context.
5. Enforce permissions in Group Service using Group-owned membership/role data. Do not rely on frontend-only checks.
6. Verify referenced user identities only through the approved integration contract, if the requirements require a lookup. Never query User Service's collections directly.
7. Prevent invalid states according to the agreed rules (for example, removing the last owner, duplicate membership, or unauthorized role changes) only where those rules are part of the approved requirements.
8. Implement the agreed error response mapping for missing groups, missing memberships, invalid state changes, and permission failures.
9. Keep MongoDB documents internal; return response DTOs rather than persistence documents.
10. Publish/update the Group Service OpenAPI specification or agreed API documentation.
11. Add unit, controller/API, and repository tests for success and failure paths.

### 8.3 API and implementation standards for both services

- Every implemented endpoint must exist in the approved contract.
- Use DTOs; never expose persistence documents directly.
- Validate all input on the server.
- Apply the common error response structure and HTTP status conventions.
- Use the agreed pagination format for list/search endpoints.
- Keep business rules in service classes, not in controllers.
- Keep repository queries scoped to the service's own database.
- Do not add broad admin access, privacy settings, invitations, search, or other additional features unless approved.

### Minimum test scenarios — User Service (adapt to approved scope)

- Valid profile creation succeeds through the approved flow.
- Repeated profile initialization follows the agreed idempotency/duplicate behavior.
- Invalid required fields and overlong values are rejected.
- Current user can retrieve their own profile.
- A user cannot update another user's profile by changing a request ID.
- Only approved fields can be modified.
- Profile lookup for a non-existent ID follows the agreed error contract.
- Private fields are not returned to unauthorized callers.
- No response or log includes password hashes or Auth secrets.

### Minimum test scenarios — Group Service (adapt to approved scope)

- Valid group creation succeeds for an authenticated user.
- The creator receives the approved initial role/status.
- A non-member cannot perform member-only actions.
- A member without sufficient role cannot perform admin/owner actions.
- Duplicate membership follows the agreed conflict/idempotency rule.
- Unauthorized users cannot access private group details or membership data.
- Invalid or unknown group/user references follow the agreed contract.
- Leave/remove/role-change edge cases follow the agreed membership rules.
- Services do not read one another's database collections.

### Phase 3 deliverables and exit checklist

- Approved User profile APIs implemented and documented.
- Approved Group and membership APIs implemented and documented.
- Business logic and validation are covered by automated tests.
- Both services build, run, and pass CI independently.
- API contracts match actual behavior.

- [ ] Every route and response matches the central contract.
- [ ] User Service does not manage authentication credentials.
- [ ] Group Service owns group membership and enforces its authorization rules.
- [ ] Authenticated identity is not trusted from arbitrary client-supplied IDs.
- [ ] Controllers return DTOs, not database documents.
- [ ] User API tests pass.
- [ ] Group API tests pass.
- [ ] Both services pass the Phase 3 integration gate.

---

## 9. Phase 4 — Cross-service integration and authorization

**Goal:** Ensure User and Group services work with Auth, Expense, and Event through approved contracts, without sharing databases.

### Member 2 tasks

1. Coordinate with Member 1 to test the approved profile initialization flow after registration.
2. Confirm both services validate/consume Auth-issued JWTs using the shared issuer, subject, claims, and signature-validation approach.
3. Confirm User Service maps the authenticated identity to the correct profile according to the canonical user ID contract.
4. Confirm Group Service maps the authenticated identity to Group-owned membership records.
5. Configure only the User and Group service application settings needed for local/integration service communication; gateway routes remain a central coordinator responsibility.
6. Coordinate with Member 3 to confirm Expense Service can use approved group/user references and obtain only the information it needs through documented APIs/contracts.
7. Coordinate with Member 4 to confirm Event Service can use approved group/user references and obtain only the information it needs through documented APIs/contracts.
8. Provide stable API documentation and test fixtures/mocks for downstream teams while their services are still under development.
9. Handle unavailable dependencies, invalid references, timeouts, and malformed downstream responses according to approved behavior.
10. Add/support contract and integration tests for the main journeys involving profiles, groups, and memberships.

### Integration scenarios (exact steps depend on approved contracts)

- A user registers through the agreed Auth flow and the corresponding profile is created consistently.
- A user logs in and calls a protected User endpoint with a valid Auth-issued token.
- The current user can retrieve/update only the profile fields they are permitted to change.
- An authenticated user creates a group and receives the approved initial membership role.
- Group membership actions enforce the agreed role and status rules.
- Expense Service can associate an expense with a valid group/user reference without querying Member 2's database.
- Event Service can associate an event with a valid group/user reference without querying Member 2's database.
- Invalid, missing, or unauthorized references are handled according to the common error contract.
- Missing, expired, or invalid tokens are rejected consistently by both services.

### Phase 4 deliverables and exit checklist

- Auth-to-User profile lifecycle tested.
- User and Group JWT validation behavior verified using the shared contract.
- Expense and Event integration contracts reviewed and tested with Member 3 and Member 4.
- Gateway routes verified with the coordinator in the central integration environment.
- Main User/Group cross-service tests pass.

- [ ] User and Group consume the approved identity/JWT contract.
- [ ] Profile creation and retry/partial-failure behavior is tested.
- [ ] Group permissions use Group-owned records and rules.
- [ ] Expense and Event use APIs/contracts, not direct database access.
- [ ] Dependency failures and invalid references are handled as agreed.
- [ ] Phase integration and regression tests pass.

---

## 10. Phase 5 — Reliability, security, and regression hardening

**Goal:** Make both services robust and safe for the CircleUp MVP release candidate.

### Member 2 tasks

1. Review User and Group service boundaries and confirm each service accesses only its own database.
2. Test malformed requests, invalid field values, duplicate records, missing profiles/groups, and invalid membership state transitions.
3. Review authorization checks for profile access/editing and group role/member actions.
4. Ensure user-private profile fields and private group information are not exposed beyond the approved access rules.
5. Ensure JWT validation and security configuration match the shared Auth contract.
6. Ensure logs do not expose tokens, database credentials, sensitive profile data, or internal exception details.
7. Review timeout/failure behavior for any approved User↔Group or downstream integration calls.
8. Add regression tests for every fixed defect in either repository.
9. Review available dependency, build, and security/static-analysis results; fix or report findings.
10. Verify Actuator and operational endpoints do not expose sensitive configuration or personal data.
11. Document accepted limitations, data retention assumptions, and required environment variables.
12. Confirm both services still start and pass tests independently after integration fixes.

### Phase 5 deliverables and exit checklist

- User Service regression/security tests passing.
- Group Service regression/security tests passing.
- No known critical blocker left unresolved without explicit team acceptance.
- Security, privacy, and dependency findings documented.
- Safe logging and configuration reviewed for both services.

- [ ] No credentials, tokens, or unnecessary personal data appear in logs.
- [ ] User profile read/update permissions behave as specified.
- [ ] Group membership and role permissions behave as specified.
- [ ] Both services reject invalid/missing authentication as required.
- [ ] Both services access only their own databases.
- [ ] Regression tests pass against the integrated baseline.

---

## 11. Phase 6 — Packaging, demo, and MVP release

**Goal:** Deliver two repeatable services that can be started and demonstrated as part of CircleUp.

### Member 2 tasks

1. Verify each service builds from a clean checkout using its documented commands.
2. Verify each Docker image builds and starts when Docker packaging is included in the release setup.
3. Verify required environment variables are documented with safe placeholder examples.
4. Confirm health checks, logs, and failure messages are useful and do not expose secrets or private information.
5. Give the coordinator both repository URLs, release tags/commit SHAs, ports, health endpoints, required configuration names, and API documentation locations.
6. Prepare a short User Service demonstration covering approved profile creation, retrieval, and update behavior.
7. Prepare a short Group Service demonstration covering approved group creation, retrieval, and membership/role behavior.
8. List known limitations and intentionally deferred features for each service.
9. Do not merge directly to either service's `main` or declare release readiness until the team approves the integrated release candidate.

### Phase 6 deliverables and exit checklist

- Clean build and documented startup verified for both services.
- Docker/package readiness confirmed as required.
- Final User and Group API/database documentation complete.
- Demo steps and known limitations supplied.
- Final tested commit/tag for each service recorded in central release notes.

- [ ] Fresh checkout of User Service builds and passes tests.
- [ ] Fresh checkout of Group Service builds and passes tests.
- [ ] Both services start using documented configuration.
- [ ] Both health checks pass.
- [ ] User and Group demos work in the integrated MVP environment.
- [ ] Both final commit SHAs/tags and configuration requirements are recorded centrally.
- [ ] Team approves the integrated MVP release candidate.

---

## 12. Required build → merge → integrate → test → fix cycle

Member 2 must follow the master plan's integration cycle at the end of **every phase** for both services. Do not wait until both services or the entire MVP are finished.

1. Complete only the User and Group tasks assigned to the current phase.
2. Run build and relevant automated tests locally in `circleup-user-service`.
3. Run build and relevant automated tests locally in `circleup-group-service`.
4. Review API/data/security contracts and identify any proposed changes before merging.
5. Open focused PRs into `develop` in the correct repository. A User change goes to the User repository; a Group change goes to the Group repository.
6. Include phase number, summary, API/schema/configuration changes, tests and results, known limitations, and cross-service impact in each PR.
7. Wait for review and passing CI; merge only after approval.
8. Send the coordinator the merged commit SHA for each service included in the phase.
9. The coordinator pins the User and Group SHAs with the other service SHAs in the central integration record.
10. Run the combined phase integration and regression tests against the recorded commit set.
11. If a test fails, reproduce it against the pinned commits. Identify whether the cause is in User Service, Group Service, another service, a shared contract, or the environment/configuration.
12. Fix defects in the owning repository on a focused `bugfix/*` branch and add a regression test. For shared contract changes, obtain agreement from affected owners first.
13. Open the fix PR, merge after review, update the pinned commit, and rerun the failed test plus relevant regression tests.
14. Continue to the next phase only when the coordinator records the phase gate as approved, or explicitly authorizes safe isolated work that does not depend on the failing behavior.

A merged PR in either Member 2 repository does not by itself mean the overall CircleUp phase is approved. Approval happens only after the combined system passes the required phase tests.

### 12.1 Member 2 phase report template

Submit one report at every phase gate. Include separate repository details:

```text
Member: 2
Phase:

USER SERVICE
Repository:
Feature branch / PR links:
Merged develop commit SHA:
Tasks completed:
API/data model/configuration changes:
Tests executed and results:
CI result:
Known issues or limitations:

GROUP SERVICE
Repository:
Feature branch / PR links:
Merged develop commit SHA:
Tasks completed:
API/data model/configuration changes:
Tests executed and results:
CI result:
Known issues or limitations:

CROSS-SERVICE / INTEGRATION
JWT or identity contract impact:
User↔Group interaction changes:
Expense/Event dependency changes:
Configuration/infrastructure changes:
Dependencies/blockers:
Ready for integration: Yes / No
```

---

## 13. AI assistant instructions for Member 2

Copy the following prompt into the AI assistant conversation used for Member 2's development, together with the CircleUp Master Project Plan and this workplan.

```text
You are helping Member 2 develop the CircleUp User Service and Group Service.

Before proposing code changes:
1. Read CIRCLEUP_MASTER_PROJECT_PLAN.md and MEMBER_2_USER_GROUP_WORKPLAN.md.
2. Confirm the current phase, task, and target repository (circleup-user-service or circleup-group-service).
3. Work on only the requested service repository for the current task.
4. Check the approved user-ID, group-ID, JWT, API, membership, and database contracts before using shared paths, field names, roles, statuses, claims, ports, collection names, or environment variables.

Project constraints:
- Member 2 owns two independent services and two separate repositories: circleup-user-service and circleup-group-service.
- User Service owns profile information only. It must never store passwords, password hashes, refresh tokens, or Auth-owned credentials.
- Group Service owns group records, memberships, and approved group-level roles/permissions.
- Each service accesses only its own MongoDB database and collections. Never query or update another service's collections directly.
- Use the canonical userId and groupId exactly as approved. Do not invent a different ID type or serialization.
- Do not independently change API paths, request/response fields, error formats, pagination, JWT claims, group roles/statuses, ports, database names, or service ownership.
- If an important decision is missing or unclear, explain the ambiguity and ask Member 2 to obtain a team decision. Use a clearly labelled mock only for isolated development; never present a mock contract as approved.
- Use Java 21, Spring Boot, Maven, Spring Web, Validation, Spring Data MongoDB, and Actuator as appropriate. Use Spring Security/JWT according to the shared Auth contract.
- Keep the two applications independently buildable, testable, configurable, and deployable. Do not combine their Maven projects or require one application to start the other.
- Never hard-code or request live secrets. Never commit .env files, tokens, passwords, signing keys, or live database URIs.
- Do not expose persistence documents, private profile fields, internal exception details, or credentials through APIs or logs.
- Add or update automated tests with every meaningful behavior change.
- Make small, reviewable changes. Explain commands for Windows PowerShell when relevant.

Working method:
- Ask which repository the current change belongs to only when the user's request does not make it clear; otherwise proceed with the clearly identified service.
- Help complete the current phase before suggesting unrelated later-phase features.
- Explain the purpose of important files and code changes.
- Do not claim code, tests, builds, database connections, or deployments succeeded unless actual command output confirms it.
- Do not declare a project phase complete. The coordinator approves it after the combined integration tests pass.
- At the end of each task, report the repository, changed files, behavior, tests and results, API/data/security contract impact, remaining issues, and the next task in the current phase.

When the user shares an error, inspect the exact error and relevant code/configuration first. Do not randomly change multiple files or both repositories at once. Reproduce or isolate the cause, make the smallest safe fix in the owning repository, and add a regression test where practical.
```

---

## 14. Member 2's first actions

Complete these in order. Do not jump to endpoint implementation before the Phase 0 contracts are agreed.

- [ ] Read the CircleUp Master Project Plan and this workplan.
- [ ] Confirm the two dedicated repositories: `circleup-user-service` and `circleup-group-service`.
- [ ] Review the MVP user profile requirements with the coordinator and Member 1.
- [ ] Agree the canonical user ID and registration-to-profile lifecycle with Member 1.
- [ ] Review group creation, membership lifecycle, visibility, and role requirements with the coordinator.
- [ ] Review User/Group API dependencies with Members 3 and 4.
- [ ] Record approved API and database contracts centrally.
- [ ] Begin Phase 1 foundations in each repository only after the repository and configuration decisions are confirmed.

**Important:** Do not assume User Service owns login credentials, do not assume Group Service can query User Service's database, and do not treat the candidate API/model examples in this workplan as approved contracts. Confirm them in the central project documents first.

**End of Member 2 workplan.**
