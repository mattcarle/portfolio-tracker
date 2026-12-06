-- A transfer between portfolios is recorded as two TRANSFER transactions, one in each portfolio; each points at the
-- other so that deleting one can delete both.
ALTER TABLE transaction ADD COLUMN linked_transaction_id BIGINT REFERENCES transaction (id) ON DELETE SET NULL;
