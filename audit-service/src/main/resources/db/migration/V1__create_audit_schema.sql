-- Immutable business audit trail (architecture doc Section 15/32). event_id is the Kafka
-- event's own id, UNIQUE here — that's what makes re-processing a redelivered event a no-op
-- (Section 16/19: "consumers maintain a processed_event_id dedup table... so redelivery is safe").
CREATE TABLE audit_event (
    id              UUID PRIMARY KEY,
    event_id        UUID NOT NULL UNIQUE,
    organization_id UUID NOT NULL,
    user_id         UUID,
    action          VARCHAR(100) NOT NULL,
    resource_type   VARCHAR(100) NOT NULL,
    resource_id     VARCHAR(100),
    occurred_at     TIMESTAMPTZ NOT NULL,
    recorded_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    ip_address      VARCHAR(45),
    request_id      VARCHAR(100),
    correlation_id  VARCHAR(100),
    producer        VARCHAR(100) NOT NULL,
    before_state    JSONB,
    after_state     JSONB,
    result          VARCHAR(20) NOT NULL DEFAULT 'SUCCESS'
);

-- Every query is org-scoped first (Section 4) — this index carries the common access pattern.
CREATE INDEX idx_audit_event_org_occurred ON audit_event (organization_id, occurred_at DESC);
CREATE INDEX idx_audit_event_org_resource ON audit_event (organization_id, resource_type, resource_id);
CREATE INDEX idx_audit_event_org_action ON audit_event (organization_id, action);

-- Section 15: "No UPDATE/DELETE permission is granted to any application role on this table... only
-- INSERT allowed." This REVOKE is a no-op against a superuser connection (which is what this repo's
-- local Postgres setup uses for every service, via spring.datasource.username=postgres) — it only
-- takes effect once a least-privilege, non-superuser runtime role is introduced, the same
-- prerequisite inventory-service's own RLS defense-in-depth already documents (see its
-- docker/postgres-init/01-roles.sql). Left here so the intent is enforced the moment that role split
-- happens, rather than silently forgotten.
-- REVOKE UPDATE, DELETE ON audit_event FROM audit_app;
