# User Service — Implementation Guide (Agent 2)

This guide explains what the User Service is, how every piece of it works, and
how to run and test it. It is written for a backend beginner: each section
first answers "what is this?" and then "why is it here?".

---

## 1. What this service does

The User Service owns **user profile data** for CircleUp: the display name,
email, short bio and profile image of each member. It answers three HTTP
operations — create a profile, read a profile, update a profile — over
`/api/users`.

It deliberately does **not** do registration, login or passwords. Those belong
to the Auth Service (Agent 1). The User Service stores profile information
only, which keeps the two responsibilities independently deployable and
independently breakable.

## 2. Why Spring Boot

Spring Boot is a framework that assembles a production-grade application from
"starters": you declare that you want web serving, JPA, validation and so on,
and Boot wires compatible versions of everything together with sensible
defaults. Concretely for this service it provides: an embedded web server (no
separate installation), automatic JPA/Hibernate configuration, an embedded
connection pool, Actuator health endpoints, and a dependency-managed version
list (the "BOM") so that libraries like Flyway resolve to versions the team
already tested with Spring Boot 4.2.0.

## 3. Dependencies and why each exists (`pom.xml`)

| Dependency | Why it is here |
|---|---|
| `spring-boot-starter-webmvc` | Embedded web server + Spring MVC annotations (`@RestController`, `@GetMapping`, ...) used by `UserController`. |
| `spring-boot-starter-data-jpa` | Hibernate + Spring Data JPA: turns `UserRepository` method calls into SQL. |
| `spring-boot-starter-validation` | Bean Validation (`@NotBlank`, `@Email`, `@Size`) enforced before controller bodies reach the service. |
| `spring-boot-starter-security` | Keeps security enabled and stateless; the JWT wiring itself is a documented blocked integration point (see section 14). |
| `spring-boot-starter-actuator` | Exposes `/actuator/health` for Docker Compose and CI readiness probes. |
| `org.postgresql:postgresql` | JDBC driver translating Java calls into PostgreSQL's network protocol. |
| `org.flywaydb:flyway-core` | Migration engine: applies versioned SQL files and remembers which ran. |
| `org.flywaydb:flyway-database-postgresql` | Flyway's PostgreSQL dialect module. |
| `*-test` starters | Provide JUnit 5, Mockito, AssertJ-style matchers and Spring's test utilities for the test classes. |

Versions are intentionally absent for Boot-managed libraries: the parent POM
(Spring Boot 4.2.0, Java 21) picks them.

## 4. Folder responsibilities

```
services/user-service/
├── pom.xml                     build recipe and dependency list
├── run-local.ps1               loads Agent 2's .env variables, starts app
└── src/
    ├── main/java/com/circleup/user_service/
    │   ├── UserServiceApplication.java   entry point
    │   ├── config/SecurityConfig.java    stateless security policy
    │   ├── controller/UserController.java HTTP boundary
    │   ├── dto/                          request/response records
    │   ├── entity/User.java              database-mapped object
    │   ├── exception/                    typed business exceptions
    │   ├── repository/UserRepository.java data access
    │   ├── service/UserService.java      business logic
    │   └── web/                          error envelope + handler
    ├── main/resources/
    │   ├── application.properties        all configuration
    │   └── db/migration/V1__...sql       Flyway SQL migrations
    └── test/java/com/circleup/user_service/
        ├── UserServiceApplicationTests.java structural smoke tests
        ├── controller/UserControllerTest.java HTTP-layer tests
        └── service/UserServiceTest.java   business-rule tests
```

## 5. Important classes

- **`UserServiceApplication`** — `main()` hands control to Spring Boot, which
  scans this package tree and instantiates every `@Service`, `@RestController`,
  `@Configuration` and repository bean.
- **`User`** (entity) — a plain Java object whose fields correspond one-to-one
  with the columns of the `users` table; Hibernate reads/writes rows through
  instances of it.
- **`UserRepository`** — an interface with zero implementation code. Spring Data
  generates a proxy at runtime that implements `findById`, `save`, and our
  declared `findByEmail` (derived automatically from the method name).
- **`UserService`** — business rules: generate a UUID for new profiles, guard
  duplicate emails, apply partial updates, translate between entities and DTOs.
- **`UserController`** — maps three URL operations onto three service calls and
  chooses status codes (201 for create, 200 otherwise).
- **`GlobalExceptionHandler`** — converts exceptions into a uniform JSON error
  envelope.
- **`SecurityConfig`** — the single place where HTTP access policy is declared.

## 6. How the layers communicate (request flow)

```
Client
  │  HTTP GET /api/users/{userId}
  ▼
Security filter chain                (SecurityConfig)
  ▼
UserController.getUserById()         HTTP ⇄ Java translation
  ▼
UserService.getUserById()            business rule: find or throw
  ▼
UserRepository.findById()           Spring Data generates SQL
  ▼
PostgreSQL  users table (schema user_service)
  ▲  row comes back as a User entity
User.toResponse → UserResponseDTO → JSON body → client
```

Writes flow the same way downward with `save()` instead of `findById()`.

## 7. How DTOs work

A DTO ("data transfer object") is a small, inert record class describing a
payload shape. Three are used:

- `UserCreateRequestDTO` — what a client may send to create a profile; carries
  the validation annotations.
- `UserUpdateRequestDTO` — what a client may send to change one; all fields
  optional, `null` means "leave unchanged".
- `UserResponseDTO` — what the service always answers with.

The mapping happens in `UserService` with plain constructor calls; no mapping
library is needed for five fields. Because controllers only see DTOs, the JPA
entity (and any future sensitive column on it) can never leak into responses.

## 8. How JPA and Hibernate work here

JPA is the specification; Hibernate is its implementation; Spring Data JPA is
the convenience layer on top. Hibernate maps each `User` instance to a row using
implicit rules: field `fullName` → column `full_name` (camelCase to
snake_case), `String` → `VARCHAR(255)` by default. Because
`ddl-auto=validate`, Hibernate only **compares** its expectations with the
real table at startup and refuses to boot on any mismatch — the tables
themselves come exclusively from Flyway SQL. `spring.jpa.properties.hibernate.default_schema=user_service`
makes every generated statement address `user_service.users`.

## 9. How PostgreSQL schemas work

One physical database (`circleup_wxgv`) is shared by all microservices, but
each service owns its own **schema** — a named namespace of tables inside that
database. User Service owns `user_service`; its tables live there and nowhere
else. There are no cross-schema foreign keys: references to entities owned by
other services (for example an Auth account id) are stored as plain text
identifiers, and data owned elsewhere is fetched through that service's API.

## 10. How Flyway migrations work

Flyway runs at application startup, before Hibernate validates. It looks in
`classpath:db/migration` for files named `V<version>__<description>.sql`,
compares them with its history table, and executes only files never applied
before. Currently there is one migration:

```sql
CREATE TABLE users (
    user_id       VARCHAR(255) NOT NULL,
    full_name     VARCHAR(255),
    email         VARCHAR(255),
    bio           VARCHAR(255),
    profile_image VARCHAR(255),
    CONSTRAINT pk_users PRIMARY KEY (user_id)
);
```

Its columns and types mirror the entity exactly. Because the shared database
must not be modified casually, `spring.flyway.create-schemas=false`: the
`user_service` schema must already exist with adequate privileges for
`circleup_agent2`, otherwise startup fails loudly instead of creating schemas.

## 11. How environment variables are loaded

Spring Boot reads configuration from (highest priority first): command-line
arguments, JVM system properties, operating-system environment variables, then
`application.properties`. It does **not** read `.env` files. Therefore
`application.properties` contains only placeholders such as `${DB_HOST}` and
`${USER_DB_PASSWORD}`, and the launcher script `run-local.ps1` bridges the gap:
it reads the private root `.env`, exports **only** `DB_HOST`, `DB_PORT`,
`DB_NAME`, `USER_DB_USERNAME`, `USER_DB_PASSWORD` into the process
environment (never printing values), verifies all five exist, and then runs
`mvnw spring-boot:run`. There is deliberately no `localhost` fallback — a
missing variable must fail startup visibly rather than silently targeting the
wrong database.

Property-by-property rationale:

| Property | Purpose |
|---|---|
| `spring.application.name` | Names the service in logs/metrics. |
| `server.port=8081` | Web port. Known conflict with Auth Service (ADR proposes 8082); change is pending team approval. |
| `spring.datasource.url` | Builds the JDBC URL from host/port/database and appends `?sslmode=require` so connections refuse plaintext. |
| `spring.datasource.username/password` | Agent 2 account; placeholders only, no literals. |
| `spring.jpa.hibernate.ddl-auto=validate` | Verify-only mode; Flyway owns schema changes. |
| `spring.jpa.properties.hibernate.default_schema` | Pins Hibernate queries to the `user_service` schema. |
| `spring.jpa.show-sql=true` | Developer aid: prints executed SQL during local runs. |
| `spring.flyway.enabled/locations/schemas/default-schema` | Turns Flyway on, points it at `db/migration`, and confines it to `user_service`. |
| `spring.flyway.create-schemas=false` | Fails rather than creating schemas/permissions itself. |
| `management.endpoints.web.exposure.include=health` | Exposes exactly one actuator endpoint — nothing extra is publicly reachable. |

## 12. How to start the application

From `services/user-service`:

```
.\run-local.ps1
```

(or `powershell -ExecutionPolicy Bypass -File .\run-local.ps1` if script
execution is blocked). The service starts on port 8081. The first start will
connect to the shared Render database and apply migration `V1`; run that only
when the team has approved touching the shared database.

## 13. How to test the APIs

With the service running:

```
POST http://localhost:8081/api/users
Content-Type: application/json

{"fullName":"Alice","email":"alice@example.com","bio":"Hi","profileImage":"img.png"}

→ 201
{"userId":"<generated-uuid>","fullName":"Alice","email":"alice@example.com","bio":"Hi","profileImage":"img.png"}
```

```
GET http://localhost:8081/api/users/{userId}   → 200 (same body shape)
PUT http://localhost:8081/api/users/{userId}
    {"fullName":"Alice Updated"}               → 200 (missing fields unchanged)
```

Failure responses share one envelope:

```json
{
  "timestamp": "2026-12-18T04:00:00Z",
  "status": 404,
  "error": "Not Found",
  "code": "USER_NOT_FOUND",
  "message": "User not found: u1",
  "path": "/api/users/u1",
  "details": null
}
```

Validation failures return status 400, `code: VALIDATION_ERROR`, and a
`details` array of `{field, message}` items. Duplicate email returns 409 with
`EMAIL_ALREADY_IN_USE`. Automated tests run without any database:

```
.\mvnw.cmd test
```

## 14. Error handling and security

Errors: services throw typed exceptions (`UserNotFoundException`,
`EmailAlreadyInUseException`); `GlobalExceptionHandler` alone decides statuses
(404/409/400/500) and renders the envelope, so no stack trace, SQL text or
credential ever reaches a client.

Security: `SecurityConfig` keeps Spring Security enabled, stateless (bearer
token model), CSRF-disabled (correct for a non-cookie JSON API), and permits
`/actuator/health` plus `/api/users/**`. **JWT verification is not implemented
and is deliberately marked in that class as a blocked integration point**: the
signing key, issuer, audience and claim names are still only PROPOSED in ADR
0001 §7.1. Once Auth publishes the contract, this configuration gains token
verification, drops the broad permit rule, and enforces "token subject must
equal the path `userId`" for writes. Until then the profile API must be treated
as unauthenticated.

## 15. Communication with other microservices

User Service needs nothing from Auth at runtime today (it stores its own UUID
profile keys). Consumers of User Service data (for example Group Service
displaying member names) must call `GET /api/users/{userId}` over REST through
the gateway; direct SQL access to the `user_service` schema from another
service is forbidden by architecture. When Auth's JWT contract lands, User
Service validates tokens locally (public key/JWKS or agreed shared secret) —
no synchronous call to Auth per request.

## 16. Interview-style questions and answers

1. **Why DTOs instead of entities in controllers?** Entities are persistence
   objects; exposing them couples the public API to table structure and risks
   leaking fields. DTOs are stable contracts that the entity can change
   independently of.
2. **Why `ddl-auto=validate` instead of `update`?** `update` lets the app
   rewrite shared production tables unpredictably. `validate` makes Hibernate a
   strict checker while Flyway provides reviewed, ordered, repeatable changes.
3. **What problem does Flyway solve?** Reproducible schema evolution across
   every environment, with a history table proving exactly which changes ran.
4. **Why is CSRF disabled?** The API authenticates with bearer tokens, not
   browser cookies, so there is no cookie for a cross-site request to abuse.
   Session creation is also stateless for the same reason.
5. **Why generate UUIDs in the service rather than the database?** Business
   identifiers stay database-agnostic and testable without a live connection;
   UUIDs avoid collisions across distributed nodes without sequences.
6. **Why fail startup when an environment variable is missing?** Silent
   fallbacks (e.g., defaulting to localhost) point the service at the wrong
   database and cause confusing bugs; loud failure surfaces misconfiguration
   immediately.
7. **How does schema-per-service protect the team?** Each agent can evolve
   tables without coordinating SQL changes with other agents, and no service
   can accidentally join across another service's data.
8. **What is `@RestControllerAdvice`?** A Spring hook that wraps every
   controller: exceptions raised anywhere in a request are routed to it, so
   error formatting has a single implementation.
9. **Why mock the repository in service tests?** Unit tests must exercise the
   business rule in isolation; a real database would make them slow,
   order-dependent and environment-bound. HTTP behavior is covered separately
   by standalone MockMvc tests with a mocked service.
10. **Why does `PUT` treat null fields as "unchanged"?** It gives clients a
    predictable partial-update behavior without inventing JSON Merge Patch
    semantics, and it prevents accidental data wipes.

---

## Verified status

- Build: `mvnw test` → BUILD SUCCESS.
- Tests: 17 run, 0 failures (structural 2, service 6, controller 9).
- Flyway migration `V1` written but **not applied** — applying it to the
  shared Render database requires explicit team approval.
- JWT security integration: blocked pending Auth Service contract (documented
  inside `SecurityConfig`).

---

## Local database integration (profile `local`)

**What exists:** `application-local.properties` overrides only the datasource
for a dedicated LOCAL PostgreSQL database (`LOCAL_DB_HOST`, `LOCAL_DB_PORT`,
`LOCAL_DB_NAME`, `LOCAL_DB_USERNAME`, `LOCAL_DB_PASSWORD`). Everything else —
port 8081, `ddl-auto=validate`, `user_service` schema pinning, Flyway at
`db/migration`, `create-schemas=false` — is inherited from
`application.properties`, so shared-environment configuration is unchanged.

**One-time local provisioning (needs your local superuser password):**

```powershell
$psql = 'C:\Program Files\PostgreSQL\18\bin\psql.exe'
& $psql -U postgres -h localhost -d postgres -c "CREATE ROLE circleup_agent2_local LOGIN PASSWORD 'choose-a-local-password';"
& $psql -U postgres -h localhost -d postgres -c "CREATE DATABASE circleup_local OWNER circleup_agent2_local;"
& $psql -U circleup_agent2_local -h localhost -d circleup_local -c "CREATE SCHEMA user_service;"
```

Then copy `local-db.env.example` to `.env.local` in this folder and fill in the
same values (host `localhost`, port `5432`, database `circleup_local`, role
`circleup_agent2_local`, your chosen local password).

**Running everything locally:**

```powershell
.\run-local-db.ps1      # boots the app with profile local (Flyway applies V1)
.\mvnw.cmd test          # integration tests still skip until LOCAL_DB_* env exists
```

To execute the real-database integration tests, export the five `LOCAL_DB_*`
variables from `.env.local` in the same shell that runs Maven (the launcher's
parsing block shows exactly how), then run `.\mvnw.cmd test` — the six tests in
`UserDatabaseIntegrationTest` activate only when `LOCAL_DB_NAME` and
`LOCAL_DB_PASSWORD` are present, and roll back their own rows via
`@Transactional`.
