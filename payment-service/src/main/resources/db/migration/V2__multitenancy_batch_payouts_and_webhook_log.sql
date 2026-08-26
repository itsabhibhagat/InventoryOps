-- ---------------------------------------------------------------------------
-- V2: bring Payment Service in line with the architecture document.
--
--  1. organization_id (UUID) as the single tenancy key on every table (Section 4).
--     The old org_id VARCHAR was nullable and populated from the request body, which
--     meant a caller could claim any tenant and payment history was queryable by
--     passing someone else's org id as a query parameter.
--  2. Idempotency scoped per organization instead of globally unique.
--  3. payout_batch    — bulk salary runs as a first-class object.
--  4. payee_account   — provider contact/fund-account reuse per employee bank account.
--  5. webhook_event   — dedup + forensic record of provider callbacks.
--  6. Payment lifecycle columns needed for safe bank payouts (initiated/reversed/
--     reconciled timestamps, unknown-outcome marker).
-- ---------------------------------------------------------------------------

-- '00000000-0000-0000-0000-000000000001' attributes rows that pre-date multi-tenancy.
-- Deliberately a fixed, recognisable UUID so these legacy rows can be found and re-attributed
-- later rather than silently blending into a real tenant.
ALTER TABLE payment_intent      ADD COLUMN organization_id UUID;
ALTER TABLE payment_transaction ADD COLUMN organization_id UUID;
ALTER TABLE payment_refund      ADD COLUMN organization_id UUID;
ALTER TABLE idempotency_record  ADD COLUMN organization_id UUID;
ALTER TABLE payment_event_outbox ADD COLUMN organization_id UUID;

-- Preserve any org_id that already happens to be a UUID; everything else is legacy.
UPDATE payment_intent
   SET organization_id = org_id::uuid
 WHERE org_id ~ '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$';

UPDATE payment_intent SET organization_id = '00000000-0000-0000-0000-000000000001'
 WHERE organization_id IS NULL;

UPDATE payment_transaction t SET organization_id = i.organization_id
  FROM payment_intent i WHERE t.payment_intent_id = i.id;
UPDATE payment_transaction SET organization_id = '00000000-0000-0000-0000-000000000001'
 WHERE organization_id IS NULL;

UPDATE payment_refund r SET organization_id = i.organization_id
  FROM payment_intent i WHERE r.payment_intent_id = i.id;
UPDATE payment_refund SET organization_id = '00000000-0000-0000-0000-000000000001'
 WHERE organization_id IS NULL;

UPDATE idempotency_record SET organization_id = '00000000-0000-0000-0000-000000000001'
 WHERE organization_id IS NULL;
UPDATE payment_event_outbox SET organization_id = '00000000-0000-0000-0000-000000000001'
 WHERE organization_id IS NULL;

ALTER TABLE payment_intent       ALTER COLUMN organization_id SET NOT NULL;
ALTER TABLE payment_transaction  ALTER COLUMN organization_id SET NOT NULL;
ALTER TABLE payment_refund       ALTER COLUMN organization_id SET NOT NULL;
ALTER TABLE idempotency_record   ALTER COLUMN organization_id SET NOT NULL;
ALTER TABLE payment_event_outbox ALTER COLUMN organization_id SET NOT NULL;

ALTER TABLE payment_intent DROP COLUMN org_id;

-- Composite tenant-first indexes (Section 4: "(organization_id, ...)").
DROP INDEX IF EXISTS idx_pi_reference;
DROP INDEX IF EXISTS idx_pi_org;
DROP INDEX IF EXISTS idx_pi_status;
DROP INDEX IF EXISTS idx_pi_payee_employee;
CREATE INDEX idx_pi_org_created   ON payment_intent(organization_id, created_at DESC);
CREATE INDEX idx_pi_org_reference ON payment_intent(organization_id, reference_id);
CREATE INDEX idx_pi_org_status    ON payment_intent(organization_id, status);
CREATE INDEX idx_pi_org_payee     ON payment_intent(organization_id, payee_employee_id);
-- Reconciliation sweep: find non-terminal payouts that have gone quiet.
CREATE INDEX idx_pi_status_updated ON payment_intent(status, updated_at);
CREATE INDEX idx_pi_payout_id      ON payment_intent(provider_payout_id);

-- Idempotency is a per-tenant promise, not a global namespace: two organizations
-- may legitimately both use the key "payslip-1001".
ALTER TABLE payment_intent DROP CONSTRAINT IF EXISTS payment_intent_idempotency_key_key;
CREATE UNIQUE INDEX uq_pi_org_idem ON payment_intent(organization_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

ALTER TABLE idempotency_record DROP CONSTRAINT IF EXISTS idempotency_record_idempotency_key_key;
DROP INDEX IF EXISTS idx_idem_key;
CREATE UNIQUE INDEX uq_idem_org_key ON idempotency_record(organization_id, idempotency_key);

-- Payout lifecycle columns.
ALTER TABLE payment_intent ADD COLUMN initiated_at            TIMESTAMP;
ALTER TABLE payment_intent ADD COLUMN reversed_at             TIMESTAMP;
ALTER TABLE payment_intent ADD COLUMN reconciled_at           TIMESTAMP;
ALTER TABLE payment_intent ADD COLUMN provider_outcome_unknown BOOLEAN NOT NULL DEFAULT FALSE;

-- Bulk salary runs.
CREATE TABLE payout_batch (
    id                  BIGSERIAL PRIMARY KEY,
    batch_id            VARCHAR(50)  NOT NULL UNIQUE,
    organization_id     UUID         NOT NULL,
    source_reference_id VARCHAR(100),
    status              VARCHAR(30)  NOT NULL DEFAULT 'CREATED',
    total_items         INTEGER      NOT NULL DEFAULT 0,
    succeeded_items     INTEGER      NOT NULL DEFAULT 0,
    failed_items        INTEGER      NOT NULL DEFAULT 0,
    total_amount        DECIMAL(16,2) NOT NULL DEFAULT 0,
    currency            VARCHAR(10)  NOT NULL DEFAULT 'INR',
    created_by          UUID,
    created_at          TIMESTAMP    NOT NULL DEFAULT NOW(),
    completed_at        TIMESTAMP
);
CREATE INDEX idx_batch_org_created ON payout_batch(organization_id, created_at DESC);
-- One payroll period produces exactly one payout batch: a double-submitted
-- "process payroll" must not disburse salaries twice.
CREATE UNIQUE INDEX uq_batch_org_source ON payout_batch(organization_id, source_reference_id)
    WHERE source_reference_id IS NOT NULL;

ALTER TABLE payment_intent ADD COLUMN payout_batch_id BIGINT REFERENCES payout_batch(id);
CREATE INDEX idx_pi_batch ON payment_intent(payout_batch_id);

-- Provider payee registration cache.
CREATE TABLE payee_account (
    id                       BIGSERIAL PRIMARY KEY,
    organization_id          UUID        NOT NULL,
    payee_employee_id        VARCHAR(50) NOT NULL,
    provider_type            VARCHAR(30) NOT NULL,
    account_number           VARCHAR(50) NOT NULL,
    ifsc                     VARCHAR(20) NOT NULL,
    payee_name               VARCHAR(200),
    provider_contact_id      VARCHAR(255),
    provider_fund_account_id VARCHAR(255),
    created_at               TIMESTAMP   NOT NULL DEFAULT NOW(),
    last_used_at             TIMESTAMP
);
CREATE UNIQUE INDEX uq_payee_account ON payee_account(
    organization_id, provider_type, payee_employee_id, account_number, ifsc);

-- Provider callback log (dedup + evidence).
CREATE TABLE webhook_event (
    id                 BIGSERIAL PRIMARY KEY,
    provider_event_id  VARCHAR(255) NOT NULL UNIQUE,
    provider_type      VARCHAR(30)  NOT NULL,
    event_type         VARCHAR(100),
    provider_payout_id VARCHAR(255),
    raw_payload        TEXT         NOT NULL,
    received_at        TIMESTAMP    NOT NULL DEFAULT NOW(),
    processed_at       TIMESTAMP
);
CREATE INDEX idx_webhook_payout ON webhook_event(provider_payout_id);
