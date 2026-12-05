-- A portfolio has a free-text description rather than the name of its provider.
ALTER TABLE portfolio RENAME COLUMN provider_name TO description;
