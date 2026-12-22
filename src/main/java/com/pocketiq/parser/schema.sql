CREATE TABLE IF NOT EXISTS bank_statements (
    id                      BIGSERIAL PRIMARY KEY,
    user_id                 VARCHAR(128) NOT NULL,
    username                VARCHAR(150) NOT NULL,
    bank_code               VARCHAR(32)  NOT NULL,
    opening_balance         NUMERIC(19, 2),
    total_deposits          NUMERIC(19, 2),
    total_withdrawals       NUMERIC(19, 2),
    closing_balance         NUMERIC(19, 2),
    parse_status            VARCHAR(24)  NOT NULL,
    skipped_steps           VARCHAR(500),
    skipped_activity_rows   INT          NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_bank_statements_user_id
    ON bank_statements (user_id);

CREATE TABLE IF NOT EXISTS bank_statement_transactions (
    id              BIGSERIAL PRIMARY KEY,
    statement_id    BIGINT         NOT NULL REFERENCES bank_statements (id) ON DELETE CASCADE,
    user_id         VARCHAR(128)   NOT NULL,
    username        VARCHAR(150)   NOT NULL,
    tx_date         DATE,
    description     VARCHAR(255),
    withdrawals     NUMERIC(19, 2),
    deposits        NUMERIC(19, 2),
    balance         NUMERIC(19, 2),
    created_at      TIMESTAMPTZ    NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_tx_statement_id
    ON bank_statement_transactions (statement_id);

CREATE INDEX IF NOT EXISTS idx_tx_user_id
    ON bank_statement_transactions (user_id);