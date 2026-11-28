-- Grants for the application user (run as portfolio_tracker_owner)
-- Tables live in the "app" schema (the owner's default search_path).

GRANT USAGE ON SCHEMA app TO portfolio_tracker_app;

GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA app TO portfolio_tracker_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA app TO portfolio_tracker_app;

-- Apply the same grants automatically to objects the owner creates in future
ALTER DEFAULT PRIVILEGES IN SCHEMA app
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO portfolio_tracker_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA app
    GRANT USAGE, SELECT ON SEQUENCES TO portfolio_tracker_app;
