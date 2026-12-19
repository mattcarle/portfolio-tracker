-- Which price source a security's value is calculated from when both have a price for a date (the other fills any gaps).
ALTER TABLE security ADD COLUMN preferred_source VARCHAR(10) NOT NULL DEFAULT 'YAHOO';
ALTER TABLE security ADD CONSTRAINT ck_security_preferred_source CHECK (preferred_source IN ('YAHOO', 'FT'));
