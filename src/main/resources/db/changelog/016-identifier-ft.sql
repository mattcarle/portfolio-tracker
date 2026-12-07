-- FT: the security's symbol at FT.com (e.g. VALL:LSE:GBP), used to fetch its prices from there.
ALTER TABLE identifier DROP CONSTRAINT ck_identifier_type;
ALTER TABLE identifier ADD CONSTRAINT ck_identifier_type
    CHECK (type IN ('CUSIP', 'ISIN', 'SEDOL', 'TICKER', 'FT', 'OTHER'));
