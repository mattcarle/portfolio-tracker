ALTER TABLE transaction ADD COLUMN cash_amount NUMERIC(20, 4);   -- signed change to cash (negative = cash out)
ALTER TABLE transaction ADD COLUMN currency    CHAR(3);          -- ISO 4217 code of cash_amount
