-- Runs ONCE, the first time the postgres container initializes an empty data directory.
-- If you change this file after the volume exists, you must `docker compose down -v` for it to
-- take effect again.

CREATE DATABASE inventoryops_employees;
CREATE DATABASE inventoryops_payroll;
CREATE DATABASE inventoryops_payment;
CREATE DATABASE inventoryops_auth;
CREATE DATABASE inventoryops_audit;

-- ---------------------------------------------------------------------------
-- inventory-service is the odd one out: it uses two roles on purpose.
--
--   inventory_owner — owns the `inventory` schema, used ONLY by Flyway (DDL).
--   inventory_app   — least-privilege runtime login used by spring.datasource.
--
-- They must be different, because Postgres Row-Level Security never applies to a
-- table's owner. If the app connected as the owner, the RLS policies created in
-- V1__init_inventory_schema.sql would be a silent no-op.
-- ---------------------------------------------------------------------------
CREATE ROLE inventory_owner WITH LOGIN PASSWORD 'inventory_owner';
CREATE ROLE inventory_app   WITH LOGIN PASSWORD 'inventory_app';

CREATE DATABASE inventory_saas OWNER inventory_owner;

\c inventory_saas;

CREATE SCHEMA IF NOT EXISTS inventory AUTHORIZATION inventory_owner;

GRANT CONNECT ON DATABASE inventory_saas TO inventory_app;
GRANT USAGE ON SCHEMA inventory TO inventory_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA inventory TO inventory_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA inventory TO inventory_app;

-- FOR ROLE inventory_owner is essential: Flyway migrations run AS inventory_owner, so the
-- default privileges have to be attached to that role, not to the bootstrap superuser.
-- Without it every migration would create tables inventory_app cannot read.
ALTER DEFAULT PRIVILEGES FOR ROLE inventory_owner IN SCHEMA inventory
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO inventory_app;
ALTER DEFAULT PRIVILEGES FOR ROLE inventory_owner IN SCHEMA inventory
    GRANT USAGE, SELECT ON SEQUENCES TO inventory_app;
