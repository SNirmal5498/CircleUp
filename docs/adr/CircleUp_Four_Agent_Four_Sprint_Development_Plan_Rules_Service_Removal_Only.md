# CircleUp --- Four-Agent, Four-Sprint Development Plan

**Project:** CircleUp --- Group-First Social Networking Platform\
**Delivery model:** Four developers / four independent coding agents /
four sprints\
**Architecture:** Web-first microservices\
**Primary stack:** React + TypeScript, Java 21 + Spring Boot,
PostgreSQL, NGINX, Redis, RabbitMQ, Docker\
**Document purpose:** Give each agent a clear role, workspace ownership,
sprint assignments, integration rules, and acceptance criteria while
minimizing merge conflicts.

------------------------------------------------------------------------

## 1. Project goal and scope

CircleUp brings group activities into one web application. Members can
create groups, invite friends, manage group expenses, coordinate events,
share photos and locations, receive notifications, and participate in
group calls. An Admin Portal supports platform administration and
moderation.

### In scope

-   Member Web App
-   Admin Portal
-   Authentication and authorization
-   User profiles and privacy settings
-   Group creation, invitations, membership, and roles
-   Group expense tracking, splitting, and settlements
-   Events and RSVP
-   Media uploads and albums
-   Location sharing
-   Notifications
-   Platform policy documentation, domain-level rule enforcement, and moderation reports
-   Call authorization and signaling integration
-   Docker-based local development and CI

### Out of scope for this delivery

-   Native Android/iOS applications
-   Real payment-gateway integration or actual money transfers
-   Production-scale multi-region deployment
-   Building a media SFU from scratch (use LiveKit)
-   Complex recommendation/AI features

### Important delivery principle

The team must deliver a working vertical slice early. The first four
core services are the priority:

1.  Auth Service
2.  User Service
3.  Group Service
4.  Expense Service

Supporting services are added only after the core flow is integrated and
tested. All four agents work in every sprint, but each agent owns
different folders and components.

------------------------------------------------------------------------

## 2. Final architecture baseline

The following choices are the baseline for implementation. Any change
requires a short architecture decision record (ADR), team agreement, and
an update to the relevant API contract.

  -----------------------------------------------------------------------
  Layer                               Technology / decision
  ----------------------------------- -----------------------------------
  Member and Admin frontend           React + TypeScript

  Backend                             Java 21 + Spring Boot

  API entry point                     NGINX reverse proxy / gateway

  Authentication                      Spring Security + JWT

  Persistence                         PostgreSQL

  ORM                                 Spring Data JPA + Hibernate

  Cache                               Redis (optional until measured
                                      need)

  Asynchronous messaging              RabbitMQ

  Synchronous service calls           REST initially; gRPC only where
                                      justified and agreed

  Browser real-time updates           WebSocket

  Audio/video                         WebRTC + LiveKit

  Image/object storage                S3-compatible storage; local
                                      development may use MinIO

  Containers                          Docker + Docker Compose

  CI                                  GitHub Actions

  Quality/security                    JUnit, integration tests,
                                      SonarQube/Trivy where configured

  Observability                       Structured logs;
                                      Prometheus/Grafana/OpenTelemetry as
                                      later-stage integrations
  -----------------------------------------------------------------------

**Architecture simplification for a student team:** Do not introduce
gRPC, mTLS, Valkey, or multiple cache tiers in the first sprint.
Establish reliable REST contracts, service ownership, database
boundaries, and tests first. Add advanced infrastructure only when a
concrete requirement and working implementation justify it.

### Service inventory and ownership

  -----------------------------------------------------------------------
  Service                 Primary responsibility  Owning agent
  ----------------------- ----------------------- -----------------------
  Auth Service            Registration, login,    Agent 1
                          password hashing, JWT,  
                          roles                   

  User Service            Profile, account        Agent 2
                          details, privacy        

  Group Service           Groups, invitations,    Agent 2
                          membership, group roles 

  Expense Service         Expenses, splits,       Agent 3
                          balances, settlements   

  Event Service           Events, RSVP, event     Agent 3
                          schedules               

  Platform policy coordination            Configurable            Agent 3
                          platform/group          
                          restrictions            

  Media Service           Upload metadata,        Agent 4
                          albums, media           
                          permissions             

  Location Service        Time-limited location   Agent 4
                          sharing and WebSocket   
                          updates                 

  Notification Service    In-app/email            Agent 4
                          notification            
                          orchestration           

  Report Service          User/group reports and  Agent 4
                          moderation workflow     

  Call integration        Call authorization,     Agent 4
                          room lifecycle, LiveKit 
                          token integration       
  -----------------------------------------------------------------------

**Ownership means implementation and maintenance responsibility, not
exclusive access to the whole repository.** Other agents consume a
service through its published API and must not edit its source folders.

**Domain rules decision:** There is no standalone Rules Service or `rule_service` schema. Each domain service defines and enforces its own rules: authentication/security in Auth Service (Agent 1); profile/privacy in User Service and group/membership/invitation rules in Group Service (Agent 2); expense/split/settlement rules in Expense Service and event/RSVP rules in Event Service (Agent 3); media/upload/access rules in Media Service, location-sharing/privacy rules in Location Service, notification preference/delivery rules in Notification Service, call/access/lifecycle rules in Call Service, and report/moderation policies in Report Service (Agent 4). Agent 3 coordinates the Admin Portal policy configuration UI and cross-domain policy documentation; it does not own or implement a standalone policy backend.

------------------------------------------------------------------------

## 3. Team roles and permanent workspace boundaries

Each agent has a permanent ownership boundary. Keep these boundaries for
all four sprints. This is the most important merge-conflict prevention
measure.

### Agent 1 --- Platform, Auth, Gateway and Integration Lead

**Primary role:** Platform foundation, security, API entry point,
integration and release coordination.

**Owns these paths:**

``` text
gateway/nginx/**
services/auth-service/**
platform/devops/**
docs/architecture/**
docs/adr/**
.github/workflows/**
docker-compose.yml
.env.example
```

**Responsibilities:**

-   NGINX configuration and route mapping
-   Auth Service implementation
-   JWT access/refresh token design and Spring Security configuration
-   Shared development conventions and service templates
-   Docker Compose integration and local startup instructions
-   CI workflow and repository-level quality gates
-   Architecture decision records and integration coordination
-   Final end-to-end integration and release candidate

**Must not edit:** User, Group, Expense, Event, Media, Location,
Notification, Report or Call service source code except through a
reviewed change request to the owner.

### Agent 2 --- User and Group Domain Lead

**Primary role:** User identity data after authentication and all group
lifecycle features.

**Owns these paths:**

``` text
services/user-service/**
services/group-service/**
frontend/member-web/src/features/profile/**
frontend/member-web/src/features/groups/**
frontend/member-web/src/features/invitations/**
```

**Responsibilities:**

-   User profile and privacy APIs
-   Group create/read/update/archive operations
-   Invitation lifecycle
-   Membership and group-owner permissions
-   Group member listing and role management
-   User and group domain tests
-   Feature-level frontend pages/components in owned folders

**Must not edit:** Auth Service, gateway, root Docker Compose, root
frontend routing/bootstrap, or other agents' service folders.

### Agent 3 --- Expense, Event and Platform Policy Coordination Lead

**Primary role:** Group activities, financial record workflows, and platform policy definition/coordination. No standalone Rules backend service.

**Owns these paths:**

``` text
services/expense-service/**
services/event-service/**
frontend/member-web/src/features/expenses/**
frontend/member-web/src/features/events/**
frontend/admin-portal/src/features/policies/**
```

**Responsibilities:**

-   Implement and enforce expense/event domain rules inside Expense and Event Services. Coordinate any cross-domain policy requirements with the relevant service owners; do not create a standalone Rules backend service.
-   Expense creation and editing
-   Equal, fixed/custom and percentage split calculations
-   Balance summaries and settlement records (recordkeeping only)
-   Event creation, RSVP and scheduling
-   Define expense/event policies and coordinate cross-domain policy requirements with the owning service agents; do not create a standalone Rules backend
-   Financial calculation tests and domain integration tests
-   Feature-level frontend pages/components in owned folders

**Must not edit:** Auth, User, Group, gateway, root frontend
routing/bootstrap, or other agents' service folders.

### Agent 4 --- Collaboration, Media and Supporting Services Lead

**Primary role:** Real-time collaboration and supporting platform
capabilities.

**Owns these paths:**

``` text
services/media-service/**
services/location-service/**
services/notification-service/**
services/report-service/**
services/call-service/**
infrastructure/**
frontend/member-web/src/features/media/**
frontend/member-web/src/features/location/**
frontend/member-web/src/features/notifications/**
frontend/member-web/src/features/calls/**
frontend/admin-portal/src/features/reports/**
```

**Responsibilities:**

-   Media metadata and upload integration
-   Time-limited location sharing and WebSocket updates
-   Notification creation and delivery integration
-   User/group reporting workflow
-   LiveKit room/token integration and call lifecycle
-   Local infrastructure configuration (Redis, RabbitMQ, MinIO, LiveKit)
-   Supporting service tests and feature-level frontend components

**Must not edit:** Root Docker Compose, NGINX routes, root frontend
routing/bootstrap, Auth/User/Group/Expense/Event/platform policy backend/service source folders.
Request Agent 1 to integrate infrastructure changes into root Compose.

------------------------------------------------------------------------

## 4. Repository layout and file ownership

Use a monorepo, but keep every service independently buildable. Avoid
one shared backend source tree where agents constantly edit the same
files.

``` text
circleup/
├── frontend/
│   ├── member-web/
│   │   └── src/
│   │       ├── app/                 # Agent 1 owns app shell and route registry
│   │       ├── shared/              # Agent 1 owns shared API client/types
│   │       └── features/
│   │           ├── profile/         # Agent 2
│   │           ├── groups/          # Agent 2
│   │           ├── invitations/     # Agent 2
│   │           ├── expenses/        # Agent 3
│   │           ├── events/          # Agent 3
│   │           ├── media/           # Agent 4
│   │           ├── location/        # Agent 4
│   │           ├── notifications/   # Agent 4
│   │           └── calls/           # Agent 4
│   └── admin-portal/
│       └── src/
│           ├── app/                 # Agent 1 owns app shell and route registry
│           └── features/
│               ├── rules/           # Agent 3
│               └── reports/         # Agent 4
│
├── gateway/
│   └── nginx/                       # Agent 1
│
├── services/
│   ├── auth-service/                # Agent 1
│   ├── user-service/                # Agent 2
│   ├── group-service/               # Agent 2
│   ├── expense-service/             # Agent 3
│   ├── event-service/               # Agent 3
│   ├── media-service/               # Agent 4
│   ├── location-service/            # Agent 4
│   ├── notification-service/        # Agent 4
│   ├── report-service/               # Agent 4
│   └── call-service/                # Agent 4
│
├── infrastructure/                  # Agent 4 owns service configs; Agent 1 integrates
│   ├── postgres/
│   ├── redis/
│   ├── rabbitmq/
│   ├── minio/
│   ├── livekit/
│   └── monitoring/
│
├── platform/
│   └── devops/                      # Agent 1
├── docs/
│   ├── architecture/                # Agent 1
│   ├── api-contracts/                # Contract proposals by owners; Agent 1 indexes
│   ├── adr/                          # Agent 1
│   └── sprint-reports/
├── .github/workflows/               # Agent 1
├── docker-compose.yml               # Agent 1 only
├── .env.example                     # Agent 1 only
└── README.md                        # Agent 1 coordinates; changes via PR
```

### Shared-file rule

The following files are high-conflict files and have exactly one owner:

  -----------------------------------------------------------------------
  Shared file             Owner                   Rule
  ----------------------- ----------------------- -----------------------
  `docker-compose.yml`    Agent 1                 Other agents submit
                                                  required
                                                  service/container
                                                  details to Agent 1

  `.env.example`          Agent 1                 Owners submit variable
                                                  names and safe
                                                  descriptions; never
                                                  commit secrets

  `nginx.conf`            Agent 1                 Service owners request
                                                  route additions through
                                                  a PR/comment

  Frontend route registry Agent 1                 Feature owners export a
                                                  page/component; Agent 1
                                                  registers it

  Shared frontend API     Agent 1                 API changes proposed
  client                                          through contract
                                                  updates

  Root README             Agent 1 coordinator     Other agents submit
                                                  documentation sections

  Service source folders  Respective service      No cross-agent direct
                          owner                   edits

  Service-local `pom.xml` Service owner           No shared root Maven
                                                  POM required initially
  -----------------------------------------------------------------------

**Important:** Agent 4 may prepare Dockerfiles and
infrastructure-specific configuration in its owned directories, but
Agent 1 alone edits the root Compose file. This avoids two agents
repeatedly changing the same orchestration file.

------------------------------------------------------------------------

## 5. Sprint structure

Plan four sprints. A suggested duration is two weeks per sprint; the
team can adjust the duration without changing ownership or acceptance
criteria.

Each sprint includes work for all four agents. Every sprint must finish
with:

1.  Working code in each assigned workspace
2.  Unit tests passing
3.  API contract updated
4.  A pull request reviewed by another team member
5.  Integration on the `develop` branch
6.  A sprint demo and short report

### Sprint 1 --- Foundation and core service skeletons

**Sprint goal:** Establish the repository, contracts, development
environment and initial working Auth/User/Group/Expense service
skeletons. No agent waits idle for another agent.

  ------------------------------------------------------------------------------
  Agent                   Work items                     Deliverables
  ----------------------- ------------------------------ -----------------------
  Agent 1                 Confirm architecture; create   Gateway starts; Auth
                          NGINX skeleton; Auth Service   health endpoint; CI
                          skeleton; define JWT/API       runs; architecture/API
                          conventions; create CI         conventions
                          baseline; prepare Compose      
                          baseline for PostgreSQL        

  Agent 2                 Create User and Group Spring   User and Group health
                          Boot projects; define          endpoints; initial
                          profile/group entities and     domain models and
                          repository structure; draft    OpenAPI specs
                          user/group API contracts; add  
                          basic tests                    

  Agent 3                 Create Expense and Event service skeletons; draft platform policy documentation and Admin Portal policy UI contract;
                          service skeletons; define      domain model draft;
                          expense/split/event       calculation examples
                          models; document calculation   and tests
                          and validation rules           

  Agent 4                 Create Media, Location,        Service skeletons;
                          Notification, Report and Call  infrastructure configs;
                          skeletons; prepare             supporting-service
                          Redis/RabbitMQ/MinIO/LiveKit   contracts
                          configuration drafts in owned  
                          folders; define event/message  
                          proposals                      
  ------------------------------------------------------------------------------

**Sprint 1 acceptance criteria:**

-   All service projects compile independently.
-   Every service exposes a health endpoint.
-   PostgreSQL is reachable in the local environment.
-   No secrets are committed.
-   API contracts and service ownership are documented.
-   CI can build/test at least the core services.
-   NGINX can route a health/test request to Auth Service.
-   No agent has edited another agent's owned source folder.

### Sprint 2 --- Core business functionality

**Sprint goal:** Implement the first usable core workflow:
register/login, profile, create a group, invite/join members, and create
an expense with splits.

  -----------------------------------------------------------------------
  Agent                   Work items              Deliverables
  ----------------------- ----------------------- -----------------------
  Agent 1                 Complete                Working Auth APIs;
                          registration/login,     security tests; gateway
                          BCrypt password         routes
                          hashing, JWT            
                          issuance/validation,    
                          refresh strategy, role  
                          authorization; add      
                          NGINX routes for agreed 
                          APIs                    

  Agent 2                 Complete profile        Working User and Group
                          read/update and privacy APIs; authorization
                          settings; implement     tests
                          group creation,         
                          membership, invitations 
                          and group permissions   

  Agent 3                 Implement expense CRUD, Working Expense APIs
                          split calculation,      and calculation tests;
                          group balances and      basic Event APIs and policy documentation/UI contract
                          settlement records;     
                          create event APIs  
                          at minimum usable level 

  Agent 4                 Implement media         Supporting service
                          metadata/upload         APIs/skeletons;
                          adapter, notification   upload/notification
                          persistence and message integration plan
                          consumer skeleton;      
                          location sharing data   
                          model and supporting    
                          service health          
                          endpoints               
  -----------------------------------------------------------------------

**Sprint 2 acceptance criteria:**

-   A user can register and log in.
-   Protected endpoints reject missing/invalid tokens.
-   A user can create/update a profile.
-   An authenticated user can create a group and invite/add members.
-   Group membership/ownership rules are enforced on the backend.
-   A group expense can be created and split.
-   Expense totals and split totals are validated.
-   Core APIs are routed through NGINX.
-   Each agent's tests pass in their service workspace.

### Sprint 3 --- Frontend integration and collaboration features

**Sprint goal:** Connect the core backend workflow to the web
application and bring supporting features to a demonstrable state.

  ----------------------------------------------------------------------------------
  Agent                   Work items                         Deliverables
  ----------------------- ---------------------------------- -----------------------
  Agent 1                 Integrate Auth APIs with frontend  Login/register UI
                          app shell; configure protected     integration; protected
                          routes and token handling;         navigation; integrated
                          integrate NGINX routes; stabilize  local startup
                          Compose and CI                     

  Agent 2                 Build profile, group list/detail,  Working profile and
                          create group, invitations and      group UI connected to
                          membership screens using only      APIs
                          owned feature folders              

  Agent 3                 Build expense                      Working expense UI;
                          list/create/detail/split/balance   basic event and rules
                          screens; add event creation and    UI
                          RSVP UI; add Admin Portal policy screens    

  Agent 4                 Build media album/upload,          Media upload demo; live
                          location-sharing and notification  location demo;
                          UI; implement location WebSocket   notification demo; call
                          flow; connect MinIO or selected    integration skeleton
                          object storage; prepare LiveKit    
                          call integration                   
  ----------------------------------------------------------------------------------

**Sprint 3 acceptance criteria:**

-   Frontend can register/login through NGINX.
-   Authenticated users can access protected pages.
-   Users can create and view groups.
-   Users can add and view group expenses and splits.
-   Event creation and RSVP work at the agreed minimum scope.
-   Media upload works in the local environment.
-   Location sharing has explicit start/stop/expiry behavior.
-   Feature owners have not edited the app route registry; they provide
    exports and integration notes to Agent 1.
-   No feature uses hardcoded secrets or production credentials.

### Sprint 4 --- Integration, quality, security and release candidate

**Sprint goal:** Complete the agreed MVP, stabilize cross-service
behavior, test failure cases and produce a reproducible demo/release
candidate.

  -----------------------------------------------------------------------
  Agent                   Work items              Deliverables
  ----------------------- ----------------------- -----------------------
  Agent 1                 Final gateway routing,  Reproducible full-stack
                          security review,        startup; CI green;
                          Compose integration, CI release candidate
                          quality gates,          
                          environment             
                          documentation,          
                          integration fixes and   
                          release tagging         

  Agent 2                 Complete user/group     User/Group test report;
                          edge cases; test        bug fixes in owned
                          duplicate invitations,  folders
                          unauthorized group      
                          access, membership      
                          removal, profile        
                          privacy and account     
                          errors                  

  Agent 3                 Complete expense        Expense/Event policy test
                          validation and          report; bug fixes in
                          settlement cases; test  owned folders
                          rounding, custom        
                          splits, duplicate       
                          submissions and         
                          unauthorized access;    
                          finish Event       
                          workflows               

  Agent 4                 Complete                Supporting-service test
                          notification/report     report; collaboration
                          flows; test upload      demo
                          restrictions, location  
                          expiry and WebSocket    
                          disconnects; integrate  
                          LiveKit room/token flow 
                          where feasible          
  -----------------------------------------------------------------------

**Sprint 4 acceptance criteria:**

-   All agreed MVP user journeys work from the web UI.
-   All services start using the documented local deployment process.
-   No critical/high-severity known security issue is left unreviewed.
-   Authorization is enforced server-side.
-   Database migrations/schema initialization are repeatable.
-   Unit and integration tests pass.
-   API contracts and README match the implementation.
-   A clean clone can be built and started by another team member.
-   Demo and known-limitations document are ready.

------------------------------------------------------------------------

## 6. Agent task cards

Give each agent the matching role section and the complete plan. The
role is permanent across all sprints.

### Agent 1 --- Agent Developer Role 1

**Mission:** Own platform foundation, Auth, NGINX, CI and integration.

**Workspaces:** `gateway/nginx/`, `services/auth-service/`,
`platform/devops/`, `.github/workflows/`, `docs/architecture/`,
`docs/adr/`, root `docker-compose.yml`, root `.env.example`, frontend
`src/app/` and `src/shared/`.

**Sprint outputs:** - Sprint 1: platform baseline, Auth skeleton, NGINX
and CI baseline. - Sprint 2: complete Auth APIs and security. - Sprint
3: frontend authentication integration and local orchestration. - Sprint
4: final integration, security checks, release candidate.

**Coordination duties:** Publish API conventions, approve route
registration, integrate Compose changes, and maintain architecture
decisions. Do not implement other agents' domain services.

### Agent 2 --- Agent Developer Role 2

**Mission:** Own User and Group domains and their frontend features.

**Workspaces:** `services/user-service/`, `services/group-service/`,
`frontend/member-web/src/features/profile/`, `groups/`, `invitations/`.

**Sprint outputs:** - Sprint 1: User/Group skeletons, domain models and
contracts. - Sprint 2: profiles, privacy, groups, invitations and
membership APIs. - Sprint 3: profile/group/invitation screens connected
to APIs. - Sprint 4: edge cases, authorization tests and bug fixes.

**Coordination duties:** Consume Auth's agreed identity/token contract.
Do not change Auth implementation or the frontend route registry.

### Agent 3 --- Agent Developer Role 3

**Mission:** Own Expense and Event domains, policy coordination, and their frontend
features.

**Workspaces:** `services/expense-service/`, `event-service/`,
`frontend/member-web/src/features/expenses/`,
`events/`, `frontend/admin-portal/src/features/policies/`.

**Sprint outputs:** - Sprint 1: Expense/Event skeletons, models, calculation rules, and platform policy documentation/UI contract. - Sprint 2: expense splitting/balances/settlements
and basic Event APIs and policy documentation/UI contract. - Sprint 3: expense/event screens and Admin Portal policy UI integration. - Sprint 4: financial edge cases, Event validation, policy review, authorization and bug fixes.

**Coordination duties:** Consume Group APIs/contracts; do not directly
query Group's database. Use group membership APIs or agreed events to
validate access.

### Agent 4 --- Agent Developer Role 4

**Mission:** Own collaboration and supporting capabilities.

**Workspaces:** Media, Location, Notification, Report and Call services;
`infrastructure/`; their allocated frontend feature folders.

**Sprint outputs:** - Sprint 1: service skeletons, infrastructure config
drafts and contracts. - Sprint 2: media/notification foundation and
supporting API skeletons. - Sprint 3: upload, live location,
notifications and call integration demo. - Sprint 4: report/notification
completion, failure-case tests and collaboration integration.

**Coordination duties:** Submit required containers, ports, environment
variable names and health checks to Agent 1. Do not edit root Compose or
NGINX configuration directly.

------------------------------------------------------------------------

## 7. API contract-first workflow

Agents must agree on API contracts before depending on another service's
unfinished implementation.

For each API, document:

-   HTTP method and path
-   Purpose
-   Authentication requirement
-   Required role/permission
-   Request JSON example
-   Response JSON example
-   Error responses
-   Owning service
-   Contract version

Example contract:

``` http
POST /api/groups
Authorization: Bearer <access-token>
Content-Type: application/json
```

``` json
{
  "name": "Weekend Friends",
  "description": "Our trip planning group"
}
```

Example response:

``` json
{
  "id": "group-id",
  "name": "Weekend Friends",
  "ownerId": "user-id",
  "createdAt": "2026-01-01T10:00:00Z"
}
```

The exact field names and response format must be finalized by the
owning agents before implementation. Examples are illustrative, not a
substitute for the agreed contract.

### Contract process

1.  Service owner writes the contract in `docs/api-contracts/`.
2.  Agent 1 reviews cross-service naming, routing and authentication
    conventions.
3.  Consuming agents review the contract before coding integrations.
4.  The service owner implements the contract.
5.  Contract changes require a PR and notification to consumers.
6.  Breaking changes require a versioned migration plan.

**No agent should guess another service's endpoint, database schema,
entity fields or token claims.**

------------------------------------------------------------------------

## 8. Git strategy to minimize merge conflicts

Use the following branch model:

``` text
main
  └── develop
       ├── feature/agent1-auth
       ├── feature/agent1-nginx
       ├── feature/agent2-user
       ├── feature/agent2-group
       ├── feature/agent3-expense
       ├── feature/agent3-event
       ├── feature/agent3-policy-ui
       ├── feature/agent4-media
       ├── feature/agent4-location
       └── feature/agent4-notification
```

### Rules

1.  `main` contains only stable release-ready code.
2.  `develop` is the shared integration branch.
3.  Each agent creates feature branches from the latest `develop`.
4.  One feature branch should represent one focused change.
5.  Never let two agents work on the same service folder.
6.  Never commit directly to `main` or shared `develop`.
7.  Open a PR from feature branch to `develop`.
8.  Require at least one review from a different agent.
9.  Run build, unit tests and relevant integration tests before merge.
10. Delete merged feature branches after confirming the merge.
11. Do not force-push shared branches.
12. If `develop` moves ahead, rebase or merge it into the feature branch
    carefully before requesting final review.

### Suggested branch naming

``` text
feature/agent1-auth-registration
feature/agent2-group-invitations
feature/agent3-expense-splitting
feature/agent4-media-upload

fix/agent2-group-membership-validation
test/agent3-expense-rounding
docs/agent1-api-conventions
```

### Pull request checklist

-   [ ] PR changes only the agent's owned paths, except approved
    shared-file changes.
-   [ ] No unrelated formatting or generated files.
-   [ ] Service builds successfully.
-   [ ] Unit tests pass.
-   [ ] API contract is updated if needed.
-   [ ] No secrets or real credentials are included.
-   [ ] Database migration/schema changes are included.
-   [ ] Authorization and validation are tested.
-   [ ] Reviewer has approved.
-   [ ] Integration impact is documented.

------------------------------------------------------------------------

## 9. Workspace isolation: one independent agent workspace per member

For the safest parallel development, use separate Git worktrees or
separate local clones for each agent. A worktree gives each agent a
separate working directory and branch while sharing the same Git
repository history.

Suggested local folders:

``` text
CircleUp-Workspaces/
├── agent-1-platform/
├── agent-2-user-group/
├── agent-3-expense-events/
└── agent-4-collaboration/
```

Example worktree setup (run from the primary repository):

``` bash
git worktree add ../agent-1-platform -b feature/agent1-platform develop
git worktree add ../agent-2-user-group -b feature/agent2-domains develop
git worktree add ../agent-3-expense-events -b feature/agent3-domains develop
git worktree add ../agent-4-collaboration -b feature/agent4-support develop
```

Each agent should work only inside its assigned workspace and owned
paths. The team must not open the same working directory in multiple
coding agents simultaneously.

If the team uses separate clones instead, follow the same branch and
folder ownership rules.

------------------------------------------------------------------------

## 10. Frontend integration rule

Frontend integration is a common source of conflicts. Follow this
structure:

-   Agent 1 owns app bootstrap, global providers, API client,
    authentication context, and route registry.
-   Agents 2, 3 and 4 own only their assigned feature folders.
-   Feature agents export their page components and provide a short
    integration note.
-   Agent 1 registers those pages in the route registry through a
    separate integration PR.
-   Shared CSS, global theme, package manifest and lockfile changes must
    be coordinated before editing.

Example feature handoff:

``` text
Feature: Groups
Owner: Agent 2
Export: GroupsPage
Location: src/features/groups/GroupsPage.tsx
Required API: GET /api/groups
              POST /api/groups
              GET /api/groups/{groupId}
Auth: Required
Integration note: Register /groups route.
```

Avoid all four agents editing `App.tsx`, global navigation, package
files, or shared styles in parallel.

------------------------------------------------------------------------

## 11. Database and migration ownership

Use **one PostgreSQL database** named `circleup`, with a separate schema for each backend service that actually exists. There is no standalone Rules Service and therefore no `rule_service` schema. Each service owns and manages only its assigned schema.

All services connect to the same PostgreSQL database, but each service
uses its own schema. A shared PostgreSQL server/container is used for
local development.

| Microservice | Schema |
|---|---|
| Auth Service | `auth` |
| User Service | `user_service` |
| Group Service | `group_service` |
| Expense Service | `expense_service` |
| Event Service | `event_service` |
| Platform policy documentation/UI | No dedicated schema or backend service |
| Media Service | `media_service` |
| Location Service | `location_service` |
| Notification Service | `notification_service` |
| Report Service | `report_service` |
| Call Service | `call_service` |

**Migration and ownership rules:**

-   The service owner creates and maintains that service's Flyway or
    Liquibase migrations within its assigned schema.
-   Never edit another service's migrations or schema.
-   Do not create separate PostgreSQL databases for individual
    microservices.
-   Do not directly access another microservice's tables, even though
    all schemas are inside the same database.
-   Do not use cross-service foreign keys.
-   Store external service IDs as identifiers, not as cross-schema
    foreign keys.
-   Do not share JPA entities between services.
-   Use API calls or domain events to obtain data owned by another
    service.
-   Use `BigDecimal` for monetary values; never use floating-point types
    for money.
-   Define and test rounding behavior for expense splits.
-   Do not store passwords in plaintext.
-   Store image binaries in object storage, not directly in PostgreSQL;
    store metadata and object keys in the Media Service's assigned
    schema.

------------------------------------------------------------------------

## 12. Testing and quality strategy

### Every service owner must provide

-   Unit tests for business logic
-   Controller/API tests
-   Validation and error-response tests
-   Authorization tests for protected operations
-   Database integration tests
-   Health/readiness endpoint
-   Service README with startup and test instructions

### Cross-service integration tests

Prioritize these end-to-end journeys:

1.  Register → Login → Retrieve profile
2.  Login → Create group → Invite member → Accept invitation
3.  Group member → Create expense → Add splits → View balances
4.  Group member → Create event → RSVP
5.  Upload photo → Retrieve album metadata
6.  Start location sharing → Receive update → Stop/expire sharing
7.  Trigger event → Create notification
8.  Submit report → Admin reviews report

### Definition of Done

A task is complete only when:

-   Code is in the owning workspace.
-   It compiles and follows agreed conventions.
-   Tests pass.
-   API documentation is current.
-   No secrets are committed.
-   Error cases and authorization are handled.
-   PR is reviewed and merged into `develop`.
-   Demo evidence or a concise test result is attached to the sprint
    report.

------------------------------------------------------------------------

## 13. Communication and coordination protocol

### Daily check-in

Each agent reports:

``` text
Agent:
Yesterday completed:
Today planned:
Current blocker:
Files/API contract affected:
Help needed from:
```

### Cross-agent dependency request

``` text
Requesting Agent:
Owning Agent:
Required endpoint/contract:
Reason:
Required by sprint/date:
Proposed request/response:
```

### Integration freeze

At the end of each sprint:

1.  Stop introducing new features.
2.  Merge only reviewed PRs.
3.  Resolve integration failures.
4.  Run the agreed end-to-end journeys.
5.  Tag or record the sprint baseline.
6.  Update the next sprint backlog.

### Conflict resolution

-   Path ownership takes precedence.
-   If two agents need a shared file, the owner makes the edit.
-   If an API contract changes, notify all consumers before
    implementation.
-   If a conflict occurs, do not blindly choose one side; compare
    intended behavior and ask the owners.
-   Agent 1 coordinates integration but does not silently override
    domain decisions.

------------------------------------------------------------------------

## 14. Risks and mitigations

  -----------------------------------------------------------------------
  Risk                                Mitigation
  ----------------------------------- -----------------------------------
  Multiple agents editing the same    Permanent path ownership and
  files                               separate worktrees

  API contract mismatch               Contract-first design and versioned
                                      changes

  Shared Compose conflicts            Agent 1 is sole root Compose editor

  Frontend route conflicts            Agent 1 owns route registry;
                                      feature agents own feature folders

  Cross-service database coupling     Schema ownership per service;
                                      APIs/events for communication

  Too many technologies too early     REST first; add gRPC/mTLS/advanced
                                      infrastructure only when justified

  Incomplete integration at sprint    Reserve sprint capacity for
  end                                 integration and testing

  Unstable expense calculations       BigDecimal, defined rounding rules
                                      and automated tests

  Secrets accidentally committed      `.env.example` only; real `.env`
                                      ignored by Git

  One agent blocked by another        Publish contracts and mocks/stubs
                                      early

  Excessive microservice overhead     Prioritize four core services and
                                      keep supporting services minimal
                                      until needed
  -----------------------------------------------------------------------

------------------------------------------------------------------------

## 15. Sprint review and team deliverables

At the end of each sprint, create:

``` text
docs/sprint-reports/
├── sprint-1-report.md
├── sprint-2-report.md
├── sprint-3-report.md
└── sprint-4-report.md
```

Each report should contain:

-   Sprint goal and completion status
-   Work completed by Agent 1--4
-   PR links and merged branches
-   APIs implemented or changed
-   Test results
-   Demo steps
-   Blockers and decisions
-   Deferred work for the next sprint

### Final project deliverables

-   Member Web App
-   Admin Portal
-   Four working core services
-   Supporting service implementations within agreed MVP scope
-   NGINX gateway configuration
-   PostgreSQL schema and migrations
-   Redis/RabbitMQ/object storage integrations as required
-   Docker Compose local environment
-   API documentation
-   CI workflow
-   Automated tests
-   Architecture and deployment documentation
-   Final demonstration

------------------------------------------------------------------------

## 16. First-day execution checklist

Do these steps before parallel coding begins:

-   [ ] Confirm all four agent owners and their permanent folder
    boundaries.
-   [ ] Confirm the current repository and `develop` branch are healthy.
-   [ ] Merge or document any existing uncommitted architecture
    decisions.
-   [ ] Create the four agent worktrees or separate clones.
-   [ ] Add `.env`, build outputs, IDE files and secrets to
    `.gitignore`.
-   [ ] Agree on Java version, Spring Boot version, Node version and
    package manager.
-   [ ] Agree on API response/error conventions.
-   [ ] Agree on JWT claims and role names.
-   [ ] Confirm the single `circleup` database and the 10 service schema owners.
-   [ ] Create service health endpoint conventions.
-   [ ] Publish initial API contracts.
-   [ ] Create the first sprint backlog and assign tasks.
-   [ ] Verify each agent can build and test only their owned service.
-   [ ] Start Sprint 1 only after workspace ownership is clear.

------------------------------------------------------------------------

## 17. Final operating rules for all four coding agents

Paste these rules into each agent's task prompt:

1.  You are one of four independent developers working on CircleUp.
2.  Read this entire plan before modifying code.
3.  Work only in your assigned workspace and owned paths.
4.  Do not modify another agent's service or feature folder.
5.  Do not edit root shared files unless you are the named owner or have
    explicit approval.
6.  Do not invent endpoints, DTOs, database fields, JWT claims or event
    names. Read the agreed contract.
7.  If a required contract is missing, propose it in the contract
    document and wait for agreement before depending on it.
8.  Do not create duplicate services or overlapping implementations.
9.  Do not commit secrets, credentials or real `.env` files.
10. Write tests for every business rule you implement.
11. Keep your service independently buildable.
12. Do not reformat unrelated files or perform broad cleanup outside
    your task.
13. Before finishing, report changed paths, APIs, tests, known issues
    and integration requirements.
14. Create a focused feature branch and PR; do not push directly to
    `main` or `develop`.
15. If a task requires a shared-file change, send a change request to
    that file's owner rather than editing it.
16. Never claim a task is complete until the implementation and tests
    have actually been checked.

------------------------------------------------------------------------

## 18. Architecture rationale and planning decisions

This plan uses permanent service ownership because microservices
naturally divide work around business capabilities. Auth, User, Group
and Expense are prioritized because they establish the core identity,
membership and group activity workflow. The other capabilities are
distributed among the same four agents so each sprint has parallel work
and no developer is left waiting for the core services to finish.

The repository uses a monorepo for easier project-level integration, but
service folders remain independently buildable. Separate worktrees
prevent agents from sharing a working directory. Permanent folder
ownership prevents overlapping edits. Single ownership of high-conflict
files such as Docker Compose, NGINX routing, shared frontend route
registration and environment templates prevents common merge conflicts.

API contracts are agreed before consumers integrate with a service. Each
service owns its assigned schema and migrations inside the single
`circleup` database, so services do not become tightly coupled through
direct database access. The team starts with REST and a modest local
infrastructure setup; advanced distributed technologies can be
introduced after the MVP workflows are stable.

The four sprints move from foundation, to core business logic, to
frontend integration, and finally to hardening and release. Each sprint
assigns work to all four agents and has measurable acceptance criteria.
The goal is not merely to create ten service folders; it is to
deliver an integrated, testable application with clear ownership and a
reproducible development process.

**This document is the team's working plan.** If implementation
realities require a change, record the decision, affected services,
contract impact, owner and sprint impact before changing the shared
baseline.
