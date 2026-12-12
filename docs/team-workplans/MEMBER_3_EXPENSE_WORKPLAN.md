# CircleUp — Member 3 Expense Service Workplan

**Owner:** Member 3  
**Service:** Expense Service  
**Target repository:** `circleup-expense-service`  
**Shared source of truth:** `docs/team-workplans/CIRCLEUP_MASTER_PROJECT_PLAN.md`  
**Status:** Working plan. Expense rules and cross-service contracts must be approved before dependent implementation begins.

---

## 1. Purpose and how to use this plan

This document gives Member 3 and their AI assistant a phase-by-phase plan for designing, building, testing, integrating, and delivering the CircleUp Expense Service.

Always use this workplan together with the CircleUp Master Project Plan. The master plan defines the product scope, service boundaries, repository rules, shared technology direction, integration cycle, and phase approval process. This workplan expands Member 3's responsibilities within those rules.

If this workplan conflicts with the master plan or an approved API, database, or architecture contract, stop and ask the project coordinator to resolve the conflict. Do not silently choose an interpretation, invent a shared contract, or change another service's responsibility.

**Important:** Member 3 owns one independently buildable service in one dedicated repository. Expense Service must remain runnable and testable without requiring every other CircleUp service to be running; use approved mocks or test fixtures for isolated development.

## 2. CircleUp and the Expense Service mission

CircleUp is a group-first social networking platform. Its MVP includes users, groups, shared expenses, and events, supported by a dedicated Auth Service.

The Expense Service owns expense records and expense-specific business rules. It enables CircleUp users to record shared expenses, identify the people involved, and calculate each participant's share or contribution according to the rules approved by the team.

The exact MVP workflows must be confirmed in Phase 0. Do not assume that every possible expense feature, payment workflow, settlement method, or financial integration is part of the MVP.

### 2.1 Member 3 owns

- Expense records and their lifecycle, according to the approved MVP requirements.
- Expense creator/payer references and participant references, using the canonical user IDs approved by the team.
- Expense-to-group association, if required by the approved product and API contracts.
- Expense amounts, currency representation, split calculations, and contribution records according to approved rules.
- Expense-specific validation, business rules, and authorization checks.
- Expense history and audit metadata required by the approved scope.
- Expense APIs, database collections, tests, API documentation, configuration, CI, and service deployment readiness.
- Expense-specific balance or summary calculations only if their exact meaning and calculation rules are agreed by the team.

### 2.2 Member 3 does not own

- Passwords, login credentials, password hashes, access-token issuance, refresh-token sessions, or authentication account data (Auth Service owns these).
- User profiles or canonical user identity creation (User Service owns profiles; Auth/central contracts determine identity creation).
- Group records, group membership, or group-level roles/permissions (Group Service owns these).
- Event records, event schedules, invitations, or RSVP/participation records (Event Service owns these).
- Actual money movement, bank transfers, card payments, wallets, payment-provider integrations, or financial custody unless the team explicitly expands the approved scope.
- APISIX gateway configuration or the central integration environment (coordinator owns these, with service-owner input).
- Another service's repository, database, or MongoDB collections.

### 2.3 Service boundaries and data ownership

1. Expense Service accesses only its own MongoDB database and collections.
2. It stores canonical `userId` and `groupId` references as approved; it does not own full user profiles or group records.
3. It must never read or update User Service or Group Service MongoDB collections directly.
4. It uses Auth-issued identity through the shared JWT/security contract and applies expense-specific authorization using Expense-owned records and approved Group Service information where required.
5. User display details or group details must be retrieved only through approved APIs/contracts when genuinely needed. Do not copy entire foreign service documents into Expense records.
6. It must not trust a client-supplied payer/creator ID as proof of identity. Use the authenticated principal from the approved security context and apply the approved rules for acting on behalf of another participant.
7. Event Service integration is optional and must not be introduced unless an approved MVP requirement defines a concrete relationship between expenses and events.

## 3. Repository ownership and development rules

The master plan assigns Member 3 this dedicated repository:

| Repository | Purpose | Owner |
|---|---|---|
| `circleup-expense-service` | Shared expense records, participants, split/contribution logic, and approved expense summaries | Member 3 |

Keep Expense Service independent from the other Spring Boot applications. Do not place its source code in the central `CircleUp` repository or in another member's repository.

### 3.1 Suggested repository contents

```text
circleup-expense-service/
├── src/
│   ├── main/java/com/circleup/expense/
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
│   └── test/java/com/circleup/expense/
├── .github/workflows/
├── .gitignore
├── Dockerfile                 # when required by the agreed setup
├── mvnw / mvnw.cmd
├── pom.xml
└── README.md
```

Adapt package names to the generated project where necessary, but keep controller, DTO, business-service, persistence, security, and exception responsibilities separated.

### 3.2 Branch rules

Inside `circleup-expense-service`, use:

- `main`: stable/release-ready code.
- `develop`: shared integration branch for Expense Service.
- `feature/phase-N-short-description`: phase feature work.
- `bugfix/phase-N-short-description`: focused defect fixes.

Create feature/bugfix branches from the latest `develop`. Open PRs into this repository's `develop`. Do not push unfinished work directly to `main`, and do not force-push shared branches.

### 3.3 How Member 3 reports and merges work

- Open Expense Service PRs only in `circleup-expense-service`.
- Run this repository's build and tests independently before requesting review.
- Do not copy Expense Service source code into the central `CircleUp` repository.
- Send the coordinator the merged Expense Service commit SHA for each phase.
- The coordinator pins that SHA with the Auth, User, Group, and Event service SHAs in the central integration record.
- A successful merge into Expense `develop` does not alone approve the combined CircleUp phase; the combined integration tests must pass.

## 4. Technology and implementation standards

Follow the technology direction in the master plan:

| Area | CircleUp direction for Expense |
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

Select a Spring Boot version compatible with Java 21 and keep it consistent across services where practical. Use only dependencies needed for the current phase. Do not introduce RabbitMQ, Redis, payment libraries, WebSocket, or other infrastructure without an approved requirement.

### 4.1 Service port and configuration

The final local port and base URL are **Decision required** in Phase 0. Do not assume a port or add it to gateway/integration configuration before the coordinator records the agreed value.

Use environment-based configuration for the Expense database URI, JWT validation settings, and any approved User/Group service base URLs. Spring Boot does not automatically load a `.env` file merely because it exists. Use OS environment variables locally or the team-approved configuration mechanism; Docker Compose must explicitly pass required variables into containers.

Never commit `.env`, credentials, tokens, private keys, live database URIs, or personal secret files. Commit safe `.env.example` placeholders only.

### 4.2 Money and numeric accuracy standards

Expense calculations must be deterministic and must not use binary floating-point types such as `float` or `double` for monetary values.

- Use Java `BigDecimal` for monetary values and calculations.
- Agree on currency representation, permitted decimal scale, rounding mode, and how indivisible minor units are distributed before implementing split calculations.
- Choose and document a database representation that preserves decimal precision (for example, MongoDB Decimal128 where supported by the selected Spring Data mapping).
- Never silently round, discard a remainder, or allow participant shares to total a different amount from the expense total.
- Do not assume all expenses use the same currency unless that limitation is explicitly approved for the MVP.

These standards do not decide the product's currency policy or rounding rule; those remain Phase 0 team decisions.

### 4.3 Database isolation

- Expense Service must use its own database and least-privilege credentials.
- Exact database name, collection names, field definitions, and indexes are **Decision required** and must be recorded in the central database-design documents.
- Use a controlled test database or approved test containers/test setup. Never run destructive tests against shared development data.
- Do not store authentication secrets, full user profiles, or group documents in Expense collections.

---

## 5. Phase 0 — Team alignment and Expense contract baseline

**Goal:** Agree on expense behavior, financial calculation rules, identity use, and dependencies before implementation depends on them.

### Member 3 tasks

1. Read the CircleUp Master Project Plan and this workplan.
2. Confirm access to `circleup-expense-service` and the branch strategy with the coordinator.
3. Review the MVP expense use cases with the team. Separate required shared-expense tracking from optional features such as settlement, recurring expenses, receipts, notifications, exports, or payment integrations.
4. Agree on the canonical `userId` and `groupId` formats with Members 1 and 2. Do not invent or independently generate competing identifiers.
5. Agree whether each expense must belong to a group, may be personal, or supports both. Confirm any ownership/visibility implications.
6. Agree which users can create, view, edit, delete, cancel, or settle an expense and what membership/status is required at the time of each action.
7. Agree how the authenticated user is identified from the shared JWT contract and when a user may record an expense paid by another person.
8. Agree on payer and participant semantics: one payer or multiple payers, whether the payer must also be a participant, whether participants must be current group members, and how removed/former members are represented in historical expenses.
9. Agree the supported split methods for the MVP. Candidates may include equal shares, exact amounts, or percentages; implement only the approved subset.
10. Define validation for split totals, currency precision, rounding mode, and remainder allocation so calculated shares reconcile exactly to the expense total.
11. Agree whether contributions/settlements are merely recorded as manual status entries or whether actual payment processing is explicitly in scope. Do not build a payment integration by assumption.
12. Agree whether balances are calculated on demand or persisted, what a balance means, whether transfers/debt simplification are in scope, and how edits/deletions affect historical calculations.
13. Agree whether expenses can be associated with events. If there is no approved MVP requirement, do not create an Event Service dependency.
14. Agree the expense lifecycle/status values and valid transitions (for example, draft/active/cancelled/settled only if those states are needed).
15. Review the User and Group APIs/contracts with Members 1, 2, and the coordinator. Identify the minimum information Expense needs and how it will obtain it without direct database access.
16. Agree API prefix, request/response format, error format, pagination/filtering rules, service port, database name, collection names, and environment variable names.
17. Record approved decisions and unresolved questions in the central `CircleUp/docs/api-contracts/`, `docs/architecture/`, and `docs/database-design/` documents.

### 5.1 Decisions that must be recorded

| Decision | Questions to resolve | Affected owners |
|---|---|---|
| Expense scope | Group-only, personal, or both? Which workflows are required for MVP? | Member 3, coordinator |
| Identity and IDs | Canonical `userId` and `groupId` formats and their source | Members 1, 2, 3 |
| Group validation | Must the group exist? Must the creator/payer/participants be members? Which API verifies this? | Members 2 and 3 |
| Expense permissions | Who can create, read, edit, cancel, or delete? Are actions limited to creator/payer/group roles? | Members 2 and 3, coordinator |
| Payer model | One payer or multiple payers? Can the payer be outside the participant list? | Member 3, coordinator |
| Participant model | Required participant fields, membership rules, and historical behavior | Members 2 and 3 |
| Split methods | Which methods are MVP: equal, exact amount, percentage, or another agreed type? | Member 3, coordinator |
| Money precision | Currency code, decimal scale, rounding mode, remainder distribution, and storage representation | Member 3, coordinator |
| Currency scope | One currency per expense? Multiple currencies? Currency conversion excluded or included? | Member 3, coordinator |
| Contribution/settlement | Are manual repayments recorded? Are balances calculated? Is external payment processing excluded? | Member 3, coordinator |
| Balance model | On-demand vs persisted; balance meaning; whether simplification is in scope | Member 3, coordinator |
| Lifecycle | Status values and permitted transitions; behavior after edits or cancellation | Member 3, coordinator |
| Event link | Is an expense-to-event relationship needed in MVP? | Members 3 and 4, coordinator |
| API conventions | Paths, response/error shapes, pagination and status codes | All affected owners |
| Service setup | Port, base URL, DB name, collections, configuration names | Member 3, coordinator |

### 5.2 Candidate API capabilities for contract review — not approved endpoints

These capabilities are design prompts only. They are not final routes, HTTP methods, request fields, response fields, or permission rules. Implement only the capabilities and contracts approved centrally.

| Candidate capability | Questions to resolve |
|---|---|
| Create an expense | Which fields are mandatory? Is a group required? How are creator and payer established? |
| Retrieve an expense | Who may read it? Are participant details and split details returned? |
| List expenses | By group, participant, creator, date, or status? What pagination/filtering is needed? |
| Update an expense | Which fields are editable, by whom, and until what lifecycle point? |
| Cancel/delete an expense | Is deletion allowed, or should records be cancelled/soft-deleted for history? |
| Add/update participants | Is this a separate operation or part of expense creation/update? What authorization is required? |
| Record a contribution/repayment | What does “paid” mean? Who can record or confirm it? Is proof/verification required? |
| Retrieve balances/summary | What precisely is calculated, over which expenses, and with what rounding/settlement rules? |

Proposed route names should be added only after the team approves the central OpenAPI/API contract. Do not implement this table as an API specification.

### Phase 0 deliverables and exit checklist

- MVP expense use cases and explicit exclusions recorded.
- Expense permissions and lifecycle rules documented.
- Payer, participant, and group association rules approved.
- Split methods, currency precision, rounding, and remainder rules approved.
- Contribution/settlement and balance behavior approved or explicitly deferred.
- Canonical user/group identifiers and required User/Group dependencies approved.
- Database ownership and API/error/configuration conventions recorded.

- [ ] Member 3 can explain exactly what Expense owns and does not own.
- [ ] No authentication, user-profile, or group data ownership is duplicated.
- [ ] Expense read/write permissions are agreed.
- [ ] Monetary calculations have explicit precision and rounding rules.
- [ ] Split methods and reconciliation behavior are agreed.
- [ ] Members 1 and 2 have reviewed the identity and User/Group dependencies.
- [ ] Event Service dependency is either approved with a contract or explicitly not required.
- [ ] No unresolved contract question blocks Phase 1.

---

## 6. Phase 1 — Expense repository and service foundation

**Goal:** Expense Service builds, tests, starts, and reports healthy status independently.

### Member 3 tasks

1. Create or initialize the dedicated `circleup-expense-service` repository.
2. Prepare a Spring Boot Maven application compatible with Java 21.
3. Establish the package layout described in Section 3.1, adapting it to the generated application.
4. Set the application name and the service port approved in Phase 0.
5. Add only required dependencies, typically Spring Web, Validation, Spring Data MongoDB, and Actuator for this stage. Add Spring Security/JWT validation according to the approved Auth integration contract.
6. Configure environment-based application properties and a distinct Expense Service MongoDB connection placeholder.
7. Add an Actuator health endpoint and verify Expense starts without User, Group, Auth, or the full CircleUp system running.
8. Add application context/build tests.
9. Add a GitHub Actions workflow that runs the Maven build and tests for pull requests.
10. Add a README explaining service ownership, prerequisites, Java/Maven commands, configuration variable names, health endpoint, and API-documentation location.
11. Add/verify `.gitignore` for `.env`, build output, IDE files, logs, and generated files.
12. Add a Dockerfile when required by the agreed Phase 1 integration setup, while keeping local execution working.
13. Confirm the repository contains no credentials, tokens, or live database connection strings.

### Useful commands (Windows PowerShell)

Run these from the Expense repository root. Use the actual Maven Wrapper name present in the repository.

```powershell
.\mvnw.cmd test
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run
```

Do not claim a command passed unless its output confirms success.

### Phase 1 deliverables and exit checklist

- Dedicated Expense Service repository created and initial code pushed.
- Service compiles and tests pass locally and in CI.
- Service starts independently and its health endpoint responds successfully.
- README and safe configuration example are present.
- No credentials or `.env` files are committed.
- Integration record includes the Expense repository commit SHA.

- [ ] Maven tests pass.
- [ ] `clean verify` passes.
- [ ] Application starts without the other CircleUp services.
- [ ] Health endpoint responds successfully.
- [ ] CI build passes on the PR.
- [ ] Configuration and README are understandable to another team member.
- [ ] Expense has its own repository and database configuration.

---

## 7. Phase 2 — Expense data model and persistence

**Goal:** Implement approved Expense-owned data models and verify persistence and monetary precision.

### 7.1 Candidate data model areas

The following are modeling prompts, not a final schema. Confirm every field, collection name, index, and relationship against the approved Phase 0 decisions and central database design.

**Expense record — possible data:**
- Internal document ID and canonical `expenseId` representation, if a separate public ID is required.
- Canonical `groupId` reference when the expense is group-associated.
- Creator `userId` reference derived from authenticated identity.
- Payer reference(s), according to the approved single-/multi-payer model.
- Title/description and optional category only if required by the MVP.
- Total amount represented with exact decimal precision and an approved currency code.
- Expense date/time and created/updated timestamps using the agreed timezone convention.
- Lifecycle status, if the approved workflow requires one.
- Participant/split references or embedded split details according to the database design.
- Audit metadata needed to explain who created or changed the record.

**Participant/split detail — possible data:**
- Canonical participant `userId`.
- Approved split method and participant share amount.
- Percentage/weight only if required by the selected split method.
- Amount contributed/paid only if the contribution feature is approved.
- Participant-level status only if the workflow requires it.

**Contribution/settlement record — only if approved:**
- Expense reference, payer and recipient user references, amount, currency, timestamp, and the approved status/confirmation metadata.
- Do not treat a manually recorded contribution as proof that external money movement actually occurred.

**Balance/summary — only if approved:**
- Define whether summaries are calculated on demand or persisted.
- If persisted, define how changes, cancellations, and corrections invalidate or recompute them.
- Record the exact meaning and sign convention of each balance.

### 7.2 Member 3 tasks

1. Confirm collection names, fields, ID representation, and indexes with the coordinator before implementation.
2. Implement Spring Data MongoDB documents and repositories for Expense-owned data only.
3. Use exact decimal types and the approved persistence representation for all monetary fields.
4. Add validation for required fields, non-negative/positive amounts as specified, valid currency values, and participant/split constraints.
5. Add suitable indexes for approved lookup patterns (for example, group, participant, creator, status, or date), based on actual query requirements rather than guesswork.
6. Ensure each expense has stable references to users/groups and does not embed or own their full profiles or group records.
7. Implement persistence behavior for approved lifecycle states and historical records.
8. Add repository/persistence tests using a controlled test database or approved test setup.
9. Verify stored and retrieved monetary amounts preserve the exact agreed precision.
10. Document collection names, field meaning, indexes, ownership, and any approved denormalized snapshot fields.

### 7.3 Minimum persistence tests

- An approved valid expense can be saved and retrieved.
- Required fields and invalid amounts are rejected.
- Monetary values retain exact precision after persistence and retrieval.
- Unique/compound indexes behave as intended where approved.
- User and group references are stored in the canonical agreed representation.
- A service cannot accidentally read or write another service's database collections.
- Any approved contribution or balance records preserve currency and amount precision.

### Phase 2 deliverables and exit checklist

- Approved Expense models and repositories implemented.
- Database design documentation updated.
- Persistence tests pass.
- Monetary precision and serialization verified.
- Expense accesses only its own database/collections.

- [ ] Models match the approved central database design.
- [ ] User/group IDs match the approved formats.
- [ ] Monetary values do not use `float` or `double`.
- [ ] Database storage preserves agreed precision.
- [ ] Indexes correspond to documented query requirements.
- [ ] Persistence tests pass in a controlled test environment.
- [ ] No cross-service collection access exists.
- [ ] Integrated Phase 2 tests pass with the recorded service commit set.

---

## 8. Phase 3 — Expense business logic and APIs

**Goal:** Implement the approved MVP expense workflows with deterministic calculations, authorization, and automated tests.

### 8.1 Expense creation and retrieval

Implement only the approved creation and retrieval capabilities. Depending on the Phase 0 decisions, the workflow may include:

- Creating an expense with an authenticated creator and approved payer/participant details.
- Associating the expense with an approved group reference, if group association is required.
- Validating that the amount, currency, date, participants, and split details meet the approved rules.
- Returning an expense only to users authorized by the approved visibility rules.
- Listing expenses according to approved group/participant/date/status filters and pagination.

### 8.2 Split calculation behavior

Implement only the split methods agreed for the MVP. Candidate methods include:

- **Equal split:** Divide the total across the approved participants and allocate any smallest-currency-unit remainder according to the agreed deterministic rule.
- **Exact-amount split:** Accept participant share amounts and verify their sum equals the expense total exactly at the approved currency scale.
- **Percentage split:** Accept percentages/weights only if approved; define how percentages are validated and how the final currency amounts reconcile exactly.

For every split calculation:

1. Use `BigDecimal` and the approved scale/rounding mode.
2. Validate that the calculated participant shares reconcile exactly to the total expense amount.
3. Apply the documented remainder allocation rule consistently so repeated calculations produce the same result.
4. Reject invalid or inconsistent client-supplied shares with the agreed error response.
5. Add tests for uneven divisions, smallest currency units, large valid values, zero/negative values, and precision boundaries as applicable.

Do not add complex split modes, debt simplification, recurring expenses, tax/tip calculations, multi-currency conversion, or other features unless approved.

### 8.3 Authorization and business rules

- Derive the acting user identity from the authenticated principal defined by the JWT contract.
- Enforce create/read/update/cancel/delete permissions in the backend, not only in the frontend.
- Use Expense-owned creator/payer/participant data and approved Group membership/role information when deciding access.
- Verify group and participant references through the approved integration approach when required.
- Do not assume group membership or group roles from client request bodies.
- Ensure users cannot view or change another group's private expenses by changing a `groupId` or `expenseId` in a request.
- Enforce approved lifecycle transitions and edit restrictions.
- Keep a clear distinction between recording an amount and confirming an actual repayment/payment.

### 8.4 Update, cancellation, contribution, and balance behavior

Implement only features approved for the MVP:

- **Update:** Define who may change each field and whether participant/split changes are allowed after contributions have been recorded.
- **Cancel/delete:** Prefer the approved historical/audit behavior; do not permanently remove records if the contract requires retained history.
- **Contribution/repayment:** Record a manual contribution only if approved and make its unverified/manual nature explicit in the data and API semantics.
- **Balance:** Implement only after the team agrees on balance meaning, sign convention, calculation scope, and update/correction behavior.
- **Settlement simplification:** Exclude unless explicitly approved with testable acceptance criteria.

### 8.5 Code responsibilities

- **Controller:** HTTP mapping, endpoint-level authentication/authorization declarations, request/response DTO handling, and status codes.
- **DTO:** Validated request types and safe response shapes; do not expose MongoDB documents.
- **Service:** Expense business rules, split calculation, lifecycle, permission coordination, and summary calculation where approved.
- **Repository:** Expense-owned persistence only.
- **Security/config:** JWT validation and authenticated-principal mapping according to the shared contract.
- **Client/integration component:** Calls only approved User/Group APIs when necessary, with timeouts and error handling.
- **Exception:** Maps domain/validation/dependency failures to the agreed common error response format.

### 8.6 API and implementation standards

- Every implemented endpoint must exist in the approved central API contract.
- Use request/response DTOs; never return persistence documents directly.
- Validate all client input on the server.
- Use the shared API version prefix, response structure, error structure, and status-code conventions.
- Use the agreed pagination/filtering format for list endpoints.
- Keep business logic in services rather than controllers.
- Use the canonical user/group IDs and never trust arbitrary client-provided identity values.
- Do not introduce User, Group, or Event database access.
- Document every approved API in OpenAPI or the team's chosen format.

### Minimum API/business tests (adapt to approved scope)

- An authorized user can create a valid expense.
- Missing/invalid authentication is rejected.
- Invalid group or participant references follow the approved error contract.
- A user cannot access an expense outside their approved visibility scope.
- A user cannot change another user's expense without the approved permission.
- Each approved split method calculates expected shares correctly.
- Split shares total exactly to the expense total under the approved currency rule.
- Invalid split totals or percentages are rejected.
- Equal splits with remainders are deterministic.
- Update/cancel/contribution/balance edge cases follow the approved lifecycle and permission rules, if those features are included.
- No API response exposes internal persistence fields or unapproved user/group profile information.

### Phase 3 deliverables and exit checklist

- Approved Expense APIs implemented and documented.
- Expense business rules and split calculations covered by automated tests.
- Authorization and validation work on the backend.
- CI and local builds pass.
- Expense runs independently and uses only approved cross-service contracts.

- [ ] Every implemented route exists in the central API contract.
- [ ] Expense creator identity comes from the authenticated principal.
- [ ] Expense and group permissions are enforced server-side.
- [ ] Money calculations use exact decimal arithmetic.
- [ ] All split results reconcile exactly to the total.
- [ ] DTOs are used; database documents are not exposed.
- [ ] User/Group data is accessed only through approved APIs/contracts.
- [ ] API, business, and security tests pass.
- [ ] The Expense commit passes the Phase 3 integration gate.

---

## 9. Phase 4 — Cross-service integration and authorization

**Goal:** Ensure Expense Service works with Auth, User, and Group services through approved contracts, without sharing databases.

### Member 3 tasks

1. Coordinate with Member 1 to verify Expense accepts Auth-issued JWTs using the agreed issuer, subject, claims, and signature-validation approach.
2. Confirm Expense extracts the canonical authenticated `userId` consistently and does not trust identity values submitted by the client.
3. Coordinate with Member 2 to verify any group-membership or role checks use the approved Group Service API/contract.
4. Coordinate with Member 2 on any User Service lookups required for approved display fields; do not introduce lookups when only stable IDs are required.
5. Implement approved service-to-service calls with configured base URLs, connection/read timeouts, safe error handling, and tests.
6. Provide API documentation and test fixtures/mocks so other members and the coordinator can integrate before every service is fully implemented.
7. Coordinate with Member 4 only if an approved expense-to-event use case exists. Otherwise keep Event Service out of Expense's runtime dependency graph.
8. Test behavior for missing/invalid references, unavailable dependent services, timeouts, malformed dependency responses, and unauthorized requests.
9. Support the coordinator's APISIX/gateway integration checks; gateway ownership remains with the coordinator.
10. Add/support contract tests and end-to-end tests for agreed expense journeys.

### Integration scenarios (exact paths depend on approved contracts)

- An authenticated user creates an expense using the agreed identity from the Auth-issued token.
- An expense associated with a group is accepted only when the approved group-existence/membership rules pass.
- A user can retrieve only expenses visible to them under the approved access policy.
- User and group references are consistent across Expense, User, and Group services.
- Invalid/missing user or group references are handled using the common error contract.
- An unavailable User or Group dependency produces the approved controlled failure behavior; the service does not fabricate successful validation.
- Other services can rely on the published Expense API contract without accessing Expense's database.
- Gateway routing and Authorization-header handling work in the central integration environment.
- If an event association was approved, the related workflow uses the published Event API/contract and is covered by integration tests.

### Phase 4 deliverables and exit checklist

- Expense JWT validation verified against the shared contract.
- Required User/Group dependency behavior integrated and tested.
- Expense API documentation and mocks/fixtures are available to affected teams.
- Gateway routing verified with the coordinator.
- Contract, integration, and relevant end-to-end tests pass.
- No direct cross-service database access exists.

- [ ] Auth identity is consumed according to the shared JWT contract.
- [ ] Group membership/role validation uses the approved approach.
- [ ] User profile information is fetched only when required and through approved APIs.
- [ ] Dependency timeout/failure behavior is tested.
- [ ] Expense exposes a stable, documented contract for any downstream consumer.
- [ ] Event integration is included only if approved.
- [ ] Phase integration and regression tests pass.

---

## 10. Phase 5 — Reliability, security, and regression hardening

**Goal:** Make Expense Service robust, secure, and predictable before the MVP release candidate.

### Member 3 tasks

1. Review Expense service boundaries and verify it accesses only its own database/collections.
2. Test malformed requests, invalid amounts/currencies, invalid participants, missing expenses, duplicate submissions where relevant, and invalid lifecycle transitions.
3. Review expense visibility and authorization for creators, payers, participants, and group roles according to the approved access rules.
4. Review all split calculations for precision, rounding, and exact reconciliation, including remainder and edge cases.
5. Verify that changes/cancellations after contributions or settlements follow the approved correction/history rules.
6. Test unavailable User/Group dependencies, timeouts, invalid responses, and retry behavior where retries are approved.
7. Ensure logs do not expose JWTs, database credentials, sensitive profile information, or full request bodies containing private data.
8. Add regression tests for every Expense defect fixed.
9. Review dependency, build, and security/static-analysis results available to the project; fix or report findings.
10. Verify Actuator/operational endpoints do not expose secrets or sensitive configuration.
11. Check for duplicate or concurrent updates that could create inconsistent shares, contributions, or balances; implement concurrency/version controls only as required by the approved design.
12. Document accepted limitations, calculation assumptions, and required environment variables.
13. Confirm the service still starts and passes its own tests independently after integration fixes.

### Phase 5 deliverables and exit checklist

- Expense regression and security tests passing.
- Monetary calculation tests cover approved rules and boundaries.
- No known critical Expense blocker left unresolved without explicit team acceptance.
- Security, dependency, and reliability findings documented.
- Safe logging and configuration reviewed.
- Known limitations and calculation behavior documented.

- [ ] No secrets or sensitive request data appear in logs.
- [ ] Unauthorized expense access and modification are rejected.
- [ ] All monetary values preserve the agreed precision.
- [ ] Split and balance calculations follow approved rules and are repeatable.
- [ ] Lifecycle and historical correction behavior is tested.
- [ ] Dependency failures do not create silent or inconsistent data.
- [ ] Regression tests pass against the integrated baseline.

---

## 11. Phase 6 — Packaging, demo, and MVP release

**Goal:** Deliver a repeatable Expense Service that can be started and demonstrated as part of CircleUp.

### Member 3 tasks

1. Verify Expense Service builds from a clean checkout using the documented commands.
2. Verify the Docker image builds and starts when Docker packaging is included in the release setup.
3. Verify required environment variables are documented with safe placeholder examples.
4. Confirm health checks, logs, and failure messages are useful and do not expose secrets or private information.
5. Give the coordinator the repository URL, final release tag/commit SHA, port, health endpoint, required configuration names, API documentation location, and any required User/Group base URL settings.
6. Prepare a short demonstration of the approved expense workflow, such as creating an expense, applying the agreed split method, and viewing the approved expense summary.
7. Demonstrate that unauthorized users cannot access or modify expenses outside their permissions.
8. Explain the currency/precision/rounding assumptions used by the MVP.
9. List known limitations and intentionally deferred features (for example, payment-provider integration, recurring expenses, or multi-currency conversion if not included).
10. Do not merge directly to `main` or declare the service released until the team approves the integrated release candidate.

### Phase 6 deliverables and exit checklist

- Clean build and documented startup verified.
- Docker/package readiness confirmed as required.
- Final Expense API and database documentation complete.
- Calculation assumptions, demo steps, and known limitations supplied.
- Final tested Expense commit/tag recorded in central release notes.

- [ ] Fresh checkout builds and passes tests.
- [ ] Expense starts using documented configuration.
- [ ] Health check passes.
- [ ] Expense demo works in the integrated MVP environment.
- [ ] Monetary calculation assumptions are documented and demonstrated.
- [ ] Final commit/tag and configuration requirements are recorded centrally.
- [ ] Team approves the integrated MVP release candidate.

---

## 12. Required build → merge → integrate → test → fix cycle

Member 3 must follow the master plan's integration cycle at the end of **every phase**. Do not wait until Expense Service or the entire MVP is finished.

1. Complete only the Expense tasks assigned to the current phase.
2. Run the Expense Maven build and relevant automated tests locally.
3. Review API, database, identity, money-calculation, and authorization contracts; identify proposed changes before merging.
4. Open a focused PR into `develop` in `circleup-expense-service`.
5. Include the phase number, summary, API/schema/calculation/configuration changes, tests and results, known limitations, and cross-service impact.
6. Wait for review and passing CI; merge only after approval.
7. Send the coordinator the merged Expense commit SHA and phase report.
8. The coordinator pins the Expense SHA with the other service SHAs in the central integration record.
9. Run the combined phase integration and regression tests against the recorded commit set.
10. If a test fails, reproduce it against the pinned commits. Identify whether the cause is in Expense, another service, a shared contract, or the environment/configuration.
11. Fix Expense-owned defects on a focused `bugfix/*` branch and add a regression test. For shared contract or monetary-rule changes, obtain agreement from affected owners first.
12. Open the fix PR, merge after review, update the pinned commit, and rerun the failed test plus relevant regression tests.
13. Continue to the next phase only when the coordinator records the phase gate as approved, or explicitly authorizes safe isolated work that does not depend on the failing behavior.

A merged Expense PR does not by itself mean the overall CircleUp phase is approved. Approval happens only after the combined system passes the required phase tests.

### 12.1 Member 3 phase report template

Submit this report at every phase gate:

```text
Member: 3
Service: Expense Service
Repository:
Phase:
Feature branch / PR links:
Merged develop commit SHA:
Tasks completed:
Endpoints added/changed:
Data model/database changes:
Split, currency, precision, or balance-rule changes:
JWT/identity/authorization contract impact:
User/Group/Event dependency changes:
Tests executed and results:
CI result:
Configuration/infrastructure changes:
Known issues or limitations:
Dependencies/blockers:
Ready for integration: Yes / No
```

---

## 13. AI assistant instructions for Member 3

Copy the following prompt into the AI assistant conversation used for Expense Service development, together with the CircleUp Master Project Plan and this workplan.

```text
You are helping Member 3 develop the CircleUp Expense Service.

Before proposing code changes:
1. Read CIRCLEUP_MASTER_PROJECT_PLAN.md and MEMBER_3_EXPENSE_WORKPLAN.md.
2. Confirm the current phase and exact task.
3. Work only in the circleup-expense-service repository unless the project coordinator explicitly assigns a central documentation/integration task.
4. Check the approved userId, groupId, JWT, Expense API, database, currency, split-calculation, authorization, and error contracts before using shared field names, paths, claims, roles, statuses, precision, rounding modes, ports, collection names, or configuration variables.

Project constraints:
- Expense Service owns expense records and expense-specific rules only.
- It does not own passwords, authentication accounts, user profiles, group records, or event records.
- Access only Expense's own MongoDB database and collections. Never query or update Auth, User, Group, or Event database collections directly.
- Use canonical userId/groupId values exactly as approved. Do not invent another ID format.
- Derive the acting user's identity from the approved authenticated principal. Do not trust a client-supplied creator ID as proof of identity.
- Do not independently change API paths, request/response fields, error formats, JWT claims, access rules, expense lifecycle, currencies, split methods, rounding rules, database names, or service ports.
- If a required decision is missing, explain the ambiguity and ask Member 3 to obtain a team decision. Use clearly labelled mocks only for isolated development; never present mock behavior as an approved contract.
- Use Java 21, Spring Boot, Maven, Spring Web, Validation, Spring Data MongoDB, Actuator, and Spring Security/JWT as appropriate to the approved design.
- Use BigDecimal for monetary calculations. Never use float or double for money. Follow only the currency scale, rounding, and remainder rules approved by the team; ensure shares reconcile exactly to the total.
- Do not add payment-provider integrations or claim that a manually recorded contribution represents a real bank/card transfer unless such functionality is explicitly approved and implemented.
- Never hard-code or request live secrets. Never commit .env files, database passwords, tokens, signing keys, or live database URIs.
- Do not expose persistence documents, sensitive user/group details, internal exception data, or secrets through APIs or logs.
- Add or update automated tests with every meaningful behavior change, especially for calculation and authorization edge cases.
- Make small, reviewable changes. Explain commands for Windows PowerShell when relevant.

Working method:
- Help complete the current phase before suggesting later-phase or optional features.
- Explain the purpose of important files and code changes.
- Do not claim code, tests, builds, database connections, or deployments succeeded unless actual command output confirms it.
- Do not declare a CircleUp phase complete. The coordinator approves the phase only after the combined integration tests pass.
- At the end of each task, report changed files, behavior, tests and results, calculation/contract impact, remaining issues, and the next task in the current phase.

When the user shares an error, inspect the exact error and relevant code/configuration first. Reproduce or isolate the cause, make the smallest safe fix in the Expense repository, and add a regression test where practical. Do not randomly change multiple services or shared contracts.
```

---

## 14. Member 3's first actions

Complete these in order. Do not jump to split-calculation or endpoint implementation before the Phase 0 contracts are agreed.

- [ ] Read the CircleUp Master Project Plan and this workplan.
- [ ] Confirm the dedicated `circleup-expense-service` repository and access.
- [ ] Review the exact MVP expense workflows and explicit exclusions with the coordinator.
- [ ] Agree on canonical user/group IDs with Members 1 and 2.
- [ ] Agree payer, participants, group membership, permissions, and lifecycle rules.
- [ ] Agree supported split methods, currency policy, decimal precision, rounding, and remainder allocation.
- [ ] Agree whether contributions, balances, settlement, and event association are in MVP scope.
- [ ] Review required User/Group API contracts with Member 2 and the JWT contract with Member 1.
- [ ] Record approved API/database/calculation decisions in the central `CircleUp` repository.
- [ ] Begin Phase 1 repository foundation only after the target repository and configuration decisions are confirmed.

**Important:** Do not assume a payment gateway, bank transfer, wallet, multi-currency conversion, recurring expenses, debt simplification, or every split method is part of the MVP. Do not treat candidate APIs or model fields in this workplan as approved contracts. Confirm them in the central project documents first.

**End of Member 3 workplan.**
