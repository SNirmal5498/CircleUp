-- V1__create_group_tables.sql
-- Group Service initial migration.
--
-- Target schema: group_service (Flyway default-schema and Hibernate default
-- schema are both configured to group_service, so unqualified table names
-- resolve inside that schema only).
--
-- Design rules honoured:
--   * No cross-service foreign keys: user identifiers are plain text columns
--     because user data belongs to User Service.
--   * Columns mirror the JPA entities exactly so Hibernate validate passes.
--
-- groups: one row per group.
--   groupId (String, @Id)                 -> group_id          VARCHAR(255) PK
--   name (String)                        -> name              VARCHAR(255)
--   description (String)                 -> description       VARCHAR(2000)
--   createdByUserId (String)             -> created_by_user_id VARCHAR(255)
--   createdAt (Instant)                   -> created_at         TIMESTAMP
--
-- group_memberships: who belongs to which group and in which role.
--   membershipId (String, @Id)           -> membership_id     VARCHAR(255) PK
--   groupId (String)                     -> group_id          VARCHAR(255)
--   userId (String)                      -> user_id           VARCHAR(255)
--   role (String: OWNER or MEMBER)       -> role              VARCHAR(20)
--   createdAt (Instant)                   -> created_at         TIMESTAMP
--   Uniqueness of (group_id, user_id) is enforced at the database level
--   because duplicate membership is a data-integrity rule, not just a
--   business preference.
--
-- invitations: one row per issued invitation and its lifecycle state.
--   invitationId (String, @Id)           -> invitation_id     VARCHAR(255) PK
--   groupId (String)                     -> group_id          VARCHAR(255)
--   inviteeUserId (String)               -> invitee_user_id   VARCHAR(255)
--   invitedByUserId (String)             -> invited_by_user_id VARCHAR(255)
--   status (String: PENDING/ACCEPTED/DECLINED) -> status     VARCHAR(20)
--   createdAt (Instant)                   -> created_at         TIMESTAMP
--
CREATE TABLE groups (
    group_id           VARCHAR(255) NOT NULL,
    name               VARCHAR(255),
    description        VARCHAR(2000),
    created_by_user_id VARCHAR(255),
    created_at         TIMESTAMP,
    CONSTRAINT pk_groups PRIMARY KEY (group_id)
);

CREATE TABLE group_memberships (
    membership_id VARCHAR(255) NOT NULL,
    group_id      VARCHAR(255) NOT NULL,
    user_id       VARCHAR(255) NOT NULL,
    role          VARCHAR(20)  NOT NULL,
    created_at    TIMESTAMP,
    CONSTRAINT pk_group_memberships PRIMARY KEY (membership_id),
    CONSTRAINT uq_group_memberships_group_user UNIQUE (group_id, user_id)
);

CREATE TABLE invitations (
    invitation_id     VARCHAR(255) NOT NULL,
    group_id          VARCHAR(255) NOT NULL,
    invitee_user_id   VARCHAR(255) NOT NULL,
    invited_by_user_id VARCHAR(255) NOT NULL,
    status            VARCHAR(20)  NOT NULL,
    created_at        TIMESTAMP,
    CONSTRAINT pk_invitations PRIMARY KEY (invitation_id)
);
