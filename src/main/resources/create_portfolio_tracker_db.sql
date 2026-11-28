-- =====================================================================
-- create_portfolio_tracker_db.sql
-- Creates the portfolio_tracker database, roles, schema and privileges.
--
-- Run as a superuser (e.g. postgres) using psql:
--     psql -U postgres -f create_portfolio_tracker_db.sql
--
-- Before running: replace every CHANGE_ME_* placeholder below.
-- Do not commit real passwords; use a secrets manager.
-- =====================================================================

\set ON_ERROR_STOP on

-- ---------------------------------------------------------------------
-- 1. Roles
-- ---------------------------------------------------------------------

-- Group roles: hold privileges, cannot log in
CREATE ROLE portfolio_tracker_rw       NOLOGIN;
CREATE ROLE portfolio_tracker_readonly NOLOGIN;

-- Owner / DDL role: owns all objects, used by migrations and deployments only
CREATE ROLE portfolio_tracker_owner LOGIN PASSWORD 'CHANGE_ME_OWNER_PASSWORD';

-- Application login: DML only, member of the rw group
CREATE ROLE portfolio_tracker_app LOGIN PASSWORD 'CHANGE_ME_APP_PASSWORD'
    IN ROLE portfolio_tracker_rw;

-- ---------------------------------------------------------------------
-- 2. (Optional) Tablespace
--    Uncomment only if you want data on a separate disk. The directory
--    must already exist, be empty, and be owned by the postgres OS user.
--    Not available on most managed services.
-- ---------------------------------------------------------------------
-- CREATE TABLESPACE portfolio_tracker_ts LOCATION '/data/pg/portfolio_tracker_ts';

-- ---------------------------------------------------------------------
-- 3. Database
-- ---------------------------------------------------------------------
CREATE DATABASE portfolio_tracker
    OWNER    portfolio_tracker_owner
    ENCODING 'UTF8'
    -- TABLESPACE portfolio_tracker_ts   -- uncomment if using the tablespace above
    ;

REVOKE ALL ON DATABASE portfolio_tracker FROM PUBLIC;
GRANT CONNECT ON DATABASE portfolio_tracker
    TO portfolio_tracker_rw, portfolio_tracker_readonly;

-- ---------------------------------------------------------------------
-- 4. Switch to the new database
-- ---------------------------------------------------------------------
\connect portfolio_tracker

-- ---------------------------------------------------------------------
-- 5. Schema
-- ---------------------------------------------------------------------
REVOKE CREATE ON SCHEMA public FROM PUBLIC;

CREATE SCHEMA app AUTHORIZATION portfolio_tracker_owner;

-- search_path is a per-role setting and is not inherited from group roles,
-- so set it on each login role.
ALTER ROLE portfolio_tracker_owner SET search_path = app;
ALTER ROLE portfolio_tracker_app   SET search_path = app;

-- ---------------------------------------------------------------------
-- 6. Privileges on the group roles (never on individual logins)
-- ---------------------------------------------------------------------
GRANT USAGE ON SCHEMA app
    TO portfolio_tracker_rw, portfolio_tracker_readonly;

-- Existing objects (none yet; harmless and useful if the script is re-run)
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA app
    TO portfolio_tracker_rw;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA app
    TO portfolio_tracker_rw;
GRANT SELECT ON ALL TABLES IN SCHEMA app
    TO portfolio_tracker_readonly;

-- Future objects created by the owner role
ALTER DEFAULT PRIVILEGES FOR ROLE portfolio_tracker_owner IN SCHEMA app
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO portfolio_tracker_rw;
ALTER DEFAULT PRIVILEGES FOR ROLE portfolio_tracker_owner IN SCHEMA app
    GRANT USAGE, SELECT ON SEQUENCES TO portfolio_tracker_rw;
ALTER DEFAULT PRIVILEGES FOR ROLE portfolio_tracker_owner IN SCHEMA app
    GRANT SELECT ON TABLES TO portfolio_tracker_readonly;

-- Uncomment if the application calls functions/procedures:
-- ALTER DEFAULT PRIVILEGES FOR ROLE portfolio_tracker_owner IN SCHEMA app
--     GRANT EXECUTE ON FUNCTIONS TO portfolio_tracker_rw;

-- ---------------------------------------------------------------------
-- 7. Optional: extensions (require superuser)
-- ---------------------------------------------------------------------
-- CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- ---------------------------------------------------------------------
-- 8. Optional: add a read-only login (e.g. for reporting)
-- ---------------------------------------------------------------------
-- CREATE ROLE reporting_user LOGIN PASSWORD 'CHANGE_ME_REPORTING_PASSWORD'
--     IN ROLE portfolio_tracker_readonly;
-- ALTER ROLE reporting_user SET search_path = app;

-- ---------------------------------------------------------------------
-- Post-run reminders
-- ---------------------------------------------------------------------
-- * Run migrations/DDL as portfolio_tracker_owner so default privileges apply.
-- * The application connects as portfolio_tracker_app.
-- * Add pg_hba.conf entries (scram-sha-256) restricting who can connect from where.
