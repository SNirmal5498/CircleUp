-- Disposable E2E test schema bootstrap for CircleUp isolated PostgreSQL.
-- Never run against shared or production databases.
CREATE SCHEMA IF NOT EXISTS auth;
CREATE SCHEMA IF NOT EXISTS group_service;
