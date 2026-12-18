-- V1__create_users_table.sql
-- User Service initial migration.
--
-- Target schema: user_service (Flyway default-schema and Hibernate default
-- schema are both configured to user_service, so this unqualified table name
-- resolves inside that schema only).
--
-- Column names and types mirror the User entity exactly:
--   userId (String, @Id)        -> user_id       VARCHAR(255) PRIMARY KEY
--   fullName (String)           -> full_name      VARCHAR(255)
--   email (String)              -> email          VARCHAR(255)
--   bio (String)                -> bio             VARCHAR(255)
--   profileImage (String)       -> profile_image   VARCHAR(255)
--
-- Deliberately NOT included (pending agreed-design confirmation):
--   * UNIQUE constraint on email
--   * NOT NULL on any non-key column
--
CREATE TABLE users (
    user_id       VARCHAR(255) NOT NULL,
    full_name     VARCHAR(255),
    email         VARCHAR(255),
    bio           VARCHAR(255),
    profile_image VARCHAR(255),
    CONSTRAINT pk_users PRIMARY KEY (user_id)
);
