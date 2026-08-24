# Auth / Identity Service — Guide

Implements architecture doc Section 8 (Authentication Service) and Section 5 (Organization
Service Configuration), at the "Core MVP" scope: org + user registration, login, JWT access
tokens + revocable opaque refresh tokens, RBAC (roles/permissions/location scope), Organization
Service Configuration (`/me/services`, `/me/permissions`, admin enable/disable), the internal
service-config lookup every other business service calls, and outbox+Kafka publication of
`OrganizationCreated`/`ServiceEnabled`/`ServiceDisabled` to `organization.events`.

Runs on **port 8084**, registers with Eureka (`http://localhost:8761`), owns its own Postgres
database (`inventoryops_auth`).

Not built in this pass (see **Known gaps** at the bottom): email delivery for invites/password
reset, MFA enforcement (schema is present, unused), asymmetric JWKS key rotation (uses a single
HS256 shared secret instead), and wiring employees/payroll to actually call this service for
tenant/permission enforcement — they don't yet.

The API Gateway (architecture doc §10) that sits in front of this and every other service now
exists as its own module — see [`/api-gateway`](../api-gateway/API_GATEWAY_GUIDE.md). It calls
this service's `GET /api/v1/me/context` on every protected request to resolve identity/permissions
before proxying downstream.

---

## 1. What it owns

| Concept | Table | Notes |
|---|---|---|
| Organization | `organization` | One row per tenant |
| User | `app_user` | "user" is a reserved Postgres keyword, hence `app_user`. Email is globally unique (see [§5](#5-design-decisions-worth-knowing)) |
| Role | `role` | `organization_id IS NULL` = system role template (the 7 seeded roles, §3); non-null = a custom per-org role |
| Permission | `permission` | Fixed, code-defined list (§3) — not tenant-editable in this MVP |
| user_role / role_permission | join tables | Many-to-many |
| UserLocationScope | `user_location_scope` | Schema present (Section 9's "Rahul scoped to Warehouse A" case) but no API built around it yet — not part of Core MVP |
| RefreshToken | `refresh_token` | Opaque, stored **hashed** (SHA-256), single-use rotation, server-side revocable |
| OrganizationServiceConfig | `organization_service_config` | Per-org, per-service ENABLED/DISABLED (architecture doc §5) |
| OutboxEvent | `outbox_event` | Outbox pattern — see [§6](#6-events) |

---

## 2. API Reference

All error responses share one shape:
```json
{ "error": { "code": "UNAUTHORIZED", "message": "...", "requestId": "..." } }
```

### 2.1 `POST /api/v1/auth/signup` — public
Creates an Organization + its first User (**Owner** role) + all 5 services `ENABLED` by default
(architecture doc §40 Flow A), and emits `OrganizationCreated`.

Request:
```json
{ "organizationName": "Acme Inc", "ownerEmail": "owner@acme.test", "ownerPassword": "supersecret123" }
```
Response `201`:
```json
{ "organizationId": "uuid", "userId": "uuid", "email": "owner@acme.test" }
```
`409 EMAIL_ALREADY_REGISTERED` if the email is already in use.

### 2.2 `POST /api/v1/auth/login` — public
Request: `{ "email": "...", "password": "..." }`
Response `200`: `{ "accessToken": "<JWT>", "refreshToken": "<opaque>" }`
`401 UNAUTHORIZED` on bad credentials or a non-`ACTIVE` account — same message either way
(doesn't reveal which check failed, so it can't be used to enumerate valid emails).

### 2.3 `POST /api/v1/auth/refresh` — public (the refresh token itself is the credential)
Request: `{ "refreshToken": "<opaque>" }`
Response `200`: a **new** access+refresh pair. The old refresh token is revoked in the same call
(single-use rotation) — reusing it afterward is a `401`, which is also how a stolen-and-replayed
token gets detected.

### 2.4 `POST /api/v1/auth/logout` — public
Request: `{ "refreshToken": "<opaque>" }` → `204`. Revokes that one refresh token (idempotent —
logging out twice, or logging out an already-expired token, is still `204`). Does **not**
invalidate the current access token (it just expires naturally within 15 minutes) — for
immediate access-token invalidation, see `token_version` in [§5](#5-design-decisions-worth-knowing).

### 2.5 `GET /api/v1/me` — requires `Authorization: Bearer <accessToken>`
```json
{ "userId": "uuid", "organizationId": "uuid", "email": "owner@acme.test", "roles": ["Owner"] }
```

### 2.6 `GET /api/v1/me/services` — requires access token
Architecture doc §7's friendly shape — the one a frontend nav actually reads.
```json
{
  "organizationId": "uuid",
  "services": { "inventory": true, "employeeManagement": true, "payroll": false, "payment": true, "audit": true },
  "version": 2
}
```

### 2.7 `GET /api/v1/me/permissions` — requires access token
```json
{ "permissions": ["inventory.view", "inventory.create", "...", "org.admin.manage_services"] }
```

### 2.8 `POST /api/v1/admin/services/{service}/enable` / `.../disable` — requires access token + `org.admin.manage_services`
`{service}` is one of `INVENTORY | EMPLOYEE | PAYROLL | PAYMENT | AUDIT` (case-insensitive).
`200` on success, `403 FORBIDDEN_PERMISSION` without the permission. Writes the DB row (source of
truth) and an outbox `ServiceEnabled`/`ServiceDisabled` event in the same transaction — per
architecture doc §6 step 4, **authorization never trusts the event alone**; every business
service re-checks the DB-backed status on every request via [§2.9](#29-get-internalv1organizationsorgidservice-config--internal-only).

### 2.9 `GET /internal/v1/organizations/{orgId}/service-config` — internal only
Authenticates via `Authorization: Bearer <app.internal-service-token>` (default `dev-internal-token`
— **not** a user access token; this is the shared service-credential convention every
`/internal/v1/*` endpoint in this repo uses). This is the exact contract inventory-service's
`AuthServiceClient`/`ServiceConfigResponse` was already built against.
```json
{ "organizationId": "uuid", "services": { "INVENTORY": "ENABLED", "PAYROLL": "DISABLED", "...": "..." }, "version": 2 }
```

---

## 3. Roles and permissions

The permission list is fixed/code-defined (architecture doc §9 — tenants can't invent new
permission strings in this MVP). All 24 permissions and the 7 seeded system roles come from
[`V2__seed_roles_permissions.sql`](src/main/resources/db/migration/V2__seed_roles_permissions.sql).

| Role | Permissions granted |
|---|---|
| **Owner** | *All 24 permissions* — every `inventory.*`, `employee.*`, `payroll.*`, `payment.*`, `audit.view`, and `org.admin.manage_services` |
| **Company Admin** | Same as Owner — all 24 |
| **Inventory Manager** | `inventory.view`, `inventory.create`, `inventory.update`, `inventory.stock_in`, `inventory.stock_out`, `inventory.transfer`, `inventory.adjust`, `inventory.approve`, `inventory.report` |
| **Warehouse Staff** | `inventory.view`, `inventory.stock_in`, `inventory.stock_out`, `inventory.transfer` — day-to-day movement only, not create/adjust/approve |
| **HR Manager** | `employee.view`, `employee.create`, `employee.update`, `employee.disable` |
| **Finance Payroll Manager** | `payroll.view`, `payroll.calculate`, `payroll.approve`, `payroll.process`, `payroll.export`, plus `payment.view`, `payment.approve` (architecture doc §21: payment failures route to Finance) |
| **Employee** (self-service) | `payroll.view` only — the "own payslip only" scoping (architecture doc §33) is a query-level concern inside Payroll, not modeled further here |

Custom, per-org roles are already supported by the schema (`role.organization_id` non-null) —
there's just no API to create one yet in this MVP; it would be a straightforward addition
(insert a `role` row + `role_permission` rows scoped to that org).

---

## 4. How every service connects

```mermaid
flowchart TB
    subgraph Clients
        C[Postman / curl / future frontend]
    end

    C -->|"ALL traffic — single entry point"| GW["API Gateway :8080\n(see /api-gateway)"]

    GW -->|"public: /api/v1/auth/**"| Auth[Auth Service :8084]
    GW -->|"protected: resolves identity via\nGET /api/v1/me/context, then\ninjects X-Org-Id/X-User-Id/\nX-Permissions/X-Roles"| Auth
    GW -->|"protected + headers injected"| Emp[Employee Service :8081]
    GW -->|"protected + headers injected"| Pay[Payroll Service :8082]
    GW -->|"protected + headers injected"| Inv[Inventory Service :8083]

    Eureka[(Eureka Server :8761)]
    GW -.registers + discovers lb://.-> Eureka
    Auth -.registers.-> Eureka
    Emp -.registers.-> Eureka
    Pay -.registers.-> Eureka
    Inv -.registers.-> Eureka

    Inv -->|"sync: service-status check\nGET /internal/v1/organizations/{id}/service-config"| Auth
    Inv -->|"sync: labor-rate lookup\nGET /internal/v1/employees/{id}/labor-rate"| Pay
    Pay -->|"sync: read-through employee attrs\nGET /internal/v1/employees/{id}"| Emp

    Emp -->|"outbox → employee.events"| Kafka((Kafka))
    Kafka -->|consumes| Pay
    Auth -->|"outbox → organization.events\n(OrganizationCreated, ServiceEnabled/Disabled)"| Kafka
    Inv -->|"outbox → inventory.events"| Kafka
    Kafka -->|"consumes (self, wastage-threshold alerts)"| Inv

    Auth --> AuthDB[(inventoryops_auth)]
    Emp --> EmpDB[(inventoryops_employees)]
    Pay --> PayDB[(inventoryops_payroll)]
    Inv --> InvDB[(inventory_saas)]
```

**Now built:** the API Gateway (architecture doc §10) — see [`/api-gateway`](../api-gateway/API_GATEWAY_GUIDE.md)
for the full write-up. It's the single public entry point; `/internal/v1/**` service-to-service
calls (the three arrows in the middle of the diagram above) still go direct, never through the
gateway, same as before. Inventory Service's `TenantFilter` trusting `X-Org-Id`/`X-User-Id`/
`X-Permissions` as "gateway-injected" is now actually true end-to-end for traffic that goes through
the gateway — a caller hitting inventory-service **directly** (bypassing :8080) could still
fabricate those headers, since TenantFilter itself doesn't verify who set them; closing that fully
would mean network-level isolation (no direct inbound access to :8081-8084 from outside the
cluster), which is a deployment/infra concern, not something either service's code can enforce by
itself.

---

## 5. Auth Service internals

```mermaid
flowchart TB
    subgraph "Public — no token required"
        AuthCtrl["AuthController\n/api/v1/auth/signup,login,refresh,logout"]
    end

    subgraph "Requires user JWT (AuthenticationFilter)"
        MeCtrl["MeController\n/api/v1/me, /me/services, /me/permissions"]
        AdminCtrl["AdminController\n/api/v1/admin/services/{service}/enable|disable"]
    end

    subgraph "Requires internal-service-token"
        IntCtrl["InternalOrganizationController\n/internal/v1/organizations/{id}/service-config"]
    end

    Filter["AuthenticationFilter\nparses Bearer JWT"] --> Resolver["PrincipalResolver\n(@Transactional: resolves\nroles+permissions, avoids\nLazyInitializationException)"]
    Resolver --> Ctx["CurrentUserContext\n(ThreadLocal per request)"]
    Ctx --> MeCtrl
    Ctx --> AdminCtrl

    AuthCtrl --> AuthSvc["AuthService"]
    AuthSvc --> Jwt["JwtService\nHS256 sign/verify,\nopaque refresh token,\nSHA-256 hash for storage"]
    AuthSvc --> Pwd["PasswordEncoder\n(BCrypt)"]
    AuthSvc --> Repos1[("organization, app_user,\nrole, refresh_token,\norganization_service_config")]

    AdminCtrl --> OrgSvc["OrgServiceConfigService"]
    IntCtrl --> OrgSvc
    OrgSvc --> Repos2[("organization_service_config")]

    AuthSvc --> Outbox["OutboxWriter\n(same transaction as the\nbusiness write)"]
    OrgSvc --> Outbox
    Outbox --> OutboxTbl[("outbox_event")]
    OutboxTbl --> Relay["OutboxRelayScheduler\n(poller, every 2s,\nretries, FAILED after 10)"]
    Relay -->|"organization.events"| Kafka((Kafka))

    style Filter fill:#f9f,stroke:#333
    style Resolver fill:#f9f,stroke:#333
```

**Request lifecycle for a protected endpoint** (e.g. `GET /api/v1/me/services`):
1. `AuthenticationFilter` reads `Authorization: Bearer <jwt>`, verifies the HS256 signature +
   expiry via `JwtService`.
2. `PrincipalResolver.resolve(userId)` — one `@Transactional` call that fetches the `AppUser` and
   fully materializes its `roles`/`permissions` LAZY collections *before* the transaction closes
   (this is the fix for a real bug caught during live testing — see [§7](#7-known-gaps--deliberate-simplifications)).
3. Checked: user exists, `status == ACTIVE`, and the JWT's embedded `tv` (token_version) claim
   still matches the DB's current value — a password change or "log out everywhere" bumps
   `token_version`, which invalidates every previously-issued access token instantly without a
   blocklist.
4. `CurrentUserContext` (a `ThreadLocal`) is populated for the controller to read, then cleared in
   a `finally` block once the request completes.

---

## 6. Events

Published to Kafka topic **`organization.events`**, keyed by `organization_id` (per-org
ordering, architecture doc §16):

| Event | Fired when |
|---|---|
| `OrganizationCreated` | Signup |
| `ServiceEnabled` | Admin enables a service |
| `ServiceDisabled` | Admin disables a service |

All follow the common envelope (architecture doc §34): `event_id`, `event_type`, `event_version`,
`organization_id`, `producer: "auth-service"`, `timestamp`, `correlation_id`, `aggregate_id`,
`payload`.

Outbox pattern: the event row is written in the **same DB transaction** as the business change
(signup / enable / disable), so a Kafka outage never desyncs the DB from "what should have been
published" — `OutboxRelayScheduler` just keeps retrying `PENDING` rows every 2 seconds until
Kafka is reachable again.

---

## 7. Known gaps / deliberate simplifications

- **HS256, not JWKS with rotation.** Architecture doc §8 calls for asymmetric signing with
  rotating keys published via JWKS. This uses one HS256 shared secret (`app.jwt.secret`) instead —
  real signature verification, just without key rotation or a publishable public key. Upgrading
  later is contained to `JwtService` + a new `/.well-known/jwks.json` endpoint.
- **Email is globally unique**, not unique-per-org as the doc's literal ERD (§32) shows — required
  to make the documented login contract (`{email, password}`, no org selector) actually resolve
  one user.
- **No email delivery.** Invite/password-reset flows weren't built this round at all (not even
  stubbed) — out of scope for the "Core MVP" pass.
- **MFA schema present, not enforced.** `mfa_enabled`/`mfa_secret_encrypted` columns exist on
  `app_user`; nothing reads or writes them yet.
- **No custom-role API.** The schema supports per-org custom roles; there's no endpoint to create
  one yet.
- **employees/payroll don't call this service at all.** Only inventory-service does (service-status
  checks, via `ServiceStatusGuard`/`AuthServiceClient`). Wiring employees/payroll for real
  tenant/permission enforcement is a separate, larger effort (they currently have no
  `organization_id` on any table at all) — so even though the Gateway now injects `X-Org-Id` on
  every request to them, neither service reads it yet.
- **API Gateway now exists** (see [`/api-gateway`](../api-gateway/API_GATEWAY_GUIDE.md)) but still
  has open gaps of its own: no rate limiting, no TLS termination (plain HTTP everywhere, matching
  every other service in this local-dev setup), and it resolves identity by calling
  `GET /api/v1/me/context` on every protected request rather than verifying the JWT itself — an
  extra network hop per request, traded for not duplicating the JWT secret and token-revocation
  logic in a second service.
