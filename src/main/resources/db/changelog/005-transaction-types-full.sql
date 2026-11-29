-- Final transaction type list: restores the other types and renames WITHDRAW back to WITHDRAWAL.
UPDATE transaction SET type = 'WITHDRAWAL' WHERE type = 'WITHDRAW';
ALTER TABLE transaction DROP CONSTRAINT ck_transaction_type;
ALTER TABLE transaction ADD CONSTRAINT ck_transaction_type CHECK (type IN
    ('BUY', 'SELL', 'DEPOSIT', 'WITHDRAWAL', 'DIVIDEND', 'INTEREST', 'FEE', 'TAX', 'TRANSFER', 'OTHER'));
