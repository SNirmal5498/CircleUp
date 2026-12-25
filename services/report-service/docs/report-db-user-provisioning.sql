-- CircleUp Report Service — DBA Provisioning Template (RS-06)
-- Execute ONLY by an authorized DBA against shared database 'circleup_wxgv'.
-- Never hardcode or commit passwords; substitute secrets out-of-band.
--
-- Separation of duties (Option A):
--   Migration/schema owner: circleup_wxgv_user (runs Flyway V1, V2, ... out-of-band)
--   Runtime role:           <REPORT_DB_USERNAME> (e.g. circleup_agent4 or dedicated role)
--                           SPRING_FLYWAY_ENABLED=false in production runtime.

BEGIN;

CREATE SCHEMA IF NOT EXISTS report_service AUTHORIZATION circleup_wxgv_user;

-- Ensure runtime role has no superuser/DDL/inherited privileges (if dedicated role is used):
-- CREATE ROLE circleup_report_app LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD '<from-secret-store>';

REVOKE ALL ON SCHEMA report_service FROM PUBLIC;
GRANT USAGE ON SCHEMA report_service TO circleup_agent4;

-- Runtime data privileges (after Flyway migrations have been executed by circleup_wxgv_user):
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE report_service.reports TO circleup_agent4;
GRANT SELECT, INSERT ON TABLE report_service.moderation_actions TO circleup_agent4;
GRANT SELECT ON TABLE report_service.flyway_schema_history TO circleup_agent4;

-- Ensure future tables created by migration owner stay isolated to report_service:
ALTER DEFAULT PRIVILEGES FOR ROLE circleup_wxgv_user IN SCHEMA report_service
    REVOKE ALL ON TABLES FROM PUBLIC;

COMMIT;

-- Read-only verification queries:
-- SELECT schema_name, pg_get_userbyid(nspowner) AS owner
-- FROM information_schema.schemata s JOIN pg_namespace n ON n.nspname = s.schema_name
-- WHERE schema_name = 'report_service';
--
-- SELECT table_name, privilege_type
-- FROM information_schema.role_table_grants
-- WHERE table_schema = 'report_service' AND grantee = 'circleup_agent4'
-- ORDER BY table_name, privilege_type;
