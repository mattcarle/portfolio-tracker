ALTER TABLE security ADD COLUMN currency CHAR(3);        -- ISO 4217 code, e.g. 'USD'
ALTER TABLE security ADD COLUMN exchange VARCHAR(50);    -- exchange code/name, e.g. 'NASDAQ'
