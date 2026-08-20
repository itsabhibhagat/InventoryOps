CREATE TABLE payroll_period (
    id              BIGSERIAL PRIMARY KEY,
    period_month    INTEGER NOT NULL,
    period_year     INTEGER NOT NULL,
    start_date      DATE NOT NULL,
    end_date        DATE NOT NULL,
    status          VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    processed_at    TIMESTAMP,
    UNIQUE (period_month, period_year)
);

CREATE INDEX idx_payroll_period_status ON payroll_period(status);

CREATE TABLE payslip (
    id                  BIGSERIAL PRIMARY KEY,
    payroll_period_id   BIGINT NOT NULL REFERENCES payroll_period(id),
    employee_ref_id     BIGINT NOT NULL REFERENCES employee_ref(id),
    gross_earnings      DECIMAL(12, 2) NOT NULL,
    total_deductions    DECIMAL(12, 2) NOT NULL,
    net_pay             DECIMAL(12, 2) NOT NULL,
    prorated            BOOLEAN NOT NULL DEFAULT FALSE,
    prorated_days       INTEGER,
    locked              BOOLEAN NOT NULL DEFAULT FALSE,
    generated_at        TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_payslip_period ON payslip(payroll_period_id);
CREATE INDEX idx_payslip_employee ON payslip(employee_ref_id);
CREATE UNIQUE INDEX idx_payslip_period_employee ON payslip(payroll_period_id, employee_ref_id);

CREATE TABLE payslip_line_item (
    id          BIGSERIAL PRIMARY KEY,
    payslip_id  BIGINT NOT NULL REFERENCES payslip(id) ON DELETE CASCADE,
    type        VARCHAR(20) NOT NULL,
    name        VARCHAR(100) NOT NULL,
    amount      DECIMAL(12, 2) NOT NULL
);

CREATE INDEX idx_payslip_line_item_payslip ON payslip_line_item(payslip_id);
