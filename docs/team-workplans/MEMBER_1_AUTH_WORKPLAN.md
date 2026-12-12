# CircleUp — Member 1 Auth Service Workplan

**Owner:** Member 1  
**Service:** Auth Service  
**Target repository:** `circleup-auth-service`  
**Shared source of truth:** `docs/team-workplans/CIRCLEUP_MASTER_PROJECT_PLAN.md`  
**Status:** Working plan. Shared authentication contracts must be approved in Phase 0 before dependent implementation begins.

---

## 1. Purpose and how to use this plan

This document gives Member 1 and their AI assistant a complete phase-by-phase plan for designing, building, testing, integrating, and delivering the CircleUp Auth Service. It must always be used together with the CircleUp Master Project Plan.

The master plan controls project-wide architecture, repository rules, phase gates, and integration procedures. This document explains Member 1's responsibilities and deliverables within those rules. If the documents conflict, stop and ask the project coordinator to resolve the conflict. Do not silently choose a design or change a shared contract.

## 2. CircleUp and the Auth Service mission

CircleUp is a group-first social networking platform. Its MVP includes users, groups, shared expenses, and events, supported by authentication.

The Auth Service proves who a user is and issues or validates authentication credentials according to the team-approved contract. It provides a stable user identity reference that the other services can use.

### 2.1 Member 1 owns

- Authentication account credentials and credential-related data.
- Registration and login logic, as approved in the API contract.
- Password hashing and password verification.
- Access-token creation and agreed token-validation support.
- Refresh-token/session handling, if included in the approved scope.
- Logout/revocation behavior, if included in the approved scope.
- Authentication-specific validation, security configuration, and error handling.
- Auth-specific tests, documentation, and deployment configuration.

### 2.2 Member 1 does not own

- User profile details such as display name, biography, or avatar (User Service owns these).
- Group records, memberships, or group roles (Group Service owns these).
- Expense and contribution records (Expense Service owns these).
- Event and RSVP records (Event Service owns these).
- The overall API Gateway configuration or central integration environment.
- Any other member's repository or database collections.

Auth may store the minimum account information required for authentication, such as a normalized login identifier and password hash. It must not become a second User Service.

### 2.3 Service boundary

Auth accesses only its own database and collections. Other services must not read Auth's MongoDB collections directly. They use the agreed JWT validation method or an explicitly approved Auth API. Auth must not directly query another service's database.

## 3. Repository and current project transition

The master plan assigns each independently deployable service its own repository. Member 1's target repository is `circleup-auth-service`.

The existing Spring Boot Auth starter currently lives in the central repository at:

```text
services/auth-service/
```

Treat this as the existing starter copy. Do not delete it or maintain two competing implementations. The coordinator should agree on the migration point. When the dedicated repository is ready:

1. Migrate/copy the existing project, preserving source, build files, tests, and safe documentation.
2. Verify that the dedicated repository builds and tests successfully.
3. Commit and push the initial code to `circleup-auth-service`.
4. Record the repository commit SHA in the central integration documentation.
5. Only after the dedicated copy is verified and the team agrees, remove or archive the old central-repository copy in a reviewed change.

Never migrate `.env` files, passwords, tokens, private keys, or live connection strings.

### 3.1 Branch rules

Inside `circleup-auth-service`, use:

- `main`: stable/release-ready code.
- `develop`: shared integration branch for Auth.
- `feature/phase-N-short-description`: phase feature work.
- `bugfix/phase-N-short-description`: focused defect fixes.

Create feature/bugfix branches from the latest `develop`. Open PRs into the Auth repository's `develop`. Do not push unfinished work directly to `main`, and do not force-push shared branches.

## 4. Technology and implementation standards

Use the technology direction in the master plan:

| Area | CircleUp direction for Auth |
|---|---|
| Language | Java 21 |
| Backend | Spring Boot |
| Build | Maven |
| Security | Spring Security |
| Password hashing | BCrypt via a supported Spring Security password encoder |
| Database | MongoDB Atlas for shared development; local test options as agreed |
| API style | REST; planned `/api/v1` prefix pending team confirmation |
| Health checks | Spring Boot Actuator |
| Packaging | Docker when required by the phase/integration setup |
| CI | GitHub Actions |

The existing starter was generated with Maven, Java 21, and dependencies including Spring Web, Spring Security, Spring Data MongoDB, Validation, and Actuator. Keep dependencies purposeful; do not add libraries without a requirement.

### 4.1 Existing local setup notes

The existing local Auth setup has used port `8081` as a proposed development port. Confirm the final port with the coordinator in Phase 0 before publishing it in gateway or integration configuration.

The MongoDB Atlas project/cluster and an Auth-specific database user were prepared previously, with `circleup_auth` as the intended database. The Auth application's Atlas connection has not yet been verified by a successful connection test. Do not report it as working until the test passes.

### 4.2 Configuration and secrets

- Read secrets and environment-specific values from environment variables or the agreed container secret/configuration mechanism.
- Never hard-code credentials, JWT signing secrets, private keys, database passwords, or production tokens.
- Never commit `.env` or personal secret files. Commit `.env.example` with placeholder names only.
- Spring Boot does not automatically load a `.env` file merely because it exists. Docker Compose must pass variables into containers; local execution should use OS environment variables or another team-approved mechanism.
- Do not paste live credentials into AI chats, commits, screenshots, logs, or reports.

Candidate variable names include `MONGODB_URI`, `JWT_ISSUER`, and the agreed signing-key configuration. The team must confirm names and never commit real values.

---

## 5. Phase 0 — Team alignment and authentication contract baseline

**Goal:** Agree on Auth's public behavior and security contract before other services depend on it.

### Member 1 tasks

1. Read the Master Project Plan and this workplan.
2. Confirm repository ownership and the transition from `services/auth-service` to `circleup-auth-service` with the coordinator.
3. Review the proposed Auth endpoints with the coordinator and affected service owners.
4. Document how Auth identifies a user across CircleUp. This ID must match the team's canonical user-ID decision.
5. Agree on JWT claims, token validation requirements, issuer, expiry, and signing/verification approach.
6. Agree with the User Service owner on registration's relationship with profile creation. Auth owns credentials; User Service owns profile data. Decide which component/orchestration flow creates the profile and how partial failures are handled.
7. Agree whether refresh tokens, logout/revocation, forgot-password, email verification, and account suspension/status are in MVP scope.
8. Agree on the Auth database/collections, service port, environment variable names, API response format, error format, and public/protected endpoint rules.
9. Record decisions in the central architecture/API documents. Important decisions must not exist only in chat.

### 5.1 Decisions that must be recorded

| Decision | Questions to resolve with the team |
|---|---|
| User identity | What is the canonical user ID format? Which service creates it? How is it shared with User Service? |
| Login identifier | Is email the login identifier? Is it unique case-insensitively? Is email verification required? |
| JWT issuer/subject | What is the issuer? What exactly does the `sub` claim represent? |
| JWT claims | Which claims are required (for example, subject, issuer, issued-at, expiry, and approved roles/scopes)? |
| Token lifetime | What are the access-token and, if used, refresh-token lifetimes? |
| Signing and validation | Shared secret or public/private key approach? How are keys configured/rotated? How do other services validate tokens? |
| Refresh/logout | Are refresh tokens persisted? How are they rotated and revoked? What does logout guarantee? |
| Registration/profile flow | Does Auth call User Service, does a coordinator call both, or is an approved event flow used? How are partial failures handled? |
| Password recovery | Is forgot-password in MVP? What expiry, one-time-use, and delivery mechanism are required? |
| Error contract | What response shape/status codes are used for duplicate account, invalid credentials, expired token, and validation errors? |
| Service setup | Confirm Auth port, database, collection names, and configuration variable names. |

### 5.2 Proposed endpoints for contract review

These are proposals based on the initial Auth design, **not final contracts**. Implement only after each endpoint is approved and recorded centrally.

| Proposed endpoint | Purpose | Decision required |
|---|---|---|
| `POST /api/v1/auth/register` | Register an account | Request/response fields, duplicate handling, profile-creation flow |
| `POST /api/v1/auth/login` | Authenticate credentials and issue tokens | Login identifier, token response, failure behavior |
| `POST /api/v1/auth/refresh` | Obtain a new access token | MVP inclusion, rotation, and revocation rules |
| `POST /api/v1/auth/logout` | End/revoke an authentication session | MVP inclusion and revocation guarantee |
| `GET /api/v1/auth/me` | Return authenticated identity information | Whether needed and which minimal fields it returns |
| `POST /api/v1/auth/forgot-password` | Start password recovery | MVP inclusion, delivery mechanism, and security behavior |

### Phase 0 deliverables and exit checklist

- Auth API contract reviewed and recorded centrally.
- JWT contract reviewed and recorded centrally.
- User identity and registration/profile-creation flow agreed.
- Auth data ownership and database/collection plan documented.
- Target repository and port/configuration decisions confirmed.
- Open questions and owners recorded.

- [ ] Member 1 understands Auth's ownership and boundaries.
- [ ] Canonical user ID and JWT claims are approved.
- [ ] Other service owners understand how they will authenticate requests.
- [ ] Registration/profile flow is documented.
- [ ] MVP authentication endpoints and optional features are agreed.
- [ ] No unresolved decision blocks Phase 1.

---

## 6. Phase 1 — Auth repository and service foundation

**Goal:** Auth builds, starts, tests, and reports healthy status independently.

### Member 1 tasks

1. Prepare the dedicated `circleup-auth-service` repository and migrate the existing Spring Boot starter as agreed in Section 3.
2. Confirm Java 21 and Maven Wrapper are present and working.
3. Keep or establish a clear package layout, adapting names to the actual project where appropriate:

```text
src/main/java/com/circleup/auth/
├── config/
├── controller/
├── dto/
├── model/
├── repository/
├── service/
├── security/
├── exception/
└── AuthServiceApplication.java

src/main/resources/
└── application.properties

src/test/java/com/circleup/auth/
```

4. Set application name and the locally agreed server port.
5. Add an Actuator health endpoint and verify the application starts.
6. Configure environment-based application properties; do not commit secret values.
7. Add a README with prerequisites, build/test/run commands, required configuration names, health-check path, and service scope.
8. Verify `.gitignore` covers `.env`, build output, IDE files, logs, and generated files.
9. Add a GitHub Actions workflow for Maven build and tests.
10. Add/verify application context tests and the Maven build.
11. Add a Dockerfile when required by the agreed Phase 1 integration setup, while keeping local execution working.

### Useful commands (Windows PowerShell)

Run these from the Auth repository root. Use the actual wrapper name present in the repository.

```powershell
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
.\mvnw.cmd clean verify
```

Do not claim a command passed unless its output confirms success.

### Phase 1 deliverables and exit checklist

- Dedicated Auth repository created and initial code pushed.
- Service compiles and tests pass locally and in CI.
- Service starts independently and its health endpoint responds successfully.
- README and safe configuration example are present.
- No credentials or `.env` files are committed.
- Integration record includes the Auth repository commit SHA.

- [ ] Maven tests pass.
- [ ] `clean verify` passes.
- [ ] Application starts without the whole CircleUp system.
- [ ] Health endpoint responds successfully.
- [ ] CI build passes on the PR.
- [ ] Configuration and README are understandable to another team member.
- [ ] Dedicated-repository migration is verified; the old copy is not edited in parallel.

---

## 7. Phase 2 — Auth data model and persistence

**Goal:** Implement only authentication-owned data and verify persistence.

### 7.1 Candidate data model

The exact fields and collection names must be reviewed against the Phase 0 decisions and central database design. This is a starting point, not permission to diverge from an approved schema.

**Auth account — candidate fields:**
- Internal document ID and canonical CircleUp `userId` reference, using the agreed ID strategy.
- Normalized login identifier (for example, normalized email), if email is the approved login method.
- Password hash (never plaintext or reversibly encrypted password).
- Account status required by the approved authentication rules.
- Created and updated timestamps.

**Refresh session/token record — only if refresh-token persistence is approved:**
- Session/document ID and canonical user ID.
- Secure token hash or equivalent non-replayable stored representation; never store raw refresh tokens unless the team explicitly approves a secure design.
- Expiry, creation, last-used, and revocation metadata required by the rotation/revocation contract.

**Password reset record — only if password recovery is approved:**
- User reference, securely stored reset-token representation, expiry, used/consumed status, and creation time.

Do not store user profile data, group information, expense data, or event data in Auth.

### Member 1 tasks

1. Confirm collection names and fields with the central database design before implementation.
2. Implement Spring Data MongoDB document classes and repositories for approved Auth collections only.
3. Add unique indexes/constraints for approved unique login identifiers and other required fields.
4. Normalize identifiers consistently before saving and looking them up, following the approved rule.
5. Configure MongoDB access with the Auth-specific least-privilege database user.
6. Verify database connectivity from the Auth application using environment configuration.
7. Add repository/persistence tests using a controlled test database or approved test setup; do not run destructive tests against shared data.
8. Document field meaning, validation, indexes, and ownership.

### Phase 2 deliverables and exit checklist

- Approved Auth MongoDB models and repositories.
- Database connection confirmed in the intended development environment.
- Persistence tests for save, lookup, uniqueness, and relevant invalid cases.
- Database design documentation updated.
- Evidence that Auth accesses only its own database/collections.

- [ ] Models match the approved database design.
- [ ] Unique and required-field constraints work.
- [ ] Passwords are stored only as BCrypt hashes, never plaintext.
- [ ] Persistence tests pass.
- [ ] Database connection works without hard-coded credentials.
- [ ] No cross-service collection access exists.
- [ ] Integrated phase tests pass with the recorded service commit set.

---

## 8. Phase 3 — Core authentication business logic and APIs

**Goal:** Implement the approved Auth API contract with service-layer logic and meaningful automated tests.

### 8.1 Registration

When registration is approved for MVP:

- Validate the request at the API boundary using DTO validation.
- Normalize the login identifier consistently.
- Check for an existing account and return the agreed duplicate-account error without exposing sensitive account data.
- Hash the password using BCrypt before persistence.
- Create the authentication account and canonical user identity according to the approved identity-creation rule.
- Trigger or coordinate User Service profile creation only through the approved registration flow.
- Handle partial failure in the agreed way; do not invent a cross-service transaction or silently leave inconsistent accounts.
- Never return a password hash or sensitive persistence fields.

### 8.2 Login

When login is approved for MVP:

- Validate the request.
- Find the account using the approved normalized identifier.
- Verify the submitted password against the stored BCrypt hash.
- Return the approved authentication failure behavior for an unknown account or wrong password, avoiding account enumeration where appropriate.
- Check account status according to the approved rules.
- Issue tokens with the approved issuer, subject, claims, and expiry.
- Never log passwords or tokens.

### 8.3 Access-token and refresh-token behavior

- Implement only the agreed JWT algorithm, claims, issuer, subject, and expiry rules.
- Do not invent roles, permissions, or claims that other services have not agreed to consume.
- Keep signing material in secure configuration; never commit it.
- Implement refresh rotation, persistence, expiry, replay detection, and revocation only according to the approved design.
- Ensure expired, malformed, incorrectly signed, or revoked tokens fail as specified.

### 8.4 Logout and password recovery

Implement logout and password recovery only if confirmed as MVP scope. Follow the approved session-revocation and password-reset contracts. Reset tokens must be short-lived, single-use, and handled securely according to the approved design. Do not invent email/SMS providers or commit real provider credentials.

### 8.5 Code responsibilities

- **Controller:** HTTP endpoints, request/response DTOs, status codes.
- **DTO:** validated input and safe output shapes.
- **Service:** registration/login/token/session business logic.
- **Repository:** Auth-owned persistence only.
- **Security/config:** Spring Security filter chain, password encoder, JWT components, and security properties.
- **Exception:** mapping to the shared error response format.

Do not expose MongoDB documents directly from controllers.

### Member 1 tasks

1. Implement each approved endpoint according to the centrally recorded contract.
2. Add request and response DTOs with validation.
3. Implement service-layer business logic.
4. Configure Spring Security so public and protected endpoints match the approved access rules.
5. Implement JWT creation and validation support according to the shared contract.
6. Implement account/session persistence required by approved features.
7. Add consistent error handling and safe error messages.
8. Update Auth API/OpenAPI documentation.
9. Add unit tests, controller/API tests, and repository tests for important success and failure paths.
10. Keep each feature on a focused branch and submit a reviewed PR.

### Minimum test scenarios (adapt to approved scope)

- Valid registration succeeds.
- Invalid registration input is rejected.
- Duplicate login identifier follows the agreed error contract.
- Password is stored as a BCrypt hash and is never returned by an endpoint.
- Valid login succeeds and returns the agreed token response.
- Invalid login is rejected safely.
- Expired/invalid token is rejected.
- Protected endpoint rejects a missing or invalid token.
- Valid token identifies the expected canonical user ID.
- Refresh/logout/recovery behaviors are tested if included in MVP.
- User Service profile-creation failure follows the documented failure/retry/compensation rule, if Auth participates in that flow.

### Phase 3 deliverables and exit checklist

- Approved Auth endpoints implemented.
- API documentation/OpenAPI matches the implementation.
- Automated tests cover success, validation, security, and expected failure cases.
- CI is green and local build passes.
- Auth is independently runnable and demonstrable.

- [ ] Every implemented route exists in the approved API contract.
- [ ] No unapproved route or JWT claim has been added.
- [ ] Controllers do not expose database documents or password hashes.
- [ ] Password hashing and verification behave correctly.
- [ ] Token claims and expiry match the shared JWT contract.
- [ ] API and security tests pass.
- [ ] The Auth commit passes the Phase 3 integration gate.

---

## 9. Phase 4 — Gateway and cross-service integration

**Goal:** Ensure the other CircleUp services can identify authenticated users consistently without accessing Auth's database.

### Member 1 tasks

1. Provide the approved JWT contract and validation instructions to the coordinator and all service owners.
2. Coordinate with the User Service owner on registration/profile creation and canonical user identity.
3. Verify that a valid Auth-issued token can be validated by the agreed downstream method.
4. Verify that downstream services reject missing, expired, malformed, or invalidly signed tokens as specified.
5. Ensure token subject/identity fields are interpreted consistently by User, Group, Expense, and Event services.
6. Coordinate with the gateway owner on forwarding the `Authorization` header and routing Auth endpoints; do not take ownership of unrelated gateway configuration.
7. Handle dependency failures according to the agreed error contract. Do not make other services depend on direct database access.
8. Add or support contract and integration tests for authentication flows.

### Integration scenarios

- Client registers through the agreed system flow and the correct user identity is established.
- Client logs in and receives a valid token.
- Client calls a protected endpoint through the gateway with the token.
- Downstream service resolves the canonical user identity from the agreed token claim.
- Missing, expired, or invalid tokens are rejected consistently.
- A user cannot gain another user's identity by altering request data; services use authenticated identity and their own authorization rules.
- Logout/refresh behavior works across the system if included in MVP.

### Phase 4 deliverables and exit checklist

- Auth-to-User registration flow integrated and tested, if applicable.
- Gateway routes and Authorization-header behavior verified with the coordinator.
- Downstream token-validation contract verified.
- Cross-service authentication integration tests pass.
- No service reads Auth's MongoDB collections directly.

- [ ] Auth-issued tokens work with the approved validation approach.
- [ ] Affected services interpret user identity consistently.
- [ ] Protected routes reject invalid authentication.
- [ ] Gateway routing/headers work in the integration environment.
- [ ] Registration consistency behavior is tested.
- [ ] Phase integration and regression tests pass.

---

## 10. Phase 5 — Reliability, security, and regression hardening

**Goal:** Reduce Auth security and reliability risks before the MVP release candidate.

### Member 1 tasks

1. Review authentication boundaries, token handling, password storage, and secret configuration.
2. Ensure passwords, raw tokens, signing keys, and database credentials are not written to logs or error responses.
3. Verify safe behavior for malformed requests, invalid credentials, duplicate registration, expired tokens, and unavailable persistence dependencies.
4. Review refresh-token rotation/revocation behavior if applicable.
5. Review password-reset behavior if applicable.
6. Confirm account-status checks and authorization assumptions match approved requirements.
7. Add regression tests for every fixed Auth defect.
8. Review dependency and security/static-analysis results available to the project; fix or report findings.
9. Verify health and operational endpoints do not expose sensitive information.
10. Document accepted limitations and security-related configuration requirements.

### Phase 5 deliverables and exit checklist

- Auth regression/security test suite passing.
- No known critical Auth blocker left unresolved without explicit team acceptance.
- Security findings and fixes documented.
- Safe logging and configuration reviewed.
- Updated service documentation and known limitations.

- [ ] No secrets or sensitive credentials appear in logs or responses.
- [ ] Passwords are hashed and never recoverable from stored values.
- [ ] JWT validation and expiry behavior are tested.
- [ ] Refresh/revocation/reset features are tested if implemented.
- [ ] Security/build checks pass or findings are documented and accepted.
- [ ] Regression tests pass against the integrated baseline.

---

## 11. Phase 6 — Packaging, demo, and MVP release

**Goal:** Deliver a repeatable Auth Service that can be started and demonstrated as part of CircleUp.

### Member 1 tasks

1. Verify the Auth Service builds from a clean checkout using documented commands.
2. Verify Docker image build and startup when Docker packaging is included in the release setup.
3. Verify required environment variables are documented with safe example placeholders.
4. Confirm health checks, logs, and failure messages are usable and do not expose secrets.
5. Give the coordinator the final Auth repository URL, release tag/commit SHA, port, health endpoint, required configuration names, and API documentation location.
6. Prepare a short Auth demonstration: registration/login, token use, protected-route behavior, and any approved refresh/logout flow.
7. List known limitations and intentionally deferred features.
8. Do not merge directly to `main` or declare the service released until the team approves the integrated release candidate.

### Phase 6 deliverables and exit checklist

- Clean build and documented startup verified.
- Docker/package readiness confirmed as required.
- Final Auth API/security documentation complete.
- Demo steps and known limitations supplied.
- Final tested Auth commit/tag recorded in central release notes.

- [ ] Fresh checkout builds and passes tests.
- [ ] Auth starts using documented configuration.
- [ ] Health check passes.
- [ ] Auth demo works in the integrated MVP environment.
- [ ] Final commit/tag and configuration are recorded centrally.
- [ ] Team approves the integrated MVP release candidate.

---

## 12. Required build → merge → integrate → test → fix cycle

Member 1 must follow this cycle at the end of **every phase**, not only after the Auth Service is finished.

1. Complete only the Auth tasks assigned to the current phase.
2. Run the Auth build and relevant automated tests locally.
3. Check the API/data contracts and identify any proposed changes.
4. Open a focused PR into `develop` in `circleup-auth-service`.
5. Include the phase number, summary, changed APIs/data/configuration, tests and results, known limitations, and cross-service impact.
6. Wait for review and passing CI; merge only after approval.
7. Send the coordinator the merged Auth commit SHA and phase report.
8. The coordinator pins the Auth SHA with the other service SHAs in the central integration record.
9. Run the combined phase integration and regression tests.
10. If a test fails, help reproduce it against the recorded commit set. Identify whether it is in Auth, another service, a shared contract, or the environment.
11. Fix Auth-owned defects on a focused `bugfix/*` branch and add a regression test. For shared contract changes, obtain agreement from affected owners first.
12. Open a PR, merge after review, update the pinned commit, and rerun affected integration and regression tests.
13. Continue to the next phase when the coordinator records the phase gate as approved.

A merged Auth PR does not by itself mean the overall CircleUp phase is approved. Approval happens only after the combined system passes the required phase tests.

### 12.1 Member 1 phase report template

Submit this to the coordinator at every phase gate:

```text
Member: 1
Service: Auth Service
Repository:
Phase:
Feature branch / PR links:
Merged develop commit SHA:
Tasks completed:
Endpoints added/changed:
Data model or database changes:
JWT/security/contract changes:
Tests executed and results:
CI result:
Configuration or infrastructure changes:
Known issues or limitations:
Dependencies/blockers:
Ready for integration: Yes / No
```

## 13. AI assistant instructions for Member 1

Copy the following prompt into the AI assistant conversation used for Auth Service development, together with the Master Project Plan and this workplan.

```text
You are helping Member 1 develop the CircleUp Auth Service.

Before proposing code changes:
1. Read CIRCLEUP_MASTER_PROJECT_PLAN.md and MEMBER_1_AUTH_WORKPLAN.md.
2. Confirm the current phase and the exact task being worked on.
3. Check the approved central API, JWT, and database contracts before using shared field names, endpoint paths, claims, IDs, ports, or collection names.

Project constraints:
- Work only in the circleup-auth-service repository unless the project coordinator explicitly assigns a central documentation/integration task.
- Auth owns authentication credentials and authentication logic only. It does not own user profiles, groups, expenses, or events.
- Never access another service's MongoDB collections directly.
- Do not independently change API contracts, JWT claims, identifier formats, response/error formats, ports, or database names.
- If a required decision is missing or unclear, explain the ambiguity and ask Member 1 to obtain a team decision. For isolated development, use a clearly labelled mock only when it does not imply an approved contract.
- Use Java 21, Spring Boot, Maven, Spring Security, Spring Data MongoDB, Validation, Actuator, and BCrypt as appropriate to the approved design.
- Never hard-code or request live secrets. Never commit .env files, tokens, passwords, signing keys, or live database URIs.
- Do not expose password hashes, raw tokens, signing keys, or internal persistence documents in API responses or logs.
- Add or update automated tests with every meaningful behavior change.
- Make small, reviewable changes. Explain commands for Windows PowerShell when relevant.

Working method:
- Help complete the current phase before suggesting unrelated later-phase features.
- Explain the purpose of each important file and code change.
- Do not claim code, tests, builds, database connections, or deployments succeeded unless actual command output confirms it.
- Do not declare a phase complete. The coordinator approves phase completion after the combined integration tests pass.
- At the end of each task, summarize changed files, behavior, tests and results, contract impact, remaining issues, and the next task in the current phase.

When the user shares an error, first inspect the exact error and relevant code/configuration. Do not randomly change multiple files. Reproduce or isolate the cause, propose the smallest safe fix, and add a regression test where practical.
```

## 14. Member 1's first actions

Complete these in order. Do not jump ahead to endpoint implementation before the Phase 0 contract is agreed.

- [ ] Read the CircleUp Master Project Plan.
- [ ] Confirm with the coordinator when `circleup-auth-service` will be created and how the existing `services/auth-service` starter will be migrated.
- [ ] Review the proposed Auth endpoint list and decide which endpoints belong in the MVP.
- [ ] Complete Phase 0 JWT/user-ID/registration-flow decisions with the other affected members.
- [ ] Record approved contracts in the central `CircleUp` repository.
- [ ] Begin Phase 1 repository foundation only after the target repository and ownership are confirmed.

**Important:** The existing Spring Boot skeleton does not mean Phase 0 is complete, MongoDB connectivity is verified, or the Auth API contract is approved. Use the phase gates to verify each item explicitly.
