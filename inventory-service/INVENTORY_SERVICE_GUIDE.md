# Inventory Service — Complete Guide

This document explains how the Inventory microservice is built, how a request actually flows
through it end to end, how every piece connects, and what each API does. It describes the code as
it exists in this repository (`com.company.inventory_service`), not just the aspirational
architecture doc it was built from.

For quick "how do I run/test this" instructions, see `README-INVENTORY.md`. This file is the deep
dive.

---

## 1. What this service owns

Inventory Service is one of several planned business microservices in a multi-tenant SaaS platform
(workshops, restaurants, retailers, etc. all sharing one codebase, differentiated by configuration,
not forks). This service owns everything to do with **products, stock, purchasing, and cost** for
one organization at a time:

- Product catalog (Category, Unit, Product)
- Locations (warehouses/outlets) and per-location stock balances
- Every stock movement (in, out, transfer, adjustment, wastage, purchase receipt) as an immutable
  ledger
- Suppliers, Purchase Orders, Goods Receipts
- Wastage as a first-class, reportable entity
- A lightweight Job/Recipe ("Activity") anchor used to roll material + labor + wastage cost up to a
  job or recipe batch

It does **not** own identity, authentication, payroll, or payments — those are (or will be)
separate services. It talks to two of them today, both as thin, optional HTTP clients:

- **Auth Service** — asked "is INVENTORY enabled for this org right now?"
- **Employee Service** — asked "what's this employee's current labor rate?"

Neither exists yet in your project, so both calls degrade gracefully (logged warnings, or — for
Auth — a deliberate deny once a grace period elapses, not crashes) — see §10.

---

## 2. How everything connects — relationships, when stock actually exists, and real scenarios

This section is the one to read if §5's domain-model diagram feels abstract — it walks the same
entities as a chain of cause and effect: what has to exist before what, what triggers what, and what
an authorized person actually does with each piece day to day.

### The relationship chain, in plain language

- An **Organization** (not owned by this service — Auth owns it) has **Locations** — warehouses and
  outlets. A location has to exist before anything else does; it's the first thing you create.
- A **Product** belongs to the organization, optionally filed under a **Category** and measured in a
  **Unit**. A product on its own has no quantity anywhere yet — creating a product does not create
  any stock.
- **Stock** is the pairing of *one Product* with *one Location* — "how many of this thing are at this
  place." Critically: **a `Stock` row does not exist until the first movement touches that
  product+location pair.** There's no step where you "initialize" stock for a new product — the
  first `stock-in`, or the first goods receipt against a Purchase Order, creates the `Stock` row
  automatically (`StockService.lockOrCreate`, starting at quantity 0, then immediately updated).
  Query `GET /stock` before that happens and the pair simply won't appear in the list — not zero, not
  an error, just absent.
- Every change to that quantity — for *any* reason — is recorded as an **InventoryTransaction** row
  first, and `Stock.quantityOnHand` is just the running total of those rows (§6 explains this in
  detail). The five ways a transaction gets created:
  - **`stock-in`** — a manual/generic addition (or the first side of getting stock into the system
    at all, outside formal purchasing).
  - **Purchase Order → Goods Receipt** — the formal purchasing path: a **Supplier** is issued a
    **PurchaseOrder** with one or more **PurchaseOrderItem** lines; when goods physically arrive, a
    **GoodsReceipt** is recorded against it, which is what actually writes the
    `InventoryTransaction(PURCHASE_RECEIPT)` and increases `Stock` — the PO itself never touches
    stock, only receiving against it does.
  - **`stock-out`** — a reduction (a sale, a job/recipe consuming material, a generic issue).
  - **`transfer`** — moves quantity from one Location's `Stock` row to another's for the same
    product, atomically.
  - **`adjustment`** — a signed correction (cycle count, damage found, data-entry fix) not tied to
    any of the above.
- If a Product is **batch-tracked**, receiving stock also creates/updates **Batch** rows
  (`batch_no`, `expiry_date`, `remaining_qty`); consuming stock (`stock-out` or `wastage`) draws
  those batches down earliest-expiry-first and can therefore produce more than one
  `InventoryTransaction` row for a single API call (§5's batch note).
- **Wastage** is a special kind of stock-out: it reduces `Stock`/`Batch` exactly like `stock-out`
  does, but *additionally* writes a dedicated `Wastage` row (reason code, cost) for reporting —
  because "we sold it" and "we threw it away" need to be distinguishable even though both remove
  quantity.
- An **Activity** (a Job or a Recipe) doesn't hold any quantity itself — it's a label. A `stock-out`
  optionally carries an `activityId`, which is what lets `GET /activities/{id}/cost` later sum up
  "everything consumed for this job/recipe." **ActivityLabor** rows (hours × a snapshotted pay rate)
  attach to the same `Activity` for the labor side of that cost.

### Architecture / relationship diagram

```mermaid
flowchart TB
    subgraph MasterData["Master data — created once, referenced everywhere"]
        Supplier
        Category
        Unit
        Location
        Product
    end

    subgraph Purchasing["Purchasing flow"]
        PO["PurchaseOrder\n(status: DRAFT→SUBMITTED→\nPARTIALLY_RECEIVED/RECEIVED/CANCELLED)"]
        POI[PurchaseOrderItem]
        GR[GoodsReceipt]
    end

    subgraph Ledger["The ledger — single source of truth"]
        Txn["InventoryTransaction\n(STOCK_IN / STOCK_OUT / TRANSFER /\nADJUSTMENT / WASTAGE / PURCHASE_RECEIPT)"]
        Batch
    end

    subgraph Derived["Derived / computed — created lazily on first movement"]
        Stock["Stock\n(product, location) → quantity_on_hand"]
    end

    subgraph Ops["Operational entities"]
        Activity["Activity\n(JOB or RECIPE)"]
        ActivityLabor
        Wastage
    end

    Category --> Product
    Unit --> Product
    Supplier -->|"issued to"| PO
    PO --> POI
    POI -->|"for product"| Product
    PO -->|"received against —\n1+ receipts, partial OK"| GR
    GR -->|"writes PURCHASE_RECEIPT,\nupdates weighted-avg cost"| Txn

    Product --> Txn
    Location --> Txn
    Product -->|"if isBatchTracked"| Batch
    Batch -->|"FEFO-consumed by\nstock-out / wastage"| Txn

    Txn -->|"folds into (before_qty → after_qty)"| Stock
    Product -.->|"scopes"| Stock
    Location -.->|"scopes"| Stock

    Activity -->|"stock-out tagged\nwith activityId"| Txn
    Activity --> ActivityLabor
    Activity -.->|"optional attribution"| Wastage
    Wastage -->|"writes WASTAGE,\nmirrors the stock-out"| Txn

    classDef derived fill:#f5f5f5,stroke:#999,stroke-dasharray: 3 3
    class Stock derived
```

The dashed box is deliberate: `Stock` is the only entity in this whole diagram that's *derived*, not
*authored* — nothing ever writes to it directly except as a side effect of a ledger write.

### End-to-end scenarios — when each API actually gets used

**A. Setting up a new outlet before it can sell anything**
1. `POST /locations` (`type: OUTLET`) — the outlet has to exist first.
2. `POST /categories`, `POST /units`, `POST /products` — catalog it sells from.
3. Nothing has any quantity yet. `GET /stock` for this location returns nothing until step B or C happens.

**B. Formal purchasing — ordering from a supplier and receiving it**
1. `POST /suppliers` (once, reused for every future order).
2. `POST /purchase-orders` with line items and (optionally) an `expectedDeliveryDate` — status `SUBMITTED`. Stock is **still** untouched at this point; a PO is a commitment, not a receipt.
3. Time passes. If the delivery date comes and goes with nothing received: `GET /purchase-orders/overdue` is how a manager notices ("PO delayed"), and `PATCH /purchase-orders/{id}/delay-reason` records why (e.g. "supplier factory backlog") — visible to anyone with `inventory.view` from then on via the PO's normal `GET`.
4. Goods arrive (maybe partially): `POST /purchase-orders/{id}/goods-receipts` — **this** is what writes `InventoryTransaction(PURCHASE_RECEIPT)`, creates/updates `Stock`, and updates the product's weighted-average cost. PO status becomes `PARTIALLY_RECEIVED` or `RECEIVED` depending on whether every line is now fully received.
5. If a PO is wrong and nothing's been received yet: `POST /purchase-orders/{id}/cancel`.

**C. A retailer selling a product — no job/recipe involved**
1. Assume stock already exists from scenario B (or a manual `POST /stock-in`).
2. A sale happens: `POST /stock-out` with just `productId`/`locationId`/`qty` — no `activityId`. `Stock` decreases; the ledger row exists for audit, but there's no job/recipe to attribute cost to, and that's fine — this endpoint doesn't require one.

**D. A mechanic completing a repair job (workshop)**
1. `POST /activities` (`type: JOB`) when the job starts.
2. As parts are used: `POST /stock-out` with `activityId` set to that job, and `employeeId` for who did the work.
3. `POST /activities/{id}/labor` for hours worked — the employee's current rate is fetched from Employee Service and snapshotted, so it won't drift later.
4. Job's done: `GET /activities/{id}/cost` — material (every stock-out tagged to this job) + labor, summed. This is the number that goes on the customer's invoice.

**E. A restaurant kitchen running a recipe with perishable ingredients**
1. Ingredients are batch/expiry-tracked products: `POST /stock-in` with `batchNo`/`expiryDate` each time a delivery of tomatoes, say, arrives — creates/updates `Batch` rows alongside `Stock`.
2. `POST /activities` (`type: RECIPE`) for today's production run.
3. `POST /stock-out` for the ingredients, tagged with that `activityId` — if today's tomato requirement spans two deliveries (two batches), the **response is an array**: one element per batch actually drawn from, earliest-expiry-first, automatically.
4. Some ingredient spoils before use: `POST /wastage` (reason `"SPOILED"`) — same FEFO batch draw-down, plus a dedicated reportable record.
5. `GET /activities/{id}/cost` — same endpoint as the mechanic's job, now reads as "recipe cost."

**F. Moving stock between a warehouse and an outlet**
- `POST /transfer` with `fromLocationId`/`toLocationId` — one atomic operation, two ledger rows (one per side), linked by a shared reference id so the movement can be traced as a pair.

**G. Reconciling a physical count**
- Someone counts the shelf and it doesn't match the system: `POST /adjustment` with a signed `deltaQty` and a `reason`. Small deltas need only `inventory.adjust`; deltas past the configured threshold also need `inventory.approve` — a second set of eyes on large corrections.

**H. A manager's daily exception check**
- `GET /stock/below-reorder-level` — anything that needs reordering (assuming someone previously called `PATCH /stock/{productId}/{locationId}/reorder-level` to set a threshold).
- `GET /purchase-orders/overdue` — anything that should have arrived and hasn't.
- Both are pull-based reads an authorized person (or a frontend polling on a timer) checks on demand — see §6's note on why these aren't proactive push alerts yet.

---

## 3. The shape of a request — full lifecycle

Every API call, from the moment it hits Tomcat to the moment a response goes out, passes through
these layers in order:

```mermaid
flowchart TD
    A["HTTP request\n(from Gateway, or curl/Postman in dev)"] --> B["TenantFilter\n(servlet Filter)"]
    B -->|"missing/invalid X-Org-Id or X-User-Id"| B1["401 UNAUTHORIZED\n(hand-written JSON, short-circuits here)"]
    B -->|"headers OK"| C["TenantContext bound to this thread\n+ MDC populated for structured logs"]
    C --> D["TenantAwareDataSource\n(on first DB connection checkout,\nsets Postgres session var app.org_id)"]
    C --> E["Spring MVC dispatch to @RestController method"]
    E --> F["PermissionAspect\n(@RequirePermission on the method)"]
    F -->|"service disabled for org"| F1["403 SERVICE_DISABLED"]
    F -->|"permission missing"| F2["403 FORBIDDEN_PERMISSION"]
    F -->|"OK"| G["Controller method body"]
    G --> H["Service layer\n(business rules, location-scope check,\nStock row lock, costing, outbox write)"]
    H --> I["Repository layer\n(every query explicitly filtered\nby organizationId)"]
    I --> J[("PostgreSQL\nschema: inventory\nRLS policies as backstop")]
    H --> K["Response DTO"]
    K --> L["200/201 JSON response"]
    G -->|"any exception"| M["GlobalExceptionHandler"]
    M --> N["Common error JSON shape\n{ error: { code, message, requestId } }"]
```

### Why it's built this way

- **Multi-tenancy is enforced at three independent layers**, so a bug in any one of them doesn't
  leak data across organizations:
  1. `TenantFilter` — the org id can *only* come from the `X-Org-Id` header the Gateway is trusted
     to inject; it's never read from the request body or query string.
  2. Every repository method takes `organizationId` explicitly (e.g.
     `findByIdAndOrganizationId(id, organizationId)`) — there is no method that can accidentally
     fetch another org's row.
  3. Postgres **Row-Level Security that actually applies**: the app connects as `inventory_app`, a
     separate least-privilege role that owns nothing — RLS policies are silently bypassed for a
     table's *owner*, which is exactly why Flyway migrations run as a different role
     (`inventory_owner`, via its own `spring.flyway.*` connection) than the app's runtime
     `spring.datasource.*` connection. See `docker/postgres-init/01-roles.sql`. `TenantAwareDataSource`
     sets the session variable `app.org_id` on every JDBC connection the moment it's checked out of
     the pool, and every table has an RLS policy requiring `organization_id = app.org_id`. Even if
     layer 2 were bypassed by a bug, the database itself refuses the row.

- **Authorization happens in the service, not the Gateway.** `@RequirePermission("inventory.x")` on
  a controller method triggers `PermissionAspect`, which checks, in this order:
  1. Is `INVENTORY` enabled for this org right now? (via `ServiceStatusGuard`, §10)
  2. Does the caller's permission set (from the `X-Permissions` header) contain this permission?

  Only after both pass does the controller method body run. Location-level scope (e.g. "this
  Inventory Manager can only touch Warehouse A") is checked one level deeper, inside the service
  methods that touch stock, against `X-Location-Scope`.

- **Errors always come back in one shape** — `{ "error": { "code", "message", "requestId" } }` —
  whether it's a validation failure, a permission failure, or an unexpected exception.
  `GlobalExceptionHandler` is the single place that maps exceptions to that shape and the right HTTP
  status.

---

## 4. Where identity/permissions come from (and the dev-mode workaround)

In production, the API Gateway sits in front of this service, validates the caller's JWT, and
forwards these trusted headers — never anything the client could forge:

| Header | Meaning |
|---|---|
| `X-Org-Id` | Tenant id — every row this request touches is scoped to this org |
| `X-User-Id` | Who's making the request (used for `created_by` audit fields) |
| `X-Permissions` | Comma-separated resolved permission codes (`inventory.view`, `inventory.stock_out`, …) |
| `X-Location-Scope` | Comma-separated location UUIDs this user is restricted to; empty = no restriction |
| `X-Request-Id` / `X-Correlation-Id` | Tracing — echoed back in the response and in every log line |

Since there's no Gateway/Auth Service running yet in your setup, you supply these headers yourself
(Postman's collection pre-request script does it automatically from the environment). That's a
deliberate, documented stand-in — see `README-INVENTORY.md` — not a different code path; the
service behaves identically once a real Gateway starts sending these headers.

---

## 5. The domain model — how the tables connect

```mermaid
erDiagram
    PRODUCT ||--o{ STOCK : "has balance per location"
    LOCATION ||--o{ STOCK : "holds"
    PRODUCT ||--o{ INVENTORY_TRANSACTION : "moved by"
    LOCATION ||--o{ INVENTORY_TRANSACTION : "at"
    PRODUCT ||--o{ BATCH : "batch/lot of"
    PRODUCT ||--o{ WASTAGE : "wasted"
    LOCATION ||--o{ WASTAGE : "at"
    ACTIVITY ||--o{ INVENTORY_TRANSACTION : "material consumed for"
    ACTIVITY ||--o{ ACTIVITY_LABOR : "labor logged for"
    ACTIVITY ||--o{ WASTAGE : "wastage attributed to (optional)"
    SUPPLIER ||--o{ PURCHASE_ORDER : "issued to"
    PURCHASE_ORDER ||--o{ PURCHASE_ORDER_ITEM : "line items"
    PURCHASE_ORDER_ITEM }o--|| PRODUCT : "for product"
    PURCHASE_ORDER ||--o{ GOODS_RECEIPT : "received against"
    CATEGORY ||--o{ PRODUCT : "classifies"
    UNIT ||--o{ PRODUCT : "measured in"
```

**Every table** carries `organization_id`. Foreign keys only ever point within this service's own
`inventory` schema — nothing here has a DB-level foreign key into another service's data (Employee,
Auth, etc.); those references (`employee_id`, `created_by`) are plain UUID columns, resolved via
HTTP call or left as opaque ids, exactly as the "no cross-service SQL" rule requires.

### One schema, many industries — same tables, different field values, zero forked code

This is the platform's central bet (architecture doc Section 2): a mechanical workshop, a
restaurant, and a plain retailer all run on **exactly the same tables, the same entities, the same
endpoints** — there is no `if (industry == 'RESTAURANT')` branch anywhere in this codebase, no
per-industry table, no per-industry service. Differentiation happens entirely through *which values*
an org puts into the same generic columns, mainly `Product.type`, the two batch/expiry flags,
`Product.customAttributes` (a JSONB free-form bag), and how (or whether) `Activity` gets used:

| | **Mechanical workshop** | **Restaurant / food outlet** | **Plain retailer** |
|---|---|---|---|
| `Product.type` | `PART` (a brake pad, an alternator) or `CONSUMABLE` (oil, coolant) | `CONSUMABLE` (an ingredient) or `GOODS` (packaged drinks) | `GOODS` |
| `isBatchTracked` / `isExpiryTracked` | usually `false` — most parts aren't lot-tracked | usually `true` — ingredients spoil, FEFO matters (§5 above) | usually `false` |
| `Product.customAttributes` example | `{"partNumber":"BP-4471","fitsVehicleVin":["1HGCM..."]}` | `{"cuisineTag":"italian","allergens":["gluten","dairy"]}` | `{"season":"SS25","color":"navy"}` |
| `Activity.type` | `JOB` — one row per repair/work order | `RECIPE` — one row per dish or production batch | not used at all |
| `stock-out.activityId` | ties parts consumed to *this specific repair job* | ties ingredients consumed to *this specific recipe/production run* | omitted — a retail sale is just a stock-out with no job/recipe to attribute to |
| `GET /activities/{id}/cost` | "what did repair job #4821 actually cost" = parts + the mechanic's logged hours | "what did today's 40 portions of lasagna actually cost" = ingredients + kitchen labor | not applicable — retail doesn't have a job/recipe concept to cost |
| `Wastage.reasonCode` example | `"DEFECTIVE_PART"`, `"DAMAGED_IN_INSTALL"` | `"SPOILED"`, `"EXPIRED"`, `"PREP_WASTE"` | `"DAMAGED"`, `"THEFT"` |
| `Location.type` | `WAREHOUSE` = parts store; `OUTLET` = service bay/branch | `WAREHOUSE` = central kitchen/commissary; `OUTLET` = the restaurant floor | `WAREHOUSE` = DC; `OUTLET` = storefront |

Concretely, comparing two `POST /stock-out` calls — same endpoint, same code path, same
`InventoryTransactionService.stockOut(...)`, only the payload and what the org chose to put in
`customAttributes` differ:

```jsonc
// A mechanic consumes a brake pad on a repair job
{ "productId": "<brake-pad-part>", "locationId": "<service-bay>", "qty": 1,
  "activityId": "<job-4821>", "employeeId": "<mechanic-id>" }

// A kitchen consumes tomatoes for today's lasagna batch — isBatchTracked=true on the product
// means this one call may fan out into several InventoryTransaction rows under the hood (§5),
// nothing the caller has to know or do differently.
{ "productId": "<tomatoes>", "locationId": "<kitchen>", "qty": 12,
  "activityId": "<recipe-lasagna-batch-17>", "employeeId": "<chef-id>" }
```

The `activityId` field is what makes Section 20's cost roll-up (material + labor + wastage cost for
one `Activity`) mean "job cost" for a workshop and "recipe cost" for a restaurant — it's the exact
same aggregation query in `ActivityService.cost(...)` either way. A retailer that never creates any
`Activity` rows and never passes `activityId` simply never uses that endpoint; nothing else about the
service changes or needs configuring for that to work.

What this pass of the guide does *not* cover, because the code doesn't do it yet: there's no
per-industry template/preset (e.g. a "restaurant" onboarding flow that pre-creates common categories
or default reason codes), no validation that `customAttributes` matches an industry-specific shape,
and no UI-side awareness of any of this — it's purely a data-modeling convention today, enforced by
nothing but the fact that the schema doesn't force any particular set of fields to be populated.

### The single most important idea: `Stock` is a derived value, `InventoryTransaction` is the truth

`Stock.quantity_on_hand` is a materialized number that's convenient to query, but it's always
computed as a fold over `InventoryTransaction` rows. Every mutation — stock-in, stock-out, transfer,
adjustment, wastage, purchase receipt — does the same three things inside one DB transaction:

1. **Lock** the `Stock` row for `(product_id, location_id)` (`SELECT ... FOR UPDATE`), creating it
   with quantity 0 if it's the first movement ever for that pair.
2. **Compute** `before_qty` → `after_qty` and write it onto a new, immutable `InventoryTransaction`
   row (nothing is ever updated or deleted from this table).
3. **Write** the new quantity back onto the `Stock` row.

That gives full traceability for free: "how did this product get to this quantity at this
location" is just "list `InventoryTransaction` rows for this product+location, ordered by time."

### Batch consumption is FEFO, and it's real now

For a batch-tracked product, stock-out and wastage don't just decrement `Stock` — they draw down
`Batch.remainingQty` too, earliest-expiry-first, via `BatchAllocationService.allocate(...)`. A
request whose quantity spans more than one batch produces multiple `InventoryTransaction` rows (one
per batch), each with its own accurate `before_qty`/`after_qty` chained against the running total,
not one row with an ambiguous batch reference. `BatchRepository.findConsumableFefo(...)` locks the
candidate batches for update, so two concurrent stock-outs against the same product can't both
allocate from the same physical units.

Note `Batch` is keyed by `(organization_id, product_id)`, not per-location — the schema doesn't
model which location a batch's remaining units physically sit at. FEFO allocation is correct for a
single-location deployment; modeling per-location batch residency precisely is a Phase 2 item.

---

## 6. What each API group does

Base path for everything: `/api/v1/inventory/...` (except the two health aliases). Every mutating
endpoint requires the permission shown; `RequirePermission` throws `403 SERVICE_DISABLED` first if
`INVENTORY` isn't enabled for the org, then `403 FORBIDDEN_PERMISSION` if the caller lacks the
permission.

### Master data

| Endpoint | Permission | What it does |
|---|---|---|
| `GET/POST /categories` | `view` / `create` | Simple org-scoped lookup list |
| `GET/POST /units` | `view` / `create` | Simple org-scoped lookup list |
| `GET/POST /locations`, `GET /locations/{id}` | `view` / `create` | Warehouses/outlets. Name must be unique per org |
| `GET/POST /products`, `GET /products/{id}` | `view` / `create` | SKU unique per org; `customAttributes` is a free-form JSONB bag for industry-specific fields (e.g. "vehicle VIN", "cuisine tag") without schema changes |
| `GET/POST /suppliers`, `GET /suppliers/{id}` | `view` / `create` | Supplier master data |
| `PATCH /products/{id}`, `/locations/{id}`, `/suppliers/{id}`, `/categories/{id}`, `/units/{id}` | `update` | Partial update — any field left `null` is unchanged. `isActive: false` deactivates (products/locations/suppliers only; nothing is ever hard-deleted) |

### Stock

| Endpoint | Permission | What it does |
|---|---|---|
| `GET /stock` | `view` | Every `(product, location)` balance for the org, paginated |
| `GET /stock/below-reorder-level` | `view` | The rows actually feeding the "stock below reorder level" exception rule (Section 2B/21) |
| `PATCH /stock/{productId}/{locationId}/reorder-level` | `update` | Sets the threshold that rule checks against — without this endpoint nothing could ever set a non-zero threshold |
| `POST /stock-in` | `stock_in` | Adds quantity at a location. Recomputes the product's weighted-average cost. Optionally creates/updates a `Batch` if the product is batch-tracked and a `batchNo` is given |
| `POST /stock-out` | `stock_out` | Removes quantity. `409 INSUFFICIENT_STOCK` if not enough on hand. Can optionally tag `activityId`/`employeeId` to attribute the consumption to a job/recipe. **Returns an array**, not a single object: a batch-tracked product draws down its batches earliest-expiry-first (FEFO, `BatchAllocationService`) and produces one ledger row — and one array element — per batch actually consumed |
| `POST /transfer` | `transfer` | Atomically decrements source, increments destination, in one DB transaction. Locks the two `(product, location)` rows in a canonical order independent of transfer direction (prevents a deadlock between two opposite-direction concurrent transfers of the same product/location pair). Writes two `InventoryTransaction` rows linked by a shared `reference_id` |
| `POST /adjustment` | `adjust` | Signed `deltaQty` correction (e.g. cycle count). If `|deltaQty|` exceeds the configured threshold (`app.inventory.large-adjustment-threshold`, default 100), also requires `inventory.approve` |
| `GET /products/{id}/locations/{id}/transactions` | `view` | Full transaction history for one product at one location, newest first |

All five mutating endpoints above **require an `Idempotency-Key` header** (see §9).

### Wastage

| Endpoint | Permission | What it does |
|---|---|---|
| `POST /wastage` | `stock_out` | Removes stock exactly like stock-out (same FEFO batch draw-down), but also writes a dedicated `Wastage` row (reason code, cost, optional evidence file reference) and checks a rolling 24h threshold, logging a warning if exceeded. Stays a single `Wastage` record even when the underlying ledger splits across batches — see §5's batch note |
| `GET /wastage` | `view` | Paginated wastage history |

### Purchasing

| Endpoint | Permission | What it does |
|---|---|---|
| `POST /purchase-orders` | `create` | Creates a PO with line items, status `SUBMITTED` |
| `GET /purchase-orders`, `GET /purchase-orders/{id}` | `view` | List / fetch, items included |
| `POST /purchase-orders/{id}/goods-receipts` | `stock_in` | Receives one or more line items against the PO: increments `Stock`, writes `InventoryTransaction(PURCHASE_RECEIPT)`, updates weighted-average cost, and flips PO status to `PARTIALLY_RECEIVED` or `RECEIVED` depending on whether every line is now fully received |
| `POST /purchase-orders/{id}/cancel` | `update` | Only valid from `DRAFT`/`SUBMITTED` — once anything's been received, cancelling the remainder needs its own return/close-out flow, deliberately not implemented as a half-measure here |
| `GET /purchase-orders/overdue` | `view` | The "PO delayed" exception rule (Section 2B/21) — POs still `SUBMITTED`/`PARTIALLY_RECEIVED` whose `expectedDeliveryDate` has passed. Logs a `WARN` when non-empty |
| `PATCH /purchase-orders/{id}/delay-reason` | `update` | Records why a delivery is late — free text, plus who set it and when |

**Why "overdue" and "below reorder level" are pull-based, not push-alerted:** both need to answer
"across every org, which rows are currently in an exceptional state" on a schedule, not in response
to a specific write — the same shape of problem `OutboxRelayScheduler` solves for outbox events. But
`OutboxRelayScheduler` gets away with a background thread having no per-request tenant context only
because `outbox_event` is deliberately excluded from Row-Level Security (§3's DB-role note) — it's
infrastructure, not real business data. `purchase_order` and `stock` are real tenant data, under RLS,
and Inventory Service has no list of organizations to loop over even if it wanted to bypass that
safely. So today both are exposed as authenticated, per-org, on-demand `GET` endpoints — an
authorized caller (or a frontend polling on a timer) pulls the current exception list within their
own tenant context, same as any other read. A genuine cross-org proactive push belongs in the
Phase-2 "exception-first dashboard" component the architecture doc describes (Section 2B), which
would need either its own privileged reporting connection or to be driven per-org from something
that already knows the org list (Auth Service).

### Activities (Job/Recipe cost anchor)

| Endpoint | Permission | What it does |
|---|---|---|
| `POST /activities` | `create` | Creates a Job or Recipe anchor, optionally scoped to a location |
| `GET /activities/{id}` | `view` | Fetch |
| `POST /activities/{id}/labor` | `stock_out` | Logs hours worked; fetches the employee's *current* labor rate from Employee Service and **snapshots** it — so if the employee's rate changes later, this job's historical cost doesn't drift |
| `GET /activities/{id}/cost` | `report` | Sums: material cost (Σ stock-out qty × unit_cost tagged to this activity) + labor cost (Σ hours × snapshotted rate) + wastage cost (Σ wastage tagged to this activity) = total cost. Plain aggregation — no AI involved anywhere |

### Health

| Endpoint | Auth | What it does |
|---|---|---|
| `GET /healthz` | none | Liveness — is the process alive |
| `GET /readyz` | none | Readiness — is it ready to accept traffic (DB reachable, etc.) |

**Two cross-cutting details that apply to every list endpoint above:** every `?size=` is clamped to
`app.pagination.max-page-size` (default 200) regardless of what's requested — `?size=999999` doesn't
load that many rows. And the full contract is browsable at `/swagger-ui.html` (`/v3/api-docs` for
the raw OpenAPI JSON) — springdoc generates it from the controllers/DTOs directly, so it can't drift
from this table the way hand-maintained docs can.

---

## 7. A concrete example: what actually happens on `POST /stock-in`

```mermaid
sequenceDiagram
    participant Client
    participant Filter as TenantFilter
    participant Aspect as PermissionAspect
    participant Ctrl as InventoryTransactionController
    participant Idem as IdempotencyService
    participant Svc as InventoryTransactionService
    participant Cost as CostingService
    participant DB as Postgres (inventory schema)
    participant Outbox as OutboxWriter

    Client->>Filter: POST /stock-in + headers + Idempotency-Key
    Filter->>Filter: parse X-Org-Id/X-User-Id -> TenantContext
    Filter->>Aspect: dispatch to controller method
    Aspect->>Aspect: ServiceStatusGuard.ensureEnabled(INVENTORY)
    Aspect->>Aspect: check "inventory.stock_in" in caller's permissions
    Aspect->>Ctrl: proceed
    Ctrl->>Idem: execute("stock-in", key, body, ...)
    Idem->>Idem: seen this (org, endpoint, key) before?
    alt key already used, same payload
        Idem-->>Ctrl: replay stored response
    else new key
        Idem->>Svc: run the actual stockIn(request) — same DB transaction
        Svc->>Svc: check location in caller's X-Location-Scope
        Svc->>DB: SELECT ... FOR UPDATE on Stock(product,location)
        Svc->>Cost: applyReceipt() -> new weighted-average cost_avg
        Svc->>DB: INSERT InventoryTransaction (before_qty, after_qty)
        Svc->>Outbox: append("InventoryStockReceived", payload) — same transaction
        Svc-->>Idem: result
        Idem->>DB: INSERT idempotency_key row — same transaction, commits together
    end
    Idem-->>Ctrl: response body
    Ctrl-->>Client: 201 Created
```

The important guarantee here: the stock update, the transaction row, the outbox event, and the
idempotency record all commit **in one database transaction**. If anything fails partway, all of it
rolls back — there's no way to end up with stock updated but no ledger row, or a ledger row with no
event published.

---

## 8. How events get to Kafka (and why not synchronously)

Publishing directly to Kafka inside the request thread would mean a slow/down Kafka makes every
stock movement fail — unacceptable. Instead:

1. Every mutation writes an `OutboxEvent` row in the **same transaction** as the business change
   (`OutboxWriter`).
2. A background scheduler (`OutboxRelayScheduler`, every 2 seconds by default) polls for `PENDING`
   rows across *all* organizations, publishes each to the `inventory.events` Kafka topic (keyed
   `organizationId:aggregateId` for per-entity ordering), and marks it `PUBLISHED`.
3. If Kafka is down, rows just stay `PENDING` and get retried on the next tick — no data loss, no
   request-time coupling to Kafka's availability.

```mermaid
flowchart LR
    A["Business write\n(Stock, InventoryTransaction, ...)"] -->|same DB transaction| B["outbox_event row\n(status = PENDING)"]
    B -->|poll every 2s| C["OutboxRelayScheduler"]
    C -->|publish| D[("Kafka topic:\ninventory.events")]
    D --> E["status = PUBLISHED"]
    C -.->|Kafka unreachable| F["stays PENDING, retried next tick"]
```

Events published today: `InventoryStockReceived`, `InventoryStockIssued`, `InventoryTransferred`,
`InventoryAdjusted`, `InventoryWastageRecorded`, `PurchaseOrderCreated`, `PurchaseOrderCancelled`. No
downstream consumer for these exists yet in your project (Audit Service, notification workers,
etc. — Phase 2), but the topic and envelope shape are ready for one.

An event isn't retried forever, though: after `app.kafka.outbox.max-attempts` failed publish
attempts (default 10 — a genuinely unpublishable event, not just "Kafka is briefly down"), the row
is marked `FAILED` and logged at `ERROR` instead of silently retrying every 2 seconds indefinitely.

---

## 9. Idempotency — why some endpoints require a header and others don't

Network retries are a fact of life (client timeout, gateway retry, mobile app losing connectivity
mid-request). For anything that changes stock, a blind retry must not double-apply. That's why
`stock-in`, `stock-out`, `transfer`, `adjustment`, and `wastage` **require** `Idempotency-Key`:

- First call with a given key: runs normally, stores `(org, endpoint, key) -> response` alongside
  the business write, same transaction.
- Same key, same request body again: returns the *original* stored response without re-running the
  business logic.
- Same key, *different* request body: rejected with `409 IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_PAYLOAD`
  — a sign the client reused a key incorrectly.

Read endpoints (`GET`) and endpoints whose natural key already prevents duplication (e.g. creating
a Purchase Order, where hitting Create twice legitimately creates two POs) don't require this
header.

---

## 10. The two external calls this service makes

```mermaid
flowchart LR
    Inv["Inventory Service"] -->|"GET /internal/v1/organizations/{orgId}/service-config\n(cached, TTL 30s)"| Auth["Auth Service\n(not built yet)"]
    Inv -->|"GET /internal/v1/employees/{id}\n(read-through, no cache)"| Emp["Employee Service\n(not built yet)"]
```

- **`ServiceStatusGuard` → Auth Service**: "is INVENTORY enabled for this org?" Cached in memory per
  org for 30 seconds (`service-config-cache-ttl-seconds`). Resolution order on a cache miss:
  1. Live call to Auth's `/internal` endpoint — used if it succeeds.
  2. Auth unreachable, but a cached value exists and is younger than `fail-open-grace-seconds`
     (default 300s) — use it anyway, with a `WARN` log. A bounded window: covers a real, brief Auth
     blip without trusting arbitrarily old data forever.
  3. Auth unreachable, no cache or the cache is older than the grace window — **fail closed**, deny
     the request. This is the important change from a naive "always fail open": an Auth outage no
     longer silently defeats every org's "disable this service" control by treating everything as
     permanently enabled.

  Because Auth Service doesn't exist yet in this repo, step 3 would 403 every request in local dev.
  `app.auth-service.dev-assume-enabled` (only set via the `local` Spring profile,
  `application-local.yml`) is the explicit, loudly-logged escape hatch for that — see
  `README-INVENTORY.md`'s "Running locally" section. It must never be set anywhere Auth Service is
  real.
- **`EmployeeServiceClient` → Employee Service**: "what's this employee's current labor rate?",
  called only when logging `ActivityLabor`. Falls back to `0` (with a warning) if unreachable.

Both are plain `RestClient` calls with a bearer token distinct from user tokens — internal
service-to-service auth, never exposed through a public route — and both have explicit connect/read
timeouts (2s/3s default, `connect-timeout-ms`/`read-timeout-ms`) so a hung dependency can't hold a
request thread open indefinitely. There's no circuit breaker yet (Resilience4j or similar is a
reasonable Phase 2 addition); today it's per-call timeout plus the fallback logic above.

---

## 11. Package map

```
com.company.inventory_service
├── tenant/        TenantContext (ThreadLocal), TenantFilter (header parsing, MDC)
├── security/       RequirePermission annotation, PermissionAspect, ServiceStatusGuard
├── client/         AuthServiceClient, EmployeeServiceClient (+ their response DTOs)
├── config/         SecurityConfig (disables default Spring Security login),
│                    TenantAwareDataSource + its BeanPostProcessor wiring, AppConfig
├── domain/         JPA entities (Product, Stock, InventoryTransaction, ...) + enums
├── repository/     Spring Data JPA interfaces — every query explicitly org-scoped
├── dto/            Request/response records per feature area (e.g. ProductDtos, WastageDtos)
├── service/        Business logic — StockService, InventoryTransactionService, CostingService,
│                    BatchAllocationService (FEFO), WastageService, PurchaseOrderService,
│                    ActivityService, + simple CRUD services
├── event/           EventEnvelope, OutboxWriter, OutboxRelayScheduler
├── idempotency/     IdempotencyService
├── exception/       ApiException, Exceptions (factory), ApiError, GlobalExceptionHandler
└── web/             @RestController classes — thin, delegate to service layer
```

Flow through the layers is always: **web → idempotency (if applicable) → service → repository**.
Controllers never touch a repository directly, and services never build HTTP responses.

---

## 12. Testing

- **Unit tests** (`./mvnw test` — fast, no Docker): `InventoryTransactionServiceTest` (weighted-
  average cost, insufficient-stock, batch-split stock-out, the adjustment-approval threshold, and —
  specifically — that `transfer` locks the two locations in the same canonical order no matter which
  way the transfer runs, the regression test for the deadlock fix documented in §6), `BatchAllocationServiceTest`
  (FEFO ordering, partial-batch draw-down, the "batches don't actually cover this much stock" failure
  case), `IdempotencyServiceTest` (first call runs the action, replay returns the stored response
  without rerunning it, a reused key with a different payload is rejected), `PurchaseOrderDtosTest`
  (the `overdue` computation: past-due `SUBMITTED`/`PARTIALLY_RECEIVED` is overdue; no
  `expectedDeliveryDate`, or already `RECEIVED`/`CANCELLED`, is never overdue regardless of date).
  These mock every repository/collaborator — no Spring context, no database, sub-second.
- **`TenantIsolationIT`** (`./mvnw test -Dtest=TenantIsolationIT` — needs Docker): a real
  `@SpringBootTest` against a Testcontainers Postgres. This is the specific test the architecture
  doc requires as a CI gate (Section 38): seed a product as Org A, confirm Org B gets `404
  TENANT_MISMATCH` (not `403`, not the data) reading it by id, confirm Org B's own list is empty —
  plus a companion check that a request missing tenant headers entirely is rejected before any
  business logic runs, and that a stock movement outside the caller's `X-Location-Scope` is
  rejected. Named `*IT`, not `*Test`, specifically so it's excluded from the default fast
  `./mvnw test` loop and must be run deliberately (or wired into `verify` via
  `maven-failsafe-plugin` if you want it enforced in CI automatically).

## 13. Known Phase-1 simplifications (deliberate, not bugs)

- **No Redis** — `ServiceStatusGuard`'s cache is a plain in-memory `ConcurrentHashMap` with a TTL.
  Fine for one instance; would need to move to Redis once this service is horizontally scaled to
  multiple pods (Section 18 of the architecture doc).
- **Weighted-average costing only** — no FIFO/LIFO cost valuation (batch *consumption* is FEFO as of
  this pass — §5 — but that's physical draw-down order, not a separate cost-valuation method; cost
  still comes from the product-level weighted average).
- **No circuit breaker** on the Auth/Employee Service calls — explicit timeouts are in place, but
  there's no half-open/backoff behavior beyond that plus `ServiceStatusGuard`'s own fail-open/closed
  logic. Resilience4j (or similar) is a reasonable Phase 2 addition.
- **Batches aren't location-scoped** — see §5's note. Correct for one location, not yet for multi-
  warehouse batch residency.
- **Auth/Employee Services don't exist yet** — every header this service trusts, and every internal
  HTTP call it makes, is built to the *contract* those services are expected to expose, not against
  a real running instance. `app.auth-service.dev-assume-enabled` (the `local` profile) is the
  explicit stand-in for "Auth Service isn't real yet" — see §10.
- **No custom business metrics** yet (stockout rate, wastage rate, outbox lag) beyond what actuator/
  Prometheus expose by default.

See `README-INVENTORY.md` for the full "what's implemented vs. deferred to Phase 2" list.
