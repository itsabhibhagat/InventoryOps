-- inventory-service originally identified employees by its own UUID scheme, but Employees/Payroll
-- identify employees by a business code (e.g. "EMP-1001"), not a UUID. This aligns the three
-- employee-referencing columns to that real ID space so PayrollServiceClient's labor-rate lookup
-- (architecture doc Section 20) can actually resolve a real employee.
--
-- USING employee_id::text is safe here (no data loss/collision risk): any existing UUID values are
-- simply their canonical string form, and since inventory-service never actually shared an ID space
-- with Employees/Payroll before this migration, no such value could have matched a real employee
-- anyway — there's nothing meaningful to remap.
ALTER TABLE activity_labor
    ALTER COLUMN employee_id TYPE VARCHAR(20) USING employee_id::text;

ALTER TABLE inventory_transaction
    ALTER COLUMN employee_id TYPE VARCHAR(20) USING employee_id::text;

ALTER TABLE wastage
    ALTER COLUMN employee_id TYPE VARCHAR(20) USING employee_id::text;
