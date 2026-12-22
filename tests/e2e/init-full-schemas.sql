-- Disposable full 5-service E2E schema bootstrap. Never run against shared DB.
CREATE SCHEMA IF NOT EXISTS auth;
CREATE SCHEMA IF NOT EXISTS user_service;
CREATE SCHEMA IF NOT EXISTS group_service;
CREATE SCHEMA IF NOT EXISTS expense_service;
CREATE SCHEMA IF NOT EXISTS media_service;
