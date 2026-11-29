-- Allow TRADE as a transaction type (buys and sells are a single type; the sign of quantity gives the direction)
ALTER TABLE transaction DROP CONSTRAINT ck_transaction_type;
ALTER TABLE transaction ADD CONSTRAINT ck_transaction_type CHECK (type IN
    ('TRADE', 'BUY', 'SELL', 'DIVIDEND', 'INTEREST', 'DEPOSIT', 'WITHDRAWAL', 'FEE', 'TAX', 'TRANSFER', 'OTHER'));
