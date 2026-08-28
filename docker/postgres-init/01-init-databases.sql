CREATE DATABASE inventoryops_employees;
CREATE DATABASE inventoryops_payroll;
CREATE DATABASE inventoryops_payment;
CREATE DATABASE inventoryops_auth;
CREATE DATABASE inventoryops_audit;
CREATE DATABASE inventory_saas;

\c inventory_saas;

CREATE ROLE inventory_owner WITH LOGIN PASSWORD 'inventory_owner';
CREATE ROLE inventory_app WITH LOGIN PASSWORD 'inventory_app';

CREATE SCHEMA inventory AUTHORIZATION inventory_owner;

GRANT USAGE ON SCHEMA inventory TO inventory_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA inventory TO inventory_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA inventory GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO inventory_app;
