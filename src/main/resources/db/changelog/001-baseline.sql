-- Portfolio Tracker schema (PostgreSQL)

CREATE TABLE app_user (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username      VARCHAR(255) NOT NULL,          -- login name, an email address, except the built-in 'admin'
    first_name    VARCHAR(100),
    last_name     VARCHAR(100),
    email         VARCHAR(255),                   -- NULL for the built-in 'admin'
    password_hash VARCHAR(255) NOT NULL,
    role          VARCHAR(20)  NOT NULL DEFAULT 'USER',
    is_active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_app_user_role CHECK (role IN ('ADMIN', 'USER'))
);
CREATE UNIQUE INDEX uq_app_user_username ON app_user (lower(username));
CREATE UNIQUE INDEX uq_app_user_email    ON app_user (lower(email));

-- Single-use, expiring tokens for email verification and password reset (only a SHA-256 hash is stored)
CREATE TABLE auth_token (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT       NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    token_hash VARCHAR(64)  NOT NULL UNIQUE,
    type       VARCHAR(30)  NOT NULL,
    expires_at TIMESTAMPTZ  NOT NULL,
    used_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_auth_token_type CHECK (type IN ('EMAIL_VERIFICATION', 'PASSWORD_RESET'))
);
CREATE INDEX ix_auth_token_user_id ON auth_token (user_id);

CREATE TABLE portfolio (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    parent_id     BIGINT       REFERENCES portfolio (id) ON DELETE RESTRICT,
    user_id       BIGINT       NOT NULL REFERENCES app_user (id) ON DELETE RESTRICT,
    name          VARCHAR(200) NOT NULL,
    provider_name VARCHAR(200),
    is_active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_portfolio_not_own_parent CHECK (parent_id IS NULL OR parent_id <> id)
);
CREATE INDEX ix_portfolio_user_id   ON portfolio (user_id);
CREATE INDEX ix_portfolio_parent_id ON portfolio (parent_id);

CREATE TABLE security (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       VARCHAR(255) NOT NULL,
    type       VARCHAR(20)  NOT NULL,
    is_active  BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_security_type CHECK (type IN ('STOCK', 'FUND', 'ETF', 'BOND', 'OTHER'))
);

CREATE TABLE identifier (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    security_id BIGINT      NOT NULL REFERENCES security (id) ON DELETE CASCADE,
    type        VARCHAR(20) NOT NULL,
    value       VARCHAR(50) NOT NULL,
    CONSTRAINT ck_identifier_type CHECK (type IN ('CUSIP', 'ISIN', 'SEDOL', 'TICKER', 'OTHER')),
    CONSTRAINT uq_identifier_type_value UNIQUE (type, value),
    CONSTRAINT uq_identifier_security_type UNIQUE (security_id, type)
);

CREATE TABLE holding (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    portfolio_id BIGINT         NOT NULL REFERENCES portfolio (id) ON DELETE CASCADE,
    security_id  BIGINT         NOT NULL REFERENCES security (id)  ON DELETE RESTRICT,
    from_date    DATE           NOT NULL,
    to_date      DATE,                       -- NULL = currently held
    quantity     NUMERIC(20, 6) NOT NULL,    -- fractional units supported
    CONSTRAINT ck_holding_dates    CHECK (to_date IS NULL OR to_date >= from_date),
    CONSTRAINT ck_holding_quantity CHECK (quantity >= 0)
);
CREATE INDEX ix_holding_portfolio_id ON holding (portfolio_id);
CREATE INDEX ix_holding_security_id  ON holding (security_id);
-- At most one open-ended holding per security per portfolio
CREATE UNIQUE INDEX uq_holding_current ON holding (portfolio_id, security_id) WHERE to_date IS NULL;

CREATE TABLE price (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    security_id BIGINT         NOT NULL REFERENCES security (id) ON DELETE CASCADE,
    date        DATE           NOT NULL,
    price       NUMERIC(20, 6) NOT NULL,
    CONSTRAINT ck_price_positive CHECK (price >= 0),
    CONSTRAINT uq_price_security_date UNIQUE (security_id, date)
);

CREATE TABLE cash_balance (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    portfolio_id BIGINT         NOT NULL REFERENCES portfolio (id) ON DELETE CASCADE,
    as_of_date   DATE           NOT NULL,
    balance      NUMERIC(20, 4) NOT NULL DEFAULT 0,
    CONSTRAINT uq_cash_balance_portfolio_date UNIQUE (portfolio_id, as_of_date)
);

CREATE TABLE transaction (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    portfolio_id    BIGINT         NOT NULL REFERENCES portfolio (id) ON DELETE CASCADE,
    date            DATE           NOT NULL,
    security_id     BIGINT         REFERENCES security (id) ON DELETE RESTRICT,
    settlement_date DATE,
    type            VARCHAR(30)    NOT NULL,
    description     VARCHAR(500),
    quantity        NUMERIC(20, 6),
    price           NUMERIC(20, 6),
    reference       VARCHAR(100),
    running_balance NUMERIC(20, 4) NOT NULL,
    CONSTRAINT ck_transaction_type CHECK (type IN
        ('BUY', 'SELL', 'DIVIDEND', 'INTEREST', 'DEPOSIT', 'WITHDRAWAL', 'FEE', 'TAX', 'TRANSFER', 'OTHER')),
    CONSTRAINT ck_transaction_settlement CHECK (settlement_date IS NULL OR settlement_date >= date)
);
CREATE INDEX ix_transaction_portfolio_date ON transaction (portfolio_id, date);
CREATE INDEX ix_transaction_security_id    ON transaction (security_id);
