-- Currency columns must hold a code from the currency table.
ALTER TABLE security     ADD CONSTRAINT fk_security_currency     FOREIGN KEY (currency) REFERENCES currency (code);
ALTER TABLE transaction  ADD CONSTRAINT fk_transaction_currency  FOREIGN KEY (currency) REFERENCES currency (code);
ALTER TABLE cash_balance ADD CONSTRAINT fk_cash_balance_currency FOREIGN KEY (currency) REFERENCES currency (code);
