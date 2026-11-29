-- Cash is held per currency: a portfolio has one balance row per date per currency.
ALTER TABLE cash_balance ALTER COLUMN currency SET NOT NULL;
ALTER TABLE cash_balance DROP CONSTRAINT uq_cash_balance_portfolio_date;
ALTER TABLE cash_balance ADD CONSTRAINT uq_cash_balance_portfolio_date_currency UNIQUE (portfolio_id, as_of_date, currency);
