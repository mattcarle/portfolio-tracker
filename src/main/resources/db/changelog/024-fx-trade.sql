-- An FX trade is two linked FX transactions in one portfolio: the cash sold (negative) and the cash bought (positive).
-- The price of both is the rate (units bought per unit sold), which needs more decimal places than a security price.
ALTER TABLE transaction DROP CONSTRAINT ck_transaction_type;
ALTER TABLE transaction ADD CONSTRAINT ck_transaction_type CHECK (type IN
    ('BUY', 'SELL', 'DEPOSIT', 'WITHDRAWAL', 'DIVIDEND', 'INTEREST', 'FEE', 'TAX', 'OTHER',
     'TRANSFER_INTERNAL_CASH', 'TRANSFER_INTERNAL_HOLDING', 'TRANSFER_IN', 'TRANSFER_OUT', 'FX'));
ALTER TABLE transaction ALTER COLUMN price TYPE NUMERIC(24, 10);
