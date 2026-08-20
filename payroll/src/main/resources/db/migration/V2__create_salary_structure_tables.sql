CREATE TABLE salary_structure (
    id              BIGSERIAL PRIMARY KEY,
    employee_ref_id BIGINT NOT NULL REFERENCES employee_ref(id),
    basic_salary    DECIMAL(12, 2) NOT NULL,
    effective_from  DATE NOT NULL,
    effective_to    DATE,
    active          BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_salary_structure_employee ON salary_structure(employee_ref_id);
CREATE INDEX idx_salary_structure_active ON salary_structure(active);

CREATE TABLE salary_component (
    id                    BIGSERIAL PRIMARY KEY,
    salary_structure_id   BIGINT NOT NULL REFERENCES salary_structure(id) ON DELETE CASCADE,
    component_type        VARCHAR(20) NOT NULL,
    component_name        VARCHAR(100) NOT NULL,
    calculation_type      VARCHAR(20) NOT NULL,
    value                 DECIMAL(12, 2) NOT NULL
);

CREATE INDEX idx_salary_component_structure ON salary_component(salary_structure_id);
