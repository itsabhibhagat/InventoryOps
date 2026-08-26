-- Payment Intent: core aggregate tracking a payment request
CREATE TABLE payment_intent (
    id                    BIGSERIAL PRIMARY KEY,
    payment_intent_id     VARCHAR(50) NOT NULL UNIQUE,
    idempotency_key       VARCHAR(255) UNIQUE,
    payment_type          VARCHAR(30) NOT NULL,
    reference_id          VARCHAR(100) NOT NULL,
    org_id                VARCHAR(100),
    payee_employee_id     VARCHAR(50),
    payee_name            VARCHAR(200),
    payee_bank_account    VARCHAR(50),
    payee_bank_name       VARCHAR(100),
    payee_ifsc            VARCHAR(20),
    amount                DECIMAL(14, 2) NOT NULL,
    currency              VARCHAR(10) NOT NULL DEFAULT 'INR',
    status                VARCHAR(30) NOT NULL DEFAULT 'CREATED',
    provider_type         VARCHAR(30) NOT NULL,
    payment_mode          VARCHAR(20),
    provider_reference    VARCHAR(255),
    provider_contact_id   VARCHAR(255),
    provider_fund_account_id VARCHAR(255),
    provider_payout_id    VARCHAR(255),
    failure_reason        TEXT,
    metadata              TEXT,
    created_at            TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMP NOT NULL DEFAULT NOW(),
    completed_at          TIMESTAMP
);

CREATE INDEX idx_pi_reference ON payment_intent(reference_id);
CREATE INDEX idx_pi_org ON payment_intent(org_id);
CREATE INDEX idx_pi_status ON payment_intent(status);
CREATE INDEX idx_pi_provider_ref ON payment_intent(provider_reference);
CREATE INDEX idx_pi_payee_employee ON payment_intent(payee_employee_id);

-- Payment Transaction: each provider attempt
CREATE TABLE payment_transaction (
    id                  BIGSERIAL PRIMARY KEY,
    transaction_id      VARCHAR(50) NOT NULL UNIQUE,
    payment_intent_id   BIGINT NOT NULL REFERENCES payment_intent(id),
    provider_type       VARCHAR(30) NOT NULL,
    provider_reference  VARCHAR(255),
    status              VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    amount              DECIMAL(14, 2) NOT NULL,
    payment_mode        VARCHAR(20),
    attempt_number      INTEGER NOT NULL DEFAULT 1,
    failure_reason      TEXT,
    provider_raw_response TEXT,
    created_at          TIMESTAMP NOT NULL DEFAULT NOW(),
    completed_at        TIMESTAMP
);

CREATE INDEX idx_pt_intent ON payment_transaction(payment_intent_id);
CREATE INDEX idx_pt_provider_ref ON payment_transaction(provider_reference);

-- Idempotency Record: prevents duplicate payment processing
CREATE TABLE idempotency_record (
    id                  BIGSERIAL PRIMARY KEY,
    idempotency_key     VARCHAR(255) NOT NULL UNIQUE,
    payment_intent_id   VARCHAR(50) NOT NULL,
    response_status     INTEGER,
    response_body       TEXT,
    created_at          TIMESTAMP NOT NULL DEFAULT NOW(),
    expires_at          TIMESTAMP NOT NULL
);

CREATE INDEX idx_idem_key ON idempotency_record(idempotency_key);
CREATE INDEX idx_idem_expires ON idempotency_record(expires_at);

-- Payment Refund
CREATE TABLE payment_refund (
    id                        BIGSERIAL PRIMARY KEY,
    refund_id                 VARCHAR(50) NOT NULL UNIQUE,
    payment_intent_id         BIGINT NOT NULL REFERENCES payment_intent(id),
    amount                    DECIMAL(14, 2) NOT NULL,
    reason                    TEXT,
    status                    VARCHAR(30) NOT NULL DEFAULT 'INITIATED',
    provider_refund_reference VARCHAR(255),
    failure_reason            TEXT,
    created_at                TIMESTAMP NOT NULL DEFAULT NOW(),
    completed_at              TIMESTAMP
);

CREATE INDEX idx_refund_intent ON payment_refund(payment_intent_id);

-- Payment Event Outbox: transactional outbox for Kafka
CREATE TABLE payment_event_outbox (
    id              BIGSERIAL PRIMARY KEY,
    event_id        UUID NOT NULL UNIQUE,
    event_type      VARCHAR(100) NOT NULL,
    aggregate_id    VARCHAR(100) NOT NULL,
    payload         TEXT NOT NULL,
    status          VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempt_count   INTEGER NOT NULL DEFAULT 0,
    created_at      TIMESTAMP NOT NULL DEFAULT NOW(),
    sent_at         TIMESTAMP
);

CREATE INDEX idx_outbox_status ON payment_event_outbox(status);
