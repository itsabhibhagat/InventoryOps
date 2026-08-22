-- Inventory Service schema (architecture doc Section 17 & 32)
-- One schema per service. No cross-schema FKs. Every table carries
-- organization_id as the tenant key (Section 4).

CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE SCHEMA IF NOT EXISTS inventory;
SET search_path TO inventory;

-- ---------------------------------------------------------------------
-- Reference / master data
-- ---------------------------------------------------------------------

CREATE TABLE category (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    name            VARCHAR(255) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (organization_id, name)
);

CREATE TABLE unit (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    code            VARCHAR(20) NOT NULL,
    name            VARCHAR(100) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (organization_id, code)
);

CREATE TABLE location (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    type            VARCHAR(20) NOT NULL CHECK (type IN ('WAREHOUSE', 'OUTLET')),
    name            VARCHAR(255) NOT NULL,
    is_active       BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (organization_id, name)
);
CREATE INDEX idx_location_org ON location (organization_id);

CREATE TABLE product (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id     UUID NOT NULL,
    sku                 VARCHAR(100) NOT NULL,
    name                VARCHAR(255) NOT NULL,
    category_id         UUID REFERENCES category (id),
    unit_id             UUID REFERENCES unit (id),
    type                VARCHAR(20) NOT NULL CHECK (type IN ('GOODS', 'CONSUMABLE', 'PART')),
    is_batch_tracked    BOOLEAN NOT NULL DEFAULT FALSE,
    is_expiry_tracked   BOOLEAN NOT NULL DEFAULT FALSE,
    custom_attributes   JSONB NOT NULL DEFAULT '{}'::jsonb,
    cost_avg            NUMERIC(18, 4) NOT NULL DEFAULT 0,
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (organization_id, sku)
);
CREATE INDEX idx_product_org ON product (organization_id);
CREATE INDEX idx_product_org_category ON product (organization_id, category_id);

CREATE TABLE supplier (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    name            VARCHAR(255) NOT NULL,
    contact_info    JSONB NOT NULL DEFAULT '{}'::jsonb,
    is_active       BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_supplier_org ON supplier (organization_id);

-- ---------------------------------------------------------------------
-- Stock & movement (Section 11 core generic model)
-- ---------------------------------------------------------------------

CREATE TABLE stock (
    product_id          UUID NOT NULL REFERENCES product (id),
    location_id         UUID NOT NULL REFERENCES location (id),
    organization_id     UUID NOT NULL,
    quantity_on_hand    NUMERIC(18, 4) NOT NULL DEFAULT 0,
    reorder_level       NUMERIC(18, 4) NOT NULL DEFAULT 0,
    version             BIGINT NOT NULL DEFAULT 0,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (product_id, location_id)
);
CREATE INDEX idx_stock_org ON stock (organization_id);
CREATE INDEX idx_stock_org_location ON stock (organization_id, location_id);
CREATE INDEX idx_stock_reorder ON stock (organization_id) WHERE quantity_on_hand < reorder_level;

CREATE TABLE batch (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    product_id      UUID NOT NULL REFERENCES product (id),
    batch_no        VARCHAR(100) NOT NULL,
    expiry_date     DATE,
    received_qty    NUMERIC(18, 4) NOT NULL,
    remaining_qty   NUMERIC(18, 4) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (organization_id, product_id, batch_no)
);
CREATE INDEX idx_batch_org ON batch (organization_id);

CREATE TABLE activity (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    type            VARCHAR(20) NOT NULL CHECK (type IN ('JOB', 'RECIPE')),
    name            VARCHAR(255) NOT NULL,
    location_id     UUID REFERENCES location (id),
    status          VARCHAR(20) NOT NULL DEFAULT 'OPEN'
                        CHECK (status IN ('OPEN', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_activity_org ON activity (organization_id);

CREATE TABLE activity_labor (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    activity_id     UUID NOT NULL REFERENCES activity (id),
    employee_id     UUID NOT NULL,
    hours           NUMERIC(10, 2) NOT NULL,
    rate_snapshot   NUMERIC(18, 4) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_activity_labor_org ON activity_labor (organization_id);
CREATE INDEX idx_activity_labor_activity ON activity_labor (activity_id);

CREATE TABLE inventory_transaction (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    product_id      UUID NOT NULL REFERENCES product (id),
    location_id     UUID NOT NULL REFERENCES location (id),
    type            VARCHAR(20) NOT NULL CHECK (type IN
        ('PURCHASE_RECEIPT', 'STOCK_IN', 'STOCK_OUT', 'TRANSFER', 'ADJUSTMENT', 'WASTAGE', 'RETURN')),
    qty             NUMERIC(18, 4) NOT NULL,
    unit_cost       NUMERIC(18, 4) NOT NULL DEFAULT 0,
    batch_id        UUID REFERENCES batch (id),
    activity_id     UUID REFERENCES activity (id),
    employee_id     UUID,
    reference_type  VARCHAR(50),
    reference_id    UUID,
    before_qty      NUMERIC(18, 4) NOT NULL,
    after_qty       NUMERIC(18, 4) NOT NULL,
    idempotency_key VARCHAR(255),
    created_by      UUID,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_txn_org_product_location ON inventory_transaction (organization_id, product_id, location_id, created_at DESC);
CREATE INDEX idx_txn_org_activity ON inventory_transaction (organization_id, activity_id);
CREATE INDEX idx_txn_org_reference ON inventory_transaction (organization_id, reference_type, reference_id);

CREATE TABLE wastage (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id     UUID NOT NULL,
    product_id          UUID NOT NULL REFERENCES product (id),
    location_id         UUID NOT NULL REFERENCES location (id),
    qty                 NUMERIC(18, 4) NOT NULL,
    cost                NUMERIC(18, 4) NOT NULL,
    reason_code         VARCHAR(50) NOT NULL,
    employee_id         UUID,
    activity_id         UUID REFERENCES activity (id),
    evidence_file_id    UUID,
    inventory_txn_id    UUID REFERENCES inventory_transaction (id),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_wastage_org ON wastage (organization_id, created_at DESC);
CREATE INDEX idx_wastage_org_location ON wastage (organization_id, location_id);

-- ---------------------------------------------------------------------
-- Purchasing
-- ---------------------------------------------------------------------

CREATE TABLE purchase_order (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    supplier_id     UUID NOT NULL REFERENCES supplier (id),
    location_id     UUID NOT NULL REFERENCES location (id),
    status          VARCHAR(20) NOT NULL DEFAULT 'DRAFT'
                        CHECK (status IN ('DRAFT', 'SUBMITTED', 'PARTIALLY_RECEIVED', 'RECEIVED', 'CANCELLED')),
    created_by      UUID,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_po_org ON purchase_order (organization_id, created_at DESC);

CREATE TABLE purchase_order_item (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id     UUID NOT NULL,
    purchase_order_id   UUID NOT NULL REFERENCES purchase_order (id),
    product_id          UUID NOT NULL REFERENCES product (id),
    qty                 NUMERIC(18, 4) NOT NULL,
    unit_price          NUMERIC(18, 4) NOT NULL,
    received_qty        NUMERIC(18, 4) NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_poi_org_po ON purchase_order_item (organization_id, purchase_order_id);

CREATE TABLE goods_receipt (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id     UUID NOT NULL,
    purchase_order_id   UUID NOT NULL REFERENCES purchase_order (id),
    received_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    received_by         UUID,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_gr_org_po ON goods_receipt (organization_id, purchase_order_id);

-- ---------------------------------------------------------------------
-- Cross-cutting infra tables (outbox + idempotency) — owned by Inventory
-- Service's own schema, not part of the domain model but required to
-- implement Section 16 (outbox pattern) and Section 33 (idempotency keys).
-- ---------------------------------------------------------------------

CREATE TABLE outbox_event (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id     UUID NOT NULL,
    aggregate_type      VARCHAR(50) NOT NULL,
    aggregate_id        UUID NOT NULL,
    event_type          VARCHAR(100) NOT NULL,
    event_version       INT NOT NULL DEFAULT 1,
    correlation_id      UUID,
    payload             JSONB NOT NULL,
    kafka_key           VARCHAR(255) NOT NULL,
    status              VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED')),
    attempts            INT NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at        TIMESTAMPTZ
);
CREATE INDEX idx_outbox_status ON outbox_event (status, created_at) WHERE status = 'PENDING';

CREATE TABLE idempotency_key (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id     UUID NOT NULL,
    endpoint            VARCHAR(100) NOT NULL,
    idempotency_key     VARCHAR(255) NOT NULL,
    request_hash        VARCHAR(64) NOT NULL,
    response_status     INT,
    response_body       JSONB,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at          TIMESTAMPTZ NOT NULL,
    UNIQUE (organization_id, endpoint, idempotency_key)
);
CREATE INDEX idx_idempotency_expiry ON idempotency_key (expires_at);

-- ---------------------------------------------------------------------
-- Row-Level Security — defense-in-depth backstop (Section 4).
-- The application layer (repository methods) always filters by
-- organization_id explicitly; RLS is a second, independent layer in case
-- that discipline is ever violated by a bug. The application's JDBC
-- DataSource is wrapped (see TenantAwareDataSource) so that
-- `SELECT set_config('app.org_id', <org>, false)` runs on every
-- connection checkout, before any query executes on that connection.
--
-- outbox_event and idempotency_key are deliberately EXCLUDED: they are
-- cross-cutting infrastructure tables (not tenant business data) that the
-- outbox relay scheduler and idempotency housekeeping must scan across
-- ALL organizations from a background thread that has no per-request
-- tenant context; every query against them in application code already
-- filters by organization_id explicitly where tenant scoping matters.
-- ---------------------------------------------------------------------

DO $$
DECLARE
    t TEXT;
BEGIN
    FOR t IN SELECT unnest(ARRAY[
        'category','unit','location','product','supplier','stock','batch',
        'activity','activity_labor','inventory_transaction','wastage',
        'purchase_order','purchase_order_item','goods_receipt'
    ])
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format(
            'CREATE POLICY tenant_isolation_%1$s ON %1$I
                USING (organization_id = current_setting(''app.org_id'', true)::uuid)
                WITH CHECK (organization_id = current_setting(''app.org_id'', true)::uuid)',
            t
        );
    END LOOP;
END $$;

-- ---------------------------------------------------------------------
-- Immutable ledger enforcement at the DB level, not just convention.
-- InventoryTransaction is documented as an append-only audit trail (Section 2C/11): every stock
-- movement is a new row, nothing is ever corrected in place. `inventory_app` (the role the running
-- application actually connects as — see docker/postgres-init/01-roles.sql) got broad
-- SELECT/INSERT/UPDATE/DELETE via ALTER DEFAULT PRIVILEGES; this narrows it back down for this one
-- table so a bug (or a future developer) literally cannot UPDATE or DELETE a ledger row even by
-- accident — the only way to correct a mistake is a new, offsetting ADJUSTMENT transaction.
-- ---------------------------------------------------------------------
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'inventory_app') THEN
        REVOKE UPDATE, DELETE ON inventory_transaction FROM inventory_app;
    END IF;
END $$;
