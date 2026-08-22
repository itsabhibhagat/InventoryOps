-- Creates the least-privilege runtime role the application actually connects as.
--
-- Why this file exists: Postgres Row-Level Security policies never apply to a table's OWNER
-- (unless FORCE ROW LEVEL SECURITY is set, which still lets owners bypass via BYPASSRLS-style
-- semantics for maintenance). If the app connects as the same role that created the schema/tables,
-- the RLS policies in V1__init_inventory_schema.sql are silently a no-op. So:
--
--   inventory_owner  — the bootstrap superuser this container starts with (POSTGRES_USER).
--                       Used ONLY by Flyway (spring.flyway.username) to run DDL migrations.
--   inventory_app    — a plain LOGIN role with no special attributes, created here. This is what
--                       the running application connects as (spring.datasource.username). It is
--                       NOT the owner of anything, so RLS policies actually apply to it.
--
-- Runs once, automatically, the first time this container initializes an empty data directory
-- (Postgres's docker-entrypoint-initdb.d convention) — before Flyway ever connects.

DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'inventory_app') THEN
        CREATE ROLE inventory_app LOGIN PASSWORD 'inventory_app';
    END IF;
END
$$;

-- Pre-create the schema, owned by the migration role, so Flyway's CREATE SCHEMA IF NOT EXISTS is a
-- no-op and the ALTER DEFAULT PRIVILEGES below (which is schema-scoped) has something to attach to.
CREATE SCHEMA IF NOT EXISTS inventory AUTHORIZATION inventory_owner;

GRANT USAGE ON SCHEMA inventory TO inventory_app;
GRANT CONNECT ON DATABASE inventory_saas TO inventory_app;

-- Any table inventory_owner creates from now on (i.e. every Flyway migration) automatically grants
-- these DML rights to inventory_app at creation time — no manual GRANT needed per migration.
ALTER DEFAULT PRIVILEGES FOR ROLE inventory_owner IN SCHEMA inventory
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO inventory_app;
