-- Splits TRANSFER into four types: INTERNAL_CASH and INTERNAL_HOLDING move cash or a holding between two of the
-- user's portfolios (two linked legs); IN and OUT bring a holding in from, or send it out to, outside the portfolios
-- (one leg, no cash).
ALTER TABLE transaction DROP CONSTRAINT ck_transaction_type;
UPDATE transaction SET type = 'TRANSFER_INTERNAL_HOLDING' WHERE type = 'TRANSFER' AND security_id IS NOT NULL;
UPDATE transaction SET type = 'TRANSFER_INTERNAL_CASH' WHERE type = 'TRANSFER';
ALTER TABLE transaction ADD CONSTRAINT ck_transaction_type CHECK (type IN
    ('BUY', 'SELL', 'DEPOSIT', 'WITHDRAWAL', 'DIVIDEND', 'INTEREST', 'FEE', 'TAX', 'OTHER',
     'TRANSFER_INTERNAL_CASH', 'TRANSFER_INTERNAL_HOLDING', 'TRANSFER_IN', 'TRANSFER_OUT'));
