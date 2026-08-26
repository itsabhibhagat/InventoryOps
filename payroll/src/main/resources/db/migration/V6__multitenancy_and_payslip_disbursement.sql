-- ---------------------------------------------------------------------------
-- V6: multi-tenancy + the disbursement half of the payroll lifecycle.
--
--  1. organization_id on every payroll table (Section 4). Payroll had no tenancy
--     key at all: one organization's HR user could read another's payslips, and
--     the (period_month, period_year) unique constraint meant the SECOND
--     organization to run March payroll got a duplicate-period error.
--  2. Payslip disbursement columns — the payslip now records whether the money
--     actually reached the employee, not only what was owed (Section 14).
--  3. outbox_event — payroll.events had no producer at all (Section 16).
-- ---------------------------------------------------------------------------

ALTER TABLE employee_ref     ADD COLUMN organization_id UUID;
ALTER TABLE payroll_period   ADD COLUMN organization_id UUID;
ALTER TABLE payslip          ADD COLUMN organization_id UUID;
ALTER TABLE salary_structure ADD COLUMN organization_id UUID;

UPDATE employee_ref     SET organization_id = '00000000-0000-0000-0000-000000000001' WHERE organization_id IS NULL;
UPDATE payroll_period   SET organization_id = '00000000-0000-0000-0000-000000000001' WHERE organization_id IS NULL;
UPDATE payslip          SET organization_id = '00000000-0000-0000-0000-000000000001' WHERE organization_id IS NULL;
UPDATE salary_structure SET organization_id = '00000000-0000-0000-0000-000000000001' WHERE organization_id IS NULL;

ALTER TABLE employee_ref     ALTER COLUMN organization_id SET NOT NULL;
ALTER TABLE payroll_period   ALTER COLUMN organization_id SET NOT NULL;
ALTER TABLE payslip          ALTER COLUMN organization_id SET NOT NULL;
ALTER TABLE salary_structure ALTER COLUMN organization_id SET NOT NULL;

-- employee_id is unique per organization, not globally: two companies both having
-- an "EMP-1001" is normal and must not collide.
ALTER TABLE employee_ref DROP CONSTRAINT IF EXISTS employee_ref_employee_id_key;
CREATE UNIQUE INDEX uq_employee_ref_org_employee ON employee_ref(organization_id, employee_id);

-- Same reasoning for payroll periods.
ALTER TABLE payroll_period DROP CONSTRAINT IF EXISTS payroll_period_period_month_period_year_key;
CREATE UNIQUE INDEX uq_period_org_month_year
    ON payroll_period(organization_id, period_month, period_year);

CREATE INDEX idx_payslip_org        ON payslip(organization_id);
CREATE INDEX idx_salary_struct_org  ON salary_structure(organization_id);

-- Disbursement tracking on the payroll period.
ALTER TABLE payroll_period ADD COLUMN payout_batch_id VARCHAR(50);
ALTER TABLE payroll_period ADD COLUMN disbursed_at    TIMESTAMP;

-- Disbursement tracking on each payslip.
ALTER TABLE payslip ADD COLUMN payment_status         VARCHAR(20) NOT NULL DEFAULT 'NOT_STARTED';
ALTER TABLE payslip ADD COLUMN payment_intent_id      VARCHAR(50);
ALTER TABLE payslip ADD COLUMN payout_batch_id        VARCHAR(50);
ALTER TABLE payslip ADD COLUMN paid_at                TIMESTAMP;
ALTER TABLE payslip ADD COLUMN payment_failure_reason TEXT;
ALTER TABLE payslip ADD COLUMN paid_to_account        VARCHAR(50);

-- Payment Service reports back by payment_intent_id; this index is on the hot path of
-- every PaymentCompleted/PaymentFailed event.
CREATE INDEX idx_payslip_payment_intent ON payslip(payment_intent_id);
CREATE INDEX idx_payslip_payment_status ON payslip(organization_id, payment_status);

-- payroll.events producer (Section 16 outbox pattern).
CREATE TABLE outbox_event (
    id              BIGSERIAL PRIMARY KEY,
    event_id        UUID         NOT NULL UNIQUE,
    organization_id UUID         NOT NULL,
    aggregate_type  VARCHAR(50)  NOT NULL,
    aggregate_id    VARCHAR(50)  NOT NULL,
    event_type      VARCHAR(100) NOT NULL,
    event_version   INTEGER      NOT NULL DEFAULT 1,
    payload         TEXT         NOT NULL,
    kafka_key       VARCHAR(100) NOT NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    attempts        INTEGER      NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    published_at    TIMESTAMPTZ
);

CREATE INDEX idx_payroll_outbox_status ON outbox_event(status, created_at);
