-- =============================================================================
-- CircleUp PostgreSQL Least-Privilege Role Isolation Plan (DRAFT — DO NOT APPLY)
-- Target database: circleup_wxgv (Render PostgreSQL 17.12)
-- Status: REQUIRES SEPARATE DATABASE CHANGE APPROVAL
--
-- Current verified state (read-only audit 2026-12-23):
--   auth            owner=circleup_wxgv_user  ACL: circleup_agent1=UC
--   user_service    owner=circleup_wxgv_user  ACL: circleup_agent2=UC
--   group_service   owner=circleup_wxgv_user  ACL: circleup_agent2=UC
--   expense_service owner=circleup_wxgv_user  ACL: circleup_agent3=UC
--   media_service   owner=circleup_wxgv_user  ACL: circleup_agent4=UC (tables owned by circleup_agent4)
--   call_service    owner=circleup_wxgv_user  ACL: circleup_agent4=UC (tables owned by circleup_agent4)
--   report_service  owner=circleup_wxgv_user  ACL: circleup_agent4=UC (tables owned by circleup_agent4)
--
-- Goals:
--   1. One dedicated non-superuser, NOINHERIT runtime role per service.
--   2. Runtime roles get USAGE only (NO CREATE/DDL) on their own schema.
--   3. Migration/schema/table ownership stays with circleup_wxgv_user.
--   4. report_service.moderation_actions is append-only (SELECT, INSERT only).
--   5. Existing agent roles (circleup_agent1..4) remain intact until cutover succeeds.
-- =============================================================================

-- PHASE 1: Create dedicated runtime roles (substitute strong secrets out-of-band)
/*
CREATE ROLE circleup_auth_app    LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD '<from-secret-store>';
CREATE ROLE circleup_user_app    LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD '<from-secret-store>';
CREATE ROLE circleup_group_app   LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD '<from-secret-store>';
CREATE ROLE circleup_expense_app LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD '<from-secret-store>';
CREATE ROLE circleup_media_app   LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD '<from-secret-store>';
CREATE ROLE circleup_call_app    LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD '<from-secret-store>';
CREATE ROLE circleup_report_app  LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD '<from-secret-store>';
*/

-- PHASE 2: Transfer table ownership in Agent 4 schemas to migration owner
-- (Prerequisite so runtime roles do not hold implicit owner DDL/DELETE rights)
/*
BEGIN;
ALTER TABLE media_service.albums               OWNER TO circleup_wxgv_user;
ALTER TABLE media_service.media_items          OWNER TO circleup_wxgv_user;
ALTER TABLE media_service.flyway_schema_history OWNER TO circleup_wxgv_user;

ALTER TABLE call_service.call_sessions         OWNER TO circleup_wxgv_user;
ALTER TABLE call_service.call_participants     OWNER TO circleup_wxgv_user;
ALTER TABLE call_service.flyway_schema_history OWNER TO circleup_wxgv_user;

ALTER TABLE report_service.reports               OWNER TO circleup_wxgv_user;
ALTER TABLE report_service.moderation_actions    OWNER TO circleup_wxgv_user;
ALTER TABLE report_service.flyway_schema_history OWNER TO circleup_wxgv_user;
COMMIT;
*/

-- PHASE 3: Grant least-privilege schema, table, and sequence access
/*
BEGIN;
-- Auth Service
REVOKE ALL ON SCHEMA auth FROM PUBLIC;
GRANT USAGE ON SCHEMA auth TO circleup_auth_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA auth TO circleup_auth_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA auth TO circleup_auth_app;
GRANT SELECT ON TABLE auth.flyway_schema_history TO circleup_auth_app;
REVOKE INSERT, UPDATE, DELETE ON TABLE auth.flyway_schema_history FROM circleup_auth_app;

-- User Service
REVOKE ALL ON SCHEMA user_service FROM PUBLIC;
GRANT USAGE ON SCHEMA user_service TO circleup_user_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA user_service TO circleup_user_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA user_service TO circleup_user_app;
REVOKE INSERT, UPDATE, DELETE ON TABLE user_service.flyway_schema_history FROM circleup_user_app;

-- Group Service
REVOKE ALL ON SCHEMA group_service FROM PUBLIC;
GRANT USAGE ON SCHEMA group_service TO circleup_group_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA group_service TO circleup_group_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA group_service TO circleup_group_app;
REVOKE INSERT, UPDATE, DELETE ON TABLE group_service.flyway_schema_history FROM circleup_group_app;

-- Expense Service
REVOKE ALL ON SCHEMA expense_service FROM PUBLIC;
GRANT USAGE ON SCHEMA expense_service TO circleup_expense_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA expense_service TO circleup_expense_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA expense_service TO circleup_expense_app;
REVOKE INSERT, UPDATE, DELETE ON TABLE expense_service.flyway_schema_history FROM circleup_expense_app;

-- Media Service
REVOKE ALL ON SCHEMA media_service FROM PUBLIC;
GRANT USAGE ON SCHEMA media_service TO circleup_media_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE media_service.albums, media_service.media_items TO circleup_media_app;
GRANT SELECT ON TABLE media_service.flyway_schema_history TO circleup_media_app;

-- Call Service
REVOKE ALL ON SCHEMA call_service FROM PUBLIC;
GRANT USAGE ON SCHEMA call_service TO circleup_call_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE call_service.call_sessions, call_service.call_participants TO circleup_call_app;
GRANT SELECT ON TABLE call_service.flyway_schema_history TO circleup_call_app;

-- Report Service (moderation_actions is strictly append-only)
REVOKE ALL ON SCHEMA report_service FROM PUBLIC;
GRANT USAGE ON SCHEMA report_service TO circleup_report_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE report_service.reports TO circleup_report_app;
GRANT SELECT, INSERT ON TABLE report_service.moderation_actions TO circleup_report_app;
GRANT SELECT ON TABLE report_service.flyway_schema_history TO circleup_report_app;

-- Default privileges for future tables created by migration owner
ALTER DEFAULT PRIVILEGES FOR ROLE circleup_wxgv_user IN SCHEMA report_service
    REVOKE ALL ON TABLES FROM PUBLIC;
COMMIT;
*/

-- PHASE 4: Cutover requirements before revoking old agent roles
-- 1. Update each service's runtime env (*_DB_USERNAME, *_DB_PASSWORD) and set SPRING_FLYWAY_ENABLED=false.
-- 2. Verify every service starts healthy with ddl-auto=validate.
-- 3. Run future Flyway migrations out-of-band as circleup_wxgv_user.
-- 4. Only after full verification, revoke CREATE (and then USAGE) from circleup_agent1..4 in prod.

-- PHASE 5: Rollback Plan
-- 1. Revert service env vars to existing circleup_agent1..4 credentials.
-- 2. If needed, restore table ownership back to circleup_agent4:
--      ALTER TABLE <schema>.<table> OWNER TO circleup_agent4;
-- 3. Drop newly created *_app roles only after confirming zero active connections.

-- PHASE 6: Read-Only Verification Queries
/*
SELECT nspname, pg_get_userbyid(nspowner) AS owner, nspacl
FROM pg_namespace
WHERE nspname IN ('auth','user_service','group_service','expense_service','media_service','call_service','report_service')
ORDER BY nspname;

SELECT table_schema, table_name, grantee, privilege_type
FROM information_schema.role_table_grants
WHERE table_schema = 'report_service'
  AND grantee = 'circleup_report_app'
ORDER BY table_name, privilege_type;
*/
