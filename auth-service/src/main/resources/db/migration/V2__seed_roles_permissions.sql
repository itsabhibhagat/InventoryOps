-- System role templates (organization_id NULL) + the fixed permission list (architecture doc
-- Section 9: "keep the permission list itself fixed/code-defined initially"). Custom roles are
-- still possible per-org as new `role` rows with organization_id set — see Section 9's "Custom
-- roles: supported from Phase 1 as data (not code)".

INSERT INTO permission (id, code) VALUES
    ('00000000-0000-0000-0000-000000000101', 'inventory.view'),
    ('00000000-0000-0000-0000-000000000102', 'inventory.create'),
    ('00000000-0000-0000-0000-000000000103', 'inventory.update'),
    ('00000000-0000-0000-0000-000000000104', 'inventory.stock_in'),
    ('00000000-0000-0000-0000-000000000105', 'inventory.stock_out'),
    ('00000000-0000-0000-0000-000000000106', 'inventory.transfer'),
    ('00000000-0000-0000-0000-000000000107', 'inventory.adjust'),
    ('00000000-0000-0000-0000-000000000108', 'inventory.approve'),
    ('00000000-0000-0000-0000-000000000109', 'inventory.report'),
    ('00000000-0000-0000-0000-000000000201', 'employee.view'),
    ('00000000-0000-0000-0000-000000000202', 'employee.create'),
    ('00000000-0000-0000-0000-000000000203', 'employee.update'),
    ('00000000-0000-0000-0000-000000000204', 'employee.disable'),
    ('00000000-0000-0000-0000-000000000301', 'payroll.view'),
    ('00000000-0000-0000-0000-000000000302', 'payroll.calculate'),
    ('00000000-0000-0000-0000-000000000303', 'payroll.approve'),
    ('00000000-0000-0000-0000-000000000304', 'payroll.process'),
    ('00000000-0000-0000-0000-000000000305', 'payroll.export'),
    ('00000000-0000-0000-0000-000000000401', 'payment.view'),
    ('00000000-0000-0000-0000-000000000402', 'payment.create'),
    ('00000000-0000-0000-0000-000000000403', 'payment.refund'),
    ('00000000-0000-0000-0000-000000000404', 'payment.approve'),
    ('00000000-0000-0000-0000-000000000501', 'audit.view'),
    ('00000000-0000-0000-0000-000000000601', 'org.admin.manage_services');

INSERT INTO role (id, organization_id, name) VALUES
    ('00000000-0000-0000-0000-000000001001', NULL, 'Owner'),
    ('00000000-0000-0000-0000-000000001002', NULL, 'Company Admin'),
    ('00000000-0000-0000-0000-000000001003', NULL, 'Inventory Manager'),
    ('00000000-0000-0000-0000-000000001004', NULL, 'Warehouse Staff'),
    ('00000000-0000-0000-0000-000000001005', NULL, 'HR Manager'),
    ('00000000-0000-0000-0000-000000001006', NULL, 'Finance Payroll Manager'),
    ('00000000-0000-0000-0000-000000001007', NULL, 'Employee');

-- Owner and Company Admin: every permission, including org.admin.manage_services.
-- Explicit ::uuid casts: an untyped string literal combined across a UNION resolves to `text`, not
-- the target column's type, so Postgres' usual VALUES-clause auto-cast doesn't apply here.
INSERT INTO role_permission (role_id, permission_id)
SELECT '00000000-0000-0000-0000-000000001001'::uuid, id FROM permission
UNION ALL
SELECT '00000000-0000-0000-0000-000000001002'::uuid, id FROM permission;

-- Inventory Manager: full inventory.* namespace.
INSERT INTO role_permission (role_id, permission_id)
SELECT '00000000-0000-0000-0000-000000001003'::uuid, id FROM permission WHERE code LIKE 'inventory.%';

-- Warehouse Staff: day-to-day stock movement only, not create/adjust/approve.
INSERT INTO role_permission (role_id, permission_id) VALUES
    ('00000000-0000-0000-0000-000000001004', '00000000-0000-0000-0000-000000000101'), -- inventory.view
    ('00000000-0000-0000-0000-000000001004', '00000000-0000-0000-0000-000000000104'), -- inventory.stock_in
    ('00000000-0000-0000-0000-000000001004', '00000000-0000-0000-0000-000000000105'), -- inventory.stock_out
    ('00000000-0000-0000-0000-000000001004', '00000000-0000-0000-0000-000000000106'); -- inventory.transfer

-- HR Manager: full employee.* namespace.
INSERT INTO role_permission (role_id, permission_id)
SELECT '00000000-0000-0000-0000-000000001005'::uuid, id FROM permission WHERE code LIKE 'employee.%';

-- Finance/Payroll Manager: full payroll.* namespace, plus payment visibility/approval (Section 21:
-- "payment failed -> Finance").
INSERT INTO role_permission (role_id, permission_id)
SELECT '00000000-0000-0000-0000-000000001006'::uuid, id FROM permission WHERE code LIKE 'payroll.%';
INSERT INTO role_permission (role_id, permission_id) VALUES
    ('00000000-0000-0000-0000-000000001006', '00000000-0000-0000-0000-000000000401'), -- payment.view
    ('00000000-0000-0000-0000-000000001006', '00000000-0000-0000-0000-000000000404'); -- payment.approve

-- Employee (self-service): view own payslip only (Section 33: "payroll.view (self: own only)" —
-- the self-scoping itself is a query-level concern for Payroll, not modeled further here).
INSERT INTO role_permission (role_id, permission_id) VALUES
    ('00000000-0000-0000-0000-000000001007', '00000000-0000-0000-0000-000000000301'); -- payroll.view
