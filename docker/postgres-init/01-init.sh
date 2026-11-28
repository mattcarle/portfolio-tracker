#!/bin/sh
# Runs once, on first start with an empty data volume. Mirrors
# src/main/resources/create_portfolio_tracker_db.sql, taking passwords from the environment.
set -eu

psql -v ON_ERROR_STOP=1 -U postgres -d postgres \
  -v owner_pw="$DB_OWNER_PASSWORD" -v app_pw="$DB_APP_PASSWORD" <<'SQL'
CREATE ROLE portfolio_tracker_rw       NOLOGIN;
CREATE ROLE portfolio_tracker_readonly NOLOGIN;
CREATE ROLE portfolio_tracker_owner LOGIN PASSWORD :'owner_pw';
CREATE ROLE portfolio_tracker_app   LOGIN PASSWORD :'app_pw' IN ROLE portfolio_tracker_rw;

CREATE DATABASE portfolio_tracker OWNER portfolio_tracker_owner ENCODING 'UTF8';
REVOKE ALL ON DATABASE portfolio_tracker FROM PUBLIC;
GRANT CONNECT ON DATABASE portfolio_tracker TO portfolio_tracker_rw, portfolio_tracker_readonly;
SQL

psql -v ON_ERROR_STOP=1 -U postgres -d portfolio_tracker <<'SQL'
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
CREATE SCHEMA app AUTHORIZATION portfolio_tracker_owner;
ALTER ROLE portfolio_tracker_owner SET search_path = app;
ALTER ROLE portfolio_tracker_app   SET search_path = app;

GRANT USAGE ON SCHEMA app TO portfolio_tracker_rw, portfolio_tracker_readonly;
ALTER DEFAULT PRIVILEGES FOR ROLE portfolio_tracker_owner IN SCHEMA app
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO portfolio_tracker_rw;
ALTER DEFAULT PRIVILEGES FOR ROLE portfolio_tracker_owner IN SCHEMA app
    GRANT USAGE, SELECT ON SEQUENCES TO portfolio_tracker_rw;
ALTER DEFAULT PRIVILEGES FOR ROLE portfolio_tracker_owner IN SCHEMA app
    GRANT SELECT ON TABLES TO portfolio_tracker_readonly;
SQL
