# Inventory Service — implementation notes

This is the Inventory microservice for the Multi-Tenant Inventory & Business Operations SaaS
(see `inventory-saas-architecture (1).md`). It implements the Phase 1 slice of Section 11 and the
cross-cutting concerns (multi-tenancy, authZ, outbox/Kafka, idempotency) that every business
microservice in the platform needs.

For a deep-dive walkthrough of how it all fits together, see `INVENTORY_SERVICE_GUIDE.md`.

## What's implemented

- **Core domain** (Section 11/32): Product, Category, Unit, Location, Stock, InventoryTransaction,
  Batch, Activity/ActivityLabor (Job/Recipe/BOM anchor, kept inside Inventory per Section 11's
  recommendation), Supplier, PurchaseOrder/PurchaseOrderItem, GoodsReceipt, Wastage.
- **Stock movements**: stock-in, stock-out, transfer, adjustment, wastage, and PO → goods receipt —
  each writes an immutable `InventoryTransaction` with before/after quantities (traceability,
  Section 2C) and maintains the derived `Stock` balance under a pessimistic row lock, taken in a
  canonical order across the two locations for `transfer` so opposite-direction concurrent transfers
  between the same two locations can't deadlock.
- **Batch consumption (FEFO)**: stock-out and wastage draw down batch-tracked products'
  `Batch.remainingQty` earliest-expiry-first via `BatchAllocationService`, splitting into one
  `InventoryTransaction` row per batch actually consumed when a request spans more than one batch.
  `POST /stock-out` returns an array for this reason (see the API table below).
- **Cost tracking** (Section 20): weighted-average product costing (`CostingService`), snapshotted
  onto every transaction; `GET /api/v1/inventory/activities/{id}/cost` sums material + labor +
  wastage cost for a job/recipe — plain SQL/Java aggregation, no AI.
- **Multi-tenancy, enforced at three independent layers** (Section 4):
  1. `TenantFilter` reads `organization_id`/`user_id` only from gateway-injected headers, never
     body/query.
  2. Every repository method takes `organizationId` explicitly.
  3. **Postgres Row-Level Security that actually applies** — the app connects as a separate,
     least-privilege `inventory_app` role (not the schema owner), provisioned by
     `docker/postgres-init/01-roles.sql`; Flyway migrations run as a different, schema-owning
     `inventory_owner` role via its own `spring.flyway.*` connection. `TenantAwareDataSource` sets
     the session GUC `app.org_id` on every connection checkout so the RLS policies in
     `V1__init_inventory_schema.sql` bind correctly. `inventory_transaction` additionally has
     `UPDATE`/`DELETE` revoked from `inventory_app` at the DB level — the ledger's immutability isn't
     just application-layer discipline.
- **AuthZ** (Section 9): `@RequirePermission` + `PermissionAspect` enforce, in order, (1) the
  INVENTORY service-enabled check against Auth's `/internal/v1/organizations/{orgId}/service-config`,
  then (2) the permission check. Location scope (`X-Location-Scope`) is checked in the service layer
  against the request's location(s).
  - `ServiceStatusGuard`'s resolution order: fresh cache → live Auth call → a **bounded** stale-cache
    fallback (`fail-open-grace-seconds`, default 300s) with a warning → **fail closed** (deny) if
    Auth is unreachable and there's no usable cache. An Auth outage no longer silently leaves every
    org's services permanently "enabled."
  - Outbound calls to Auth/Employee Service have explicit connect/read timeouts (2s/3s default) so a
    hung dependency can't hold a request thread open indefinitely.
- **Outbox + Kafka** (Section 16/19): every mutation writes an `OutboxEvent` row in the same DB
  transaction; `OutboxRelayScheduler` polls and publishes to `inventory.events`, keyed
  `organization_id:aggregate_id`. An event that fails `app.kafka.outbox.max-attempts` times (default
  10) is marked `FAILED` and logged at ERROR instead of retried silently forever.
- **Idempotency** (Section 33): `Idempotency-Key` header required on stock-in/out/transfer/
  adjustment/wastage; `IdempotencyService` replays identical requests and rejects reused keys with a
  different payload, all inside the same transaction as the business write.
- **Update/deactivate + reporting endpoints**: `PATCH` on products, locations, suppliers, categories,
  units (partial update; `isActive: false` deactivates); `PATCH
  /stock/{productId}/{locationId}/reorder-level` (the thing that actually lets the "stock below
  reorder level" exception rule fire — nothing could set a non-default threshold before);
  `GET /stock/below-reorder-level`; `POST /purchase-orders/{id}/cancel`.
- **"PO delayed" tracking** (Section 2B/21): `PurchaseOrder` now has an optional
  `expectedDeliveryDate`; `GET /purchase-orders/overdue` surfaces POs still awaiting delivery past
  that date (pull-based, `inventory.view`, also logs a `WARN` when non-empty); `PATCH
  /purchase-orders/{id}/delay-reason` records why (`inventory.update`) — who set it and when is
  captured too. This was one of the doc's exception rules that had no implementation at all before.
- **Pagination is capped** — `?size=` beyond `app.pagination.max-page-size` (default 200) is clamped,
  not honored as-is.
- **API docs**: Swagger UI at `/swagger-ui.html`, OpenAPI JSON at `/v3/api-docs` (springdoc).
- **Error shape** (Section 33/35): `GlobalExceptionHandler` + `Exceptions` factory produce the common
  `{ "error": { code, message, requestId } }` shape with the documented codes, including 404
  `TENANT_MISMATCH` (not 403) for cross-tenant probes.
- **Health**: `/actuator/health/{liveness,readiness}` plus plain `/healthz` / `/readyz` aliases.
- **Tests**: unit tests (Mockito, no Docker needed) for the core stock-movement logic, batch
  allocation, and idempotency replay; one Testcontainers-backed integration test
  (`TenantIsolationIT`) that's the mandatory "seed two orgs, cross-tenant read must 404" check the
  architecture doc calls for as a CI gate (Section 38) — see **Testing** below for how to run it.

## What's deliberately deferred (Phase 2+, per Section 41)

- Redis-backed service-config/permission cache (an in-memory TTL cache stands in for Phase 1 — no
  Redis dependency was in the starting `pom.xml`; swapping `ServiceStatusGuard`'s cache for Redis is
  a self-contained change).
- A circuit breaker (e.g. Resilience4j) around the Auth/Employee Service calls — timeouts are in
  place, but there's no half-open/backoff behavior yet, just per-call timeout + the existing
  fail-open/fail-closed logic.
- Notification dispatch is a log line today (`WastageService.checkThreshold`,
  `PurchaseOrderService.overdue`); wire it to the platform's eventual Notification component per
  Section 21. In particular, "PO delayed" is pull-based (`GET /purchase-orders/overdue`), not a
  proactive background push — Inventory Service doesn't own the list of organizations needed to
  sweep across all of them from a background thread the way `OutboxRelayScheduler` does for the
  (non-tenant-data) outbox table.
- Batches aren't scoped per-location in the schema (`Batch.productId` only) — FEFO allocation is
  correct for a single-location deployment but doesn't model batch residency across warehouses yet.
- Full `/me/permissions`-driven header contract — this service currently trusts
  `X-Permissions`/`X-Location-Scope` headers from the gateway (documented assumption in
  `application.yml`); align exactly with whatever the Gateway/Auth team finalizes.
- Per-service dedicated DB instance, HA Postgres, full K8s autoscaling (Section 36 Option B).
- Custom business metrics (stockout rate, wastage rate, outbox lag) beyond default actuator/Prometheus.

## Running locally

```
docker compose up -d          # Postgres + Kafka
./mvnw spring-boot:run --spring.profiles.active=local
```

The **`local` profile matters**: `ServiceStatusGuard` now fails *closed* by default when Auth
Service is unreachable (the correct posture once Auth Service is real) — but Auth Service doesn't
exist in this project yet, so without `local` every permission-checked endpoint would 403. The
`local` profile (`application-local.yml`) sets `app.auth-service.dev-assume-enabled: true`, which
logs a loud warning and treats every service as enabled instead. **Never use this profile, or that
flag, anywhere Auth Service is real.**

The service listens on `:8082`. Because it trusts gateway-injected headers, calling it directly
(without a gateway in front) requires setting `X-Org-Id` and `X-User-Id` yourself, e.g.:

```
curl -X POST http://localhost:8082/api/v1/inventory/locations \
  -H "X-Org-Id: 11111111-1111-1111-1111-111111111111" \
  -H "X-User-Id: 22222222-2222-2222-2222-222222222222" \
  -H "X-Permissions: inventory.view,inventory.create" \
  -H "Content-Type: application/json" \
  -d '{"type":"WAREHOUSE","name":"Main Warehouse"}'
```

Swagger UI: http://localhost:8082/swagger-ui.html (note: calls made from the Swagger UI itself still
need the same headers — use "Try it out" and add them manually, or prefer Postman/curl for anything
beyond browsing the contract).

### About the two Postgres roles

`docker-compose.yml` now starts Postgres with `POSTGRES_USER=inventory_owner` and mounts
`docker/postgres-init/01-roles.sql`, which — on first container init only — creates a second,
least-privilege `inventory_app` login role and grants it just the DML it needs. `application.yml`
points `spring.datasource.*` at `inventory_app` (what the running app uses) and `spring.flyway.*` at
`inventory_owner` (what runs migrations). This split is what makes the Row-Level Security policies
real instead of a no-op — see `INVENTORY_SERVICE_GUIDE.md` §4 for why.

If you already had a Postgres volume from before this change, wipe it first (`docker compose down -v`)
so the init script actually runs against a fresh data directory.

## Testing

```
./mvnw test                          # unit tests only — fast, no Docker required
./mvnw test -Dtest=TenantIsolationIT # the Testcontainers integration test — needs Docker running
```

`TenantIsolationIT` isn't picked up by the default `./mvnw test` run (it's named `*IT`, not `*Test`,
specifically so the fast unit-test loop doesn't need Docker) — run it explicitly, or wire it into a
CI job via `maven-failsafe-plugin` bound to the `verify` phase if you want it enforced automatically
per the architecture doc's "tenant-isolation tests are a required CI gate" (Section 38).
