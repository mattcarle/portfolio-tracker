-- Daily foreign exchange rates: rate is the number of units of quote_currency that one unit of base_currency
-- buys (GBP/USD = 1.27 means 1 GBP = 1.27 USD), as Yahoo Finance quotes the pair "GBPUSD=X". Each source has its own
-- row per pair and date.
CREATE TABLE fx_rate (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    base_currency  CHAR(3)        NOT NULL REFERENCES currency (code),
    quote_currency CHAR(3)        NOT NULL REFERENCES currency (code),
    date           DATE           NOT NULL,
    rate           NUMERIC(24, 10) NOT NULL,
    source         VARCHAR(10)    NOT NULL DEFAULT 'YAHOO',
    as_of          TIMESTAMP WITH TIME ZONE,
    CONSTRAINT uq_fx_rate UNIQUE (base_currency, quote_currency, date, source),
    CONSTRAINT ck_fx_rate_positive CHECK (rate > 0),
    CONSTRAINT ck_fx_rate_pair CHECK (base_currency <> quote_currency)
);
CREATE INDEX ix_fx_rate_pair_date ON fx_rate (base_currency, quote_currency, date);

-- The currency each user's totals across currencies are shown in.
ALTER TABLE app_user ADD COLUMN reference_currency CHAR(3) NOT NULL DEFAULT 'GBP' REFERENCES currency (code);
