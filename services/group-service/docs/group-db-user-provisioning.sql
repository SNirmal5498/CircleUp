-- ============================================================================
-- CircleUp Agent 2 — Shared Least-Privilege PostgreSQL Role Script (Option A)
-- Role:     circleup_agent2  (single role for BOTH User Service & Group Service)
-- Database: circleup_wxgv
-- Schemas:  user_service, group_service
-- Owner:    circleup_wxgv_user (schema & migration owner)
--
-- IMPORTANT:
--   * FOR DBA REVIEW AND CONTROLLED EXECUTION ONLY. DO NOT AUTO-EXECUTE.
--   * DO NOT create a separate circleup_group_app role.
--   * DO NOT commit or place real passwords in CLI arguments or source files.
--   * DO NOT drop circleup_agent2 (shared by User Service & Group Service).
--
-- SAFE EXECUTION PROCEDURE:
--   1. Connect using your approved DBA credential mechanism (interactive -W
--      prompt or approved credential manager) with TLS and stop-on-error:
--      psql "host=<DB_HOST> port=5432 dbname=circleup_wxgv user=circleup_wxgv_user sslmode=require" -v ON_ERROR_STOP=1 -W
--   2. Run Section 1 read-only pre-checks FIRST and verify baseline state.
--   3. Execute Section 2 inside ONE transaction.
--      RENDER / PG 16+ PRIVILEGE LIMITATION:
--        circleup_wxgv_user has CREATEROLE and is NOT a superuser.
--        On PostgreSQL 16/17, ALTER TABLE ... OWNER TO requires the executing
--        role to hold ownership/membership authority over circleup_agent2
--        (with SET OPTION), and ALTER ROLE requires ADMIN OPTION on
--        circleup_agent2 (automatic only if circleup_wxgv_user created it).
--        If Render rejects ALTER ROLE or ALTER TABLE OWNER, ROLLBACK and ask
--        an authorized database administrator to resolve the prerequisite.
--        DO NOT grant superuser or broad administrative privileges as a workaround.
--   4. Inspect EVERY result returned by Section 2(i) before deciding.
--      ROLLBACK on any error or unexpected value.
--      COMMIT ONLY after EVERY expected result in Section 2(i) passes.
--   5. Run Section 3 post-commit checks as circleup_agent2.
-- ============================================================================

-- ============================================================================
-- 1. READ-ONLY PRE-CHECKS (run BEFORE starting the transaction)
-- ============================================================================
SELECT rolname, rolsuper, rolcreatedb, rolcreaterole, rolinherit, rolcanlogin, rolreplication, rolbypassrls
FROM pg_roles
WHERE rolname = 'circleup_agent2';

SELECT r.rolname AS member_of, m.admin_option
FROM pg_auth_members m
JOIN pg_roles r ON r.oid = m.roleid
JOIN pg_roles u ON u.oid = m.member
WHERE u.rolname = 'circleup_agent2';   -- Expected: 0 rows

SELECT nspname, pg_get_userbyid(nspowner) AS schema_owner,
       has_schema_privilege('public', nspname, 'USAGE') AS public_usage,
       has_schema_privilege('public', nspname, 'CREATE') AS public_create,
       has_schema_privilege('circleup_agent2', nspname, 'USAGE') AS agent2_usage,
       has_schema_privilege('circleup_agent2', nspname, 'CREATE') AS agent2_create
FROM pg_namespace
WHERE nspname IN ('public','auth','user_service','group_service','expense_service','media_service')
ORDER BY nspname;

SELECT schemaname, tablename, tableowner
FROM pg_tables
WHERE schemaname IN ('user_service','group_service')
ORDER BY schemaname, tablename;

-- ============================================================================
-- 2. TRANSACTIONAL OPTION A TRANSITION (DBA EXECUTION BOUNDARY)
--    Run (a)..(i) inside ONE transaction with psql -v ON_ERROR_STOP=1.
--    Issue ROLLBACK if ANY statement errors (including Render rejecting
--    ALTER ROLE / ownership transfer) or ANY check in (i) differs from the
--    expected matrix. Issue COMMIT ONLY after ALL checks in (i) pass.
-- ============================================================================
/*
BEGIN;

-- (a) Transfer ownership of ONLY the 6 verified Agent 2 tables to circleup_wxgv_user
--     (Preserves all indexes, constraints, and Flyway history rows intact.)
ALTER TABLE user_service.users                 OWNER TO circleup_wxgv_user;
ALTER TABLE user_service.flyway_schema_history OWNER TO circleup_wxgv_user;
ALTER TABLE group_service.groups               OWNER TO circleup_wxgv_user;
ALTER TABLE group_service.group_memberships    OWNER TO circleup_wxgv_user;
ALTER TABLE group_service.invitations          OWNER TO circleup_wxgv_user;
ALTER TABLE group_service.flyway_schema_history OWNER TO circleup_wxgv_user;

-- (b) Optional defense-in-depth role tightening (0 memberships already exist)
ALTER ROLE circleup_agent2 WITH NOINHERIT;

-- (c) Ensure database CONNECT only and no direct grants on unrelated schemas
REVOKE CREATE ON DATABASE circleup_wxgv FROM circleup_agent2;
GRANT CONNECT ON DATABASE circleup_wxgv TO circleup_agent2;
REVOKE ALL ON SCHEMA auth FROM circleup_agent2;
REVOKE ALL ON SCHEMA expense_service FROM circleup_agent2;
REVOKE ALL ON SCHEMA media_service FROM circleup_agent2;

-- (d) Reset all existing table-level grants on the 6 approved Agent 2 tables
--     before applying exact least-privilege grants.
--     (PostgreSQL GRANT is additive; REVOKE ALL removes any prior DELETE,
--      TRUNCATE, REFERENCES, TRIGGER, or Flyway history write grants.)
REVOKE ALL PRIVILEGES ON TABLE
    user_service.users,
    user_service.flyway_schema_history,
    group_service.groups,
    group_service.group_memberships,
    group_service.invitations,
    group_service.flyway_schema_history
FROM circleup_agent2;

-- (e) Grant schema USAGE and minimal runtime DML on user_service
GRANT USAGE ON SCHEMA user_service TO circleup_agent2;
GRANT SELECT, INSERT, UPDATE ON TABLE user_service.users TO circleup_agent2;
GRANT SELECT ON TABLE user_service.flyway_schema_history TO circleup_agent2;

-- (f) Grant schema USAGE and minimal runtime DML on group_service
--     (UPDATE covers SELECT ... FOR UPDATE locking on groups & invitations)
GRANT USAGE ON SCHEMA group_service TO circleup_agent2;
GRANT SELECT, INSERT, UPDATE ON TABLE group_service.groups TO circleup_agent2;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE group_service.group_memberships TO circleup_agent2;
GRANT SELECT, INSERT, UPDATE ON TABLE group_service.invitations TO circleup_agent2;
GRANT SELECT ON TABLE group_service.flyway_schema_history TO circleup_agent2;

-- (g) Revoke runtime DDL / CREATE privileges on both Agent 2 schemas
REVOKE CREATE ON SCHEMA user_service, group_service FROM circleup_agent2;

-- (h) Default privileges for future objects created by migration owner circleup_wxgv_user
ALTER DEFAULT PRIVILEGES FOR ROLE circleup_wxgv_user IN SCHEMA user_service
    GRANT SELECT, INSERT, UPDATE ON TABLES TO circleup_agent2;
ALTER DEFAULT PRIVILEGES FOR ROLE circleup_wxgv_user IN SCHEMA user_service
    GRANT USAGE, SELECT ON SEQUENCES TO circleup_agent2;
ALTER DEFAULT PRIVILEGES FOR ROLE circleup_wxgv_user IN SCHEMA group_service
    GRANT SELECT, INSERT, UPDATE ON TABLES TO circleup_agent2;
ALTER DEFAULT PRIVILEGES FOR ROLE circleup_wxgv_user IN SCHEMA group_service
    GRANT USAGE, SELECT ON SEQUENCES TO circleup_agent2;

-- (i) In-transaction verification — check EVERY result before COMMIT:
-- 1) Role flags: expect rolinherit=f, rolsuper=f, rolcreatedb=f, rolcreaterole=f
SELECT rolname, rolinherit, rolsuper, rolcreatedb, rolcreaterole
FROM pg_roles
WHERE rolname = 'circleup_agent2';

-- 2) Role memberships: expect 0 rows
SELECT r.rolname AS member_of, m.admin_option
FROM pg_auth_members m
JOIN pg_roles r ON r.oid = m.roleid
JOIN pg_roles u ON u.oid = m.member
WHERE u.rolname = 'circleup_agent2';

-- 3) Table ownership: expect all 6 approved Agent 2 tables owned by circleup_wxgv_user
SELECT schemaname, tablename, tableowner
FROM pg_tables
WHERE schemaname IN ('user_service','group_service')
ORDER BY schemaname, tablename;

-- 4) Schema privileges:
--    user_service, group_service         -> agent2_usage=t, agent2_create=f
--    auth, expense_service, media_service -> agent2_usage=f, agent2_create=f
SELECT nspname,
       has_schema_privilege('circleup_agent2', nspname, 'USAGE') AS agent2_usage,
       has_schema_privilege('circleup_agent2', nspname, 'CREATE') AS agent2_create
FROM pg_namespace
WHERE nspname IN ('auth','user_service','group_service','expense_service','media_service')
ORDER BY nspname;

-- 5) Table-level DML privileges for every Agent 2 table:
--    group_service.flyway_schema_history -> sel=t, ins=f, upd=f, del=f, trunc=f
--    group_service.group_memberships     -> sel=t, ins=t, upd=t, del=t, trunc=f
--    group_service.groups                -> sel=t, ins=t, upd=t, del=f, trunc=f
--    group_service.invitations           -> sel=t, ins=t, upd=t, del=f, trunc=f
--    user_service.flyway_schema_history  -> sel=t, ins=f, upd=f, del=f, trunc=f
--    user_service.users                  -> sel=t, ins=t, upd=t, del=f, trunc=f
SELECT schemaname || '.' || tablename AS table_name,
       has_table_privilege('circleup_agent2', schemaname || '.' || tablename, 'SELECT') AS sel,
       has_table_privilege('circleup_agent2', schemaname || '.' || tablename, 'INSERT') AS ins,
       has_table_privilege('circleup_agent2', schemaname || '.' || tablename, 'UPDATE') AS upd,
       has_table_privilege('circleup_agent2', schemaname || '.' || tablename, 'DELETE') AS del,
       has_table_privilege('circleup_agent2', schemaname || '.' || tablename, 'TRUNCATE') AS trunc
FROM pg_tables
WHERE schemaname IN ('user_service','group_service')
ORDER BY table_name;

-- Only if EVERY check (1)-(5) above matches expectations EXACTLY:
COMMIT;
-- Otherwise:
-- ROLLBACK;
*/

-- ============================================================================
-- 3. Post-Commit Non-Destructive Checks (run as circleup_agent2, -W prompt)
-- ============================================================================
-- Re-run verification queries (1)-(5) from Section 2(i) as circleup_agent2,
-- then confirm the following read/denial checks:
--
-- Expected SUCCEED:
--   SELECT count(*) FROM user_service.users;
--   SELECT count(*) FROM group_service.groups;
--   SELECT count(*) FROM group_service.group_memberships;
--   SELECT count(*) FROM group_service.invitations;
--   SELECT count(*) FROM user_service.flyway_schema_history;
--   SELECT count(*) FROM group_service.flyway_schema_history;
--
-- Expected FAIL (permission denied):
--   SELECT 1 FROM auth.users LIMIT 1;
--   SELECT 1 FROM expense_service.expenses LIMIT 1;
--   SELECT 1 FROM media_service.albums LIMIT 1;
--   BEGIN; CREATE TABLE group_service._isolation_probe(id int); ROLLBACK;
--   BEGIN; CREATE TABLE user_service._isolation_probe(id int); ROLLBACK;
--   BEGIN; DELETE FROM group_service.flyway_schema_history WHERE false; ROLLBACK;
--   BEGIN; DELETE FROM user_service.flyway_schema_history WHERE false; ROLLBACK;

-- ============================================================================
-- 4. Safe Group-Only Rollback (DO NOT DROP circleup_agent2 or revoke user_service!)
-- ============================================================================
/*
-- Revert ONLY group_service ownership/CREATE if Option A must be rolled back for Group Service:
-- BEGIN;
-- ALTER TABLE group_service.groups                OWNER TO circleup_agent2;
-- ALTER TABLE group_service.group_memberships     OWNER TO circleup_agent2;
-- ALTER TABLE group_service.invitations           OWNER TO circleup_agent2;
-- ALTER TABLE group_service.flyway_schema_history OWNER TO circleup_agent2;
-- GRANT CREATE ON SCHEMA group_service TO circleup_agent2;
-- GRANT INSERT, UPDATE, DELETE ON TABLE group_service.flyway_schema_history TO circleup_agent2;
-- COMMIT;
*/
