-- Reference data for tests (the real currency table is loaded by Liquibase changeset 009).
-- Hibernate cannot reproduce database defaults, so give created_at the default PostgreSQL has.
ALTER TABLE app_user ALTER COLUMN created_at SET DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE auth_token ALTER COLUMN created_at SET DEFAULT CURRENT_TIMESTAMP;

INSERT INTO currency (code, numeric_code, name, minor_units, is_fund) VALUES
    ('USD', '840', 'US Dollar', 2, FALSE),
    ('GBP', '826', 'Pound Sterling', 2, FALSE),
    ('EUR', '978', 'Euro', 2, FALSE),
    ('JPY', '392', 'Yen', 0, FALSE),
    ('KWD', '414', 'Kuwaiti Dinar', 3, FALSE),
    ('XAU', '959', 'Gold', NULL, FALSE),
    ('CLF', '990', 'Unidad de Fomento', 4, TRUE);
