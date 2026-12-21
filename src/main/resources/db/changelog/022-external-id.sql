-- The account's id at the shared identity provider (the OIDC "sub"). Existing users are linked on their first login there,
-- by their verified email address. A unique column allows many NULLs (users who have not logged in yet).
ALTER TABLE app_user ADD COLUMN external_id VARCHAR(64);
ALTER TABLE app_user ADD CONSTRAINT uq_app_user_external_id UNIQUE (external_id);
