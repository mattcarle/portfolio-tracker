-- Restrict transaction types to BUY, SELL, DEPOSIT and WITHDRAW. Trades are recorded as BUY or SELL
-- (by the sign of the quantity), so convert any TRADE rows and rename WITHDRAWAL. Any row of another type
-- makes the constraint fail, which is intended: such rows need a decision rather than silent conversion.
UPDATE transaction SET type = CASE WHEN quantity < 0 THEN 'SELL' ELSE 'BUY' END WHERE type = 'TRADE';
UPDATE transaction SET type = 'WITHDRAW' WHERE type = 'WITHDRAWAL';
ALTER TABLE transaction DROP CONSTRAINT ck_transaction_type;
ALTER TABLE transaction ADD CONSTRAINT ck_transaction_type CHECK (type IN ('BUY', 'SELL', 'DEPOSIT', 'WITHDRAW'));
