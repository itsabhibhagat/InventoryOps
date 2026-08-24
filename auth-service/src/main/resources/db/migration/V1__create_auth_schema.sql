-- Auth/Identity schema (architecture doc Section 8/9/32).

CREATE TABLE organization (
    id         UUID PRIMARY KEY,
    name       VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- "user" is a reserved word in Postgres; table is app_user, entity is AppUser.
--
-- email is UNIQUE globally, not per-org: Section 33's login request is {email, password} with no
-- org selector, so the login flow needs email to unambiguously identify one user platform-wide (the
-- doc's own ERD shows a per-org unique constraint, but that's incompatible with the login contract
-- it also specifies — this picks the constraint that makes login actually work, same as how most
-- real multi-tenant SaaS systems do it).
CREATE TABLE app_user (
    id                    UUID PRIMARY KEY,
    organization_id       UUID NOT NULL REFERENCES organization (id),
    email                 VARCHAR(255) NOT NULL UNIQUE,
    password_hash         VARCHAR(255) NOT NULL,
    mfa_enabled           BOOLEAN NOT NULL DEFAULT FALSE,
    mfa_secret_encrypted  VARCHAR(255),
    status                VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INVITED', 'DISABLED')),
    -- Bumped on password change / "log out everywhere" — every issued access token embeds the
    -- token_version it was minted with, so bumping this instantly invalidates all of a user's
    -- outstanding access tokens without needing a server-side access-token blocklist.
    token_version         INT NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_app_user_org ON app_user (organization_id);

-- organization_id NULL = system role template (seeded below), shared across all orgs.
CREATE TABLE role (
    id              UUID PRIMARY KEY,
    organization_id UUID REFERENCES organization (id),
    name            VARCHAR(100) NOT NULL
);
CREATE UNIQUE INDEX idx_role_org_name ON role (COALESCE(organization_id, '00000000-0000-0000-0000-000000000000'::uuid), name);

CREATE TABLE permission (
    id   UUID PRIMARY KEY,
    code VARCHAR(100) NOT NULL UNIQUE
);

CREATE TABLE user_role (
    user_id UUID NOT NULL REFERENCES app_user (id),
    role_id UUID NOT NULL REFERENCES role (id),
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE role_permission (
    role_id       UUID NOT NULL REFERENCES role (id),
    permission_id UUID NOT NULL REFERENCES permission (id),
    PRIMARY KEY (role_id, permission_id)
);

-- Restricts WHICH locations a role applies to for a given user (Section 9's Rahul/Priya example).
-- location_id is not a local FK — Location is owned by Inventory Service (Section 32's cross-schema
-- rule: logical reference only, no DB FK across service boundaries).
CREATE TABLE user_location_scope (
    user_id     UUID NOT NULL REFERENCES app_user (id),
    location_id UUID NOT NULL,
    PRIMARY KEY (user_id, location_id)
);

-- Opaque refresh tokens are stored HASHED, never in plaintext, so a DB read alone can't be used to
-- impersonate a session (Section 8).
CREATE TABLE refresh_token (
    id         UUID PRIMARY KEY,
    user_id    UUID NOT NULL REFERENCES app_user (id),
    token_hash VARCHAR(255) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_refresh_token_user ON refresh_token (user_id);

CREATE TABLE organization_service_config (
    organization_id UUID NOT NULL REFERENCES organization (id),
    service_name    VARCHAR(30) NOT NULL,
    status          VARCHAR(20) NOT NULL DEFAULT 'ENABLED' CHECK (status IN ('ENABLED', 'DISABLED')),
    enabled_at      TIMESTAMPTZ,
    disabled_at     TIMESTAMPTZ,
    version         INT NOT NULL DEFAULT 1,
    updated_by      UUID,
    PRIMARY KEY (organization_id, service_name)
);

-- Outbox pattern (Section 16/19) — same shape as employees/inventory-service.
CREATE TABLE outbox_event (
    id             UUID PRIMARY KEY,
    aggregate_type VARCHAR(50) NOT NULL,
    aggregate_id   VARCHAR(50) NOT NULL,
    event_type     VARCHAR(100) NOT NULL,
    event_version  INT NOT NULL DEFAULT 1,
    payload        TEXT NOT NULL,
    kafka_key      VARCHAR(100) NOT NULL,
    status         VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED')),
    attempts       INT NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at   TIMESTAMPTZ
);
CREATE INDEX idx_outbox_event_status_created ON outbox_event (status, created_at);
