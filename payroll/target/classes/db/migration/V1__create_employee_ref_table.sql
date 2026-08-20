CREATE TABLE employee_ref (
    id                  BIGSERIAL PRIMARY KEY,
    employee_id         VARCHAR(20) NOT NULL UNIQUE,
    first_name          VARCHAR(100),
    last_name           VARCHAR(100),
    department          VARCHAR(50),
    joining_date        DATE,
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    bank_account_number VARCHAR(50),
    bank_name           VARCHAR(100),
    ifsc_code           VARCHAR(20),
    last_synced_at      TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_employee_ref_status ON employee_ref(status);
CREATE INDEX idx_employee_ref_employee_id ON employee_ref(employee_id);
