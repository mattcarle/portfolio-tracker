-- 100 for securities whose market quotes prices in a minor unit of currency (e.g. London in pence); Yahoo
-- price / price_divisor is then in the security's (major) currency.
ALTER TABLE security ADD COLUMN price_divisor SMALLINT NOT NULL DEFAULT 1;
ALTER TABLE security ADD CONSTRAINT ck_security_price_divisor CHECK (price_divisor IN (1, 100));
