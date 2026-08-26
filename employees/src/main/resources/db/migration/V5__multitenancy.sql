-- ---------------------------------------------------------------------------
-- V5: organization_id as the tenancy key on every Employee Service table (Section 4).
--
-- Employee Service had no tenancy key at all. Any caller who knew an employee id
-- could read that employee's full HR record — including bank account number and
-- IFSC — regardless of which organization they belonged to. Those bank details
-- are exactly what Payment Service pays salaries into, so this was the most
-- sensitive unscoped read in the platform.
-- ---------------------------------------------------------------------------

ALTER TABLE employees    ADD COLUMN organization_id UUID;
ALTER TABLE documents    ADD COLUMN organization_id UUID;
ALTER TABLE outbox_event ADD COLUMN organization_id UUID;

UPDATE employees    SET organization_id = '00000000-0000-0000-0000-000000000001' WHERE organization_id IS NULL;
UPDATE documents    SET organization_id = '00000000-0000-0000-0000-000000000001' WHERE organization_id IS NULL;
UPDATE outbox_event SET organization_id = '00000000-0000-0000-0000-000000000001' WHERE organization_id IS NULL;

ALTER TABLE employees    ALTER COLUMN organization_id SET NOT NULL;
ALTER TABLE documents    ALTER COLUMN organization_id SET NOT NULL;
ALTER TABLE outbox_event ALTER COLUMN organization_id SET NOT NULL;

-- Employee ids and Aadhaar numbers are unique within an organization, not globally:
-- two companies can each have an EMP-1001, and one person can work for two of them.
ALTER TABLE employees DROP CONSTRAINT IF EXISTS employees_employee_id_key;
ALTER TABLE employees DROP CONSTRAINT IF EXISTS employees_aadhar_number_key;
DROP INDEX IF EXISTS idx_employees_aadhar;

CREATE UNIQUE INDEX uq_employee_org_employee_id ON employees(organization_id, employee_id);
CREATE UNIQUE INDEX uq_employee_org_aadhar      ON employees(organization_id, aadhar_number);

DROP INDEX IF EXISTS idx_employees_department;
DROP INDEX IF EXISTS idx_employees_status;
DROP INDEX IF EXISTS idx_employees_manager;
CREATE INDEX idx_employees_org_department ON employees(organization_id, department);
CREATE INDEX idx_employees_org_status     ON employees(organization_id, employment_status);
CREATE INDEX idx_employees_org_manager    ON employees(organization_id, manager_id);

CREATE INDEX idx_documents_org ON documents(organization_id);
