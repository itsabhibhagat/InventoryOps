CREATE SEQUENCE employee_id_seq START WITH 1001 INCREMENT BY 1;

CREATE TABLE employees (
    id                      BIGSERIAL PRIMARY KEY,
    employee_id             VARCHAR(20) NOT NULL UNIQUE,
    first_name              VARCHAR(100) NOT NULL,
    middle_name             VARCHAR(100),
    last_name               VARCHAR(100),
    phone_number            VARCHAR(20),
    address                 TEXT,
    emergency_contact_number VARCHAR(20),
    department              VARCHAR(50),
    job_title               VARCHAR(50),
    work_location           VARCHAR(50),
    joining_date            DATE NOT NULL DEFAULT CURRENT_DATE,
    aadhar_number           VARCHAR(20) NOT NULL UNIQUE,
    pan_card_number         VARCHAR(20),
    employment_status       VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    manager_id              BIGINT REFERENCES employees(id),
    bank_account_number     VARCHAR(50),
    bank_name               VARCHAR(100),
    ifsc_code               VARCHAR(20),
    created_at              TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_employees_department ON employees(department);
CREATE INDEX idx_employees_status ON employees(employment_status);
CREATE INDEX idx_employees_manager ON employees(manager_id);
CREATE INDEX idx_employees_aadhar ON employees(aadhar_number);
