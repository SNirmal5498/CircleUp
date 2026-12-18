# Group Service — Implementation Guide (Agent 2)

Companion to the User Service guide: shared concepts (Spring Boot, JPA,
Flyway, DTOs, error envelope, environment loading) are explained once in
`services/user-service/IMPLEMENTATION_GUIDE.md`; this document focuses on
what is specific to groups, memberships and invitations.

---

## 1. What this service does

Group Service owns the **group lifecycle** of CircleUp: creating groups,
keeping the member list with group-level roles, issuing invitations, and
accepting/rejecting those invitations to add members. It does not know a
user's name or email — it stores user **identifiers** only and leaves profile
data to User Service. It also performs no authentication; tokens are Auth
Service's responsibility.

## 2. Why Spring Boot (short recap)

Same reasoning as User Service: embedded web server, auto-configured JPA and
validation, Actuator health endpoint, and BOM-managed dependency versions on
the shared Spring Boot 4.2.0 / Java 21 baseline.

## 3. Dependencies and why each exists (`pom.xml`)

Identical dependency set to User Service (`webmvc`, `data-jpa`, `security`,
`validation`, `actuator`, PostgreSQL driver, `flyway-core`,
`flyway-database-postgresql`, plus the Boot 4 test starters), for the same
reasons. Versions come from the parent BOM.

## 4. Folder responsibilities

```
services/group-service/
├── pom.xml
├── run-local.ps1                      loads Agent 2's .env variables, starts app
└── src/main/java/com/circleup/group_service/
    ├── GroupServiceApplication.java   entry point
    ├── config/SecurityConfig.java     stateless security policy (JWT pending)
    ├── controller/GroupController.java        group HTTP boundary
    ├── controller/InvitationController.java   invitation HTTP boundary
    ├── dto/                            request/response records
    ├── entity/Group.java               one group row
    ├── entity/GroupMembership.java     user-in-group with role
    ├── entity/Invitation.java          invitation row + status
    ├── exception/                      typed business exceptions
    ├── repository/                     three Spring Data interfaces
    ├── service/GroupService.java       group + membership rules
    └── service/InvitationService.java  invitation lifecycle rules
└── src/main/resources/
    ├── application.properties
    └── db/migration/V1__create_group_tables.sql
```

## 5. Domain model explained

- **Group** — the group's own data: `groupId`, name, description, the user id
  of the creator, and a creation timestamp.
- **GroupMembership** — the link between one user and one group plus that
  user's group role (`OWNER` or `MEMBER`). A database-level UNIQUE
  `(group_id, user_id)` prevents duplicate memberships because that is a
  data-integrity fact, not a mere business preference.
- **Invitation** — `groupId`, the invited user id, the inviting user id and a
  status string that moves `PENDING -> ACCEPTED | DECLINED`.

All user references are plain `VARCHAR` identifiers. There are **no foreign
keys** to other services' schemas: fetching a member's display name later is a
REST call to User Service (`GET /api/users/{userId}` via the gateway), never a
SQL join across schemas.

## 6. Request flow (create group example)

```
Client
  │  POST /api/groups {"name":"Hiking Club","createdByUserId":"owner-1"}
  ▼
Security filter chain (stateless)
  ▼
GroupController.createGroup()      HTTP ⇄ Java
  ▼
GroupService.createGroup()        business rule: new group + OWNER membership
  ▼
GroupRepository.save()            SQL INSERT into groups
GroupMembershipRepository.save() SQL INSERT into group_memberships
  ▼
GroupResponseDTO (group + member list) → JSON → 201 Created
```

Accepting an invitation flows through `InvitationController ->
InvitationService.acceptInvitation()`, which verifies the acting user is the
invitee and the status is still PENDING, then creates a MEMBER membership and
marks the invitation ACCEPTED **inside one transaction**, so a failure rolls
both writes back.

## 7. DTOs

Request records (`GroupCreateRequestDTO`, `GroupUpdateRequestDTO`,
`InvitationCreateRequestDTO`, `InvitationActionRequestDTO`) carry the
validation annotations and the acting-user id; response records
(`GroupResponseDTO`, `GroupSummaryDTO`, `GroupMemberDTO`,
`InvitationResponseDTO`) shape the JSON answers. Entities never leave the
service boundary.

## 8. JPA/Hibernate, schema and Flyway details

Hibernate runs in `validate` mode against the `group_service` schema
(`spring.jpa.properties.hibernate.default_schema=group_service`). Flyway owns
schema changes with `create-schemas=false`; its `V1` migration creates the
`groups`, `group_memberships` and `invitations` tables with columns exactly
matching the entities (`group_id VARCHAR(255)` primary keys, `description
VARCHAR(2000)`, `role`/`status VARCHAR(20)`, timestamps for `Instant` fields,
plus the membership uniqueness constraint). Instant-to-TIMESTAMP mapping is
Hibernate's default for `java.time.Instant`.

## 9. Environment configuration

Identical mechanism to User Service: `${DB_HOST}`, `${DB_PORT}`, `${DB_NAME}`,
`${USER_DB_USERNAME}`, `${USER_DB_PASSWORD}` placeholders, no localhost
fallback, `sslmode=require`, and `run-local.ps1` to bridge the private root
`.env` into process environment variables without printing them. Agent 2 uses
the one account for both of its schemas, so the `USER_DB_*` names are reused;
`.env.example` defines no `GROUP_DB_*` names and changing that shared file
requires a change request to its owner. Server port: **8083** (proposed team
assignment for group-service; user-service remains on 8081 until the port
conflict with auth-service is resolved by approval).

## 10. Business rules and their tests

| Rule | Where enforced | Verified by |
|---|---|---|
| Creating a group creates the OWNER membership for the creator | `GroupService.createGroup` | `GroupServiceTest` |
| Only the OWNER membership may update a group | `GroupService.updateGroup` | `GroupServiceTest`, `GroupControllerTest` |
| Listing returns only groups the user belongs to | `GroupService.listGroupsForMember` | `GroupServiceTest` |
| Only the owner may create invitations | `InvitationService.createInvitation` | `InvitationServiceTest` |
| No re-inviting an existing member; no duplicate pending invitation | same method | `InvitationServiceTest` |
| Only the invited user may answer; only PENDING invitations can be answered | `InvitationService.requireInvitationCanBeAnsweredBy` | `InvitationServiceTest`, `InvitationControllerTest` |
| Accepting creates a MEMBER membership transactionally | `InvitationService.acceptInvitation` | `InvitationServiceTest` |
| Rejection never creates a membership | `InvitationService.rejectInvitation` | `InvitationServiceTest` |

**Identity caveat (important):** the "acting user" id arrives in the request
payload because Auth's JWT contract does not exist yet. The owner/invitee
checks therefore compare unverified, client-supplied values today. This is
labeled in `SecurityConfig`, in the DTOs and here; it becomes cryptographic
enforcement the moment JWT verification is integrated.

## 11. API reference with examples

| Method | Path | Result |
|---|---|---|
| POST | `/api/groups` | 201 with group + owner member |
| GET | `/api/groups/{groupId}` | 200 with group + member list |
| GET | `/api/groups?memberUserId={id}` | 200 with summary list |
| PUT | `/api/groups/{groupId}` | 200 (owner only) |
| POST | `/api/groups/{groupId}/invitations` | 201 PENDING invitation (owner only) |
| GET | `/api/invitations/{invitationId}` | 200 invitation |
| POST | `/api/invitations/{invitationId}/accept` | 200 ACCEPTED + membership |
| POST | `/api/invitations/{invitationId}/reject` | 200 DECLINED |

Create group:

```
POST http://localhost:8083/api/groups
{"name":"Hiking Club","description":"Weekend hikes","createdByUserId":"owner-1"}

→ 201
{"groupId":"<uuid>","name":"Hiking Club","description":"Weekend hikes",
 "createdByUserId":"owner-1","createdAt":"2026-12-18T04:00:00Z",
 "members":[{"userId":"owner-1","role":"OWNER","memberSince":"2026-12-18T04:00:00Z"}]}
```

Invite and accept:

```
POST /api/groups/{groupId}/invitations
{"inviteeUserId":"member-2","invitedByUserId":"owner-1"}
→ 201 {"invitationId":"<uuid>","groupId":"<uuid>","inviteeUserId":"member-2",
       "invitedByUserId":"owner-1","status":"PENDING","createdAt":"..."}

POST /api/invitations/{invitationId}/accept
{"actingUserId":"member-2"}
→ 200 { ... "status":"ACCEPTED" }
```

Errors use the same envelope as User Service (`GROUP_NOT_FOUND` 404,
`GROUP_OPERATION_FORBIDDEN` 403, `INVALID_INVITATION_STATE` /
`DUPLICATE_INVITATION` 409, `VALIDATION_ERROR` 400 with field details).

## 12. How to start and test

```
.\run-local.ps1        # from services/group-service
.\mvnw.cmd test        # unit + HTTP-layer tests, no database needed
```

The first real start applies Flyway `V1` to `group_service`; run that only
after shared-database approval.

## 13. Communication with other microservices

Group Service persists only identifiers. The agreed integration boundary for
displaying profile data is a REST call to User Service's
`GET /api/users/{userId}` through the NGINX gateway; it is **not implemented
yet** because gateway routing and the shared API-contract index do not exist.
When added, it will live in a small client class behind an interface so the
domain code stays testable. No notification, event or authentication behavior
is implemented — out of scope for this service.

## 14. Interview-style questions

1. **Why a separate membership table instead of a member list on the group?**
   Membership is its own fact with its own lifecycle (role, join timestamp);
   a normalized table avoids duplicated user data and makes role changes a
   single-row update.
2. **Why store user ids as plain columns?** Database-per-schema ownership
   forbids cross-service foreign keys; identifiers plus API lookups keep the
   services independently evolvable.
3. **Why accept an invitation in one transaction?** The membership insert and
   the status update must succeed or fail together, otherwise a partial
   failure could double-apply an invitation later.
4. **Why a UNIQUE(group_id, user_id) constraint if the service also checks?**
   Application checks are race-prone under concurrent requests; the database
   constraint is the final guarantee.
5. **Why roles as strings, not an enum type?** Keep persistence simple and
   migration-friendly; constants (`ROLE_OWNER`, `ROLE_MEMBER`) centralize the
   vocabulary the tests rely on.
6. **What changes when JWT arrives?** `requestingUserId`/`actingUserId`
   payload fields are replaced by the token subject; `SecurityConfig` gains
   token verification; owner checks compare the verified subject.

---

## Verified status

- Build: `mvnw test` → BUILD SUCCESS.
- Tests: 31 run, 0 failures (structural 1, group service 6, invitation
  service 9, group controller 8, invitation controller 7).
- Flyway migration `V1` written but **not applied** (shared-database approval
  required).
- JWT security and the User Service lookup client are documented blocked
  integration points.
