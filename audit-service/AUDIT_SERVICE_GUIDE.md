# Audit & Logging Service — Guide

Implements architecture doc Section 15: an immutable business audit trail, built by consuming
every domain event topic (Section 16) rather than being written to directly by other services.

Runs on **port 8086**, registers with Eureka, owns its own Postgres database
(`inventoryops_audit`). Never produces any event of its own — read-only from Kafka's point of
view, and read-only from the API's point of view (no create/update/delete endpoint exists).

## What it does

1. **Consumes all five domain topics** in one consumer group (`audit-service`):
   `organization.events`, `employee.events`, `inventory.events`, `payroll.events`, `payment.events`.
2. For each event, deduplicates by `event_id` (a redelivered event is a no-op — Section 16/19),
   then writes one immutable `audit_event` row.
3. Two ways a row gets built:
   - **Explicit `Audited` envelope** — a producer that already knows exactly what changed emits
     `{action, resourceType, resourceId, actorUserId, before, after}` alongside its normal domain
     event (Section 16's note on audit-sensitive changes). Auth Service does this today for
     `ServiceEnabled`/`ServiceDisabled`; used verbatim, precise `before`/`after` state.
   - **Generic domain event** (e.g. `EmployeeCreated`) — `resourceType` is inferred by stripping a
     known verb suffix (`Created`, `Disabled`, `Recorded`, …) off the event type name; the full
     payload is stored as `after` (there's no `before` for a fact that "just happened"). Best
     effort — a producer that cares about precision should emit an explicit `Audited` envelope
     instead.
4. `GET /api/v1/audit/events` — paginated, filterable (`action`, `resourceType`, `resourceId`,
   `userId`, `occurredFrom`/`occurredTo`), gated by `audit.view`. Always scoped to the caller's
   organization from `X-Org-Id` — filters narrow within that org, they never widen past it.

## Why no `ServiceStatusGuard`

Every other business service checks whether its own service is `ENABLED` for the org before
doing anything (Section 6 step 4). Audit doesn't — per Section 33's API table, `audit.view` is
`"AUDIT always on"`, the same always-on model as Auth's own endpoints (Section 3: both are
platform services, not toggleable per org).

## Known gaps

- **No per-topic DLQ.** A malformed message is logged and skipped so it can't stall the consumer
  group, but there's no dead-letter topic to replay it from later (Section 16's fuller answer).
- **No retention/archival policy** (Section 15 mentions this as a documented possibility, not a
  Phase-1 requirement).
- **`ip_address` is always null.** Nothing in this platform currently threads the caller's IP
  through into an event payload for Audit to pick up — the column exists per the doc's schema but
  nothing populates it yet.
- **Only Auth Service emits the explicit `Audited` envelope today.** Other audit-sensitive changes
  (a future custom-role API, permission edits) should follow the same pattern once they exist.
- **DB-level `REVOKE UPDATE, DELETE`** (Section 15) is written as a commented-out migration
  statement, not actually applied — every service in this repo connects as the Postgres
  superuser locally, against which a revoke is a no-op. Takes effect once a least-privilege
  runtime role exists, same prerequisite inventory-service's own RLS setup already documents.
