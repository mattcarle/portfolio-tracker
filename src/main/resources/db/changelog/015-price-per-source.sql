-- A security can now have a price from each source on the same date (Yahoo and FT.com).
ALTER TABLE price DROP CONSTRAINT uq_price_security_date;
ALTER TABLE price ADD CONSTRAINT uq_price_security_date_source UNIQUE (security_id, date, source);
