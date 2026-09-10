# InventoryOps — Frontend Integration Guide

One place for a frontend team to see: what exists, what's new, how auth works, what every
endpoint needs, and what's deliberately not there yet. Pair this with
**`InventoryOps_Frontend_API_Collection.json`** (import into Postman) — every endpoint below has a
matching request there, pre-wired with auth and id-chaining.

---

## 1. Base URL

**`http://localhost:8080`** — the API Gateway. This is the *only* URL the frontend should ever
call. Never point at an individual service's own port (8081–8086) — those exist, but calling them
directly skips the gateway's identity resolution and header injection entirely.

## 2. What's running behind it

| Service | Owns | Status |
|---|---|---|
| Auth Service | Org/user identity, JWT, roles/permissions, per-org service enable/disable | ✅ built |
| Employee Service | Employee profiles, department/designation/status | ✅ built |
| Payroll Service | Salary structures, payroll periods/runs, payslips | ✅ built |
| **Payment Service** | Payment status, history, refunds (payments themselves are only ever created by Payroll on the backend) | ✅ built — **newly added to this collection** |
| Inventory Service | Products, stock, purchase orders, wastage, activities/cost | ✅ built |
| **Audit Service** | Read-only query over the immutable audit trail | ✅ built — **newly added to this collection** |

If a frontend screen exists for "who did what and when" (an admin/compliance view), that's the
Audit Service — folder 16 below.

## 3. Auth flow

```
POST /api/v1/auth/signup   → creates an org + first user (Owner role), all services enabled by default
POST /api/v1/auth/login    → { accessToken, refreshToken }
GET  /api/v1/me            → { userId, organizationId, email, roles }
GET  /api/v1/me/services   → { inventory, employeeManagement, payroll, payment, audit } — booleans, drives nav visibility
GET  /api/v1/me/permissions→ resolved permission codes — drives button/action visibility
POST /api/v1/auth/refresh  → rotates the token pair (old refreshToken is invalidated the moment this succeeds)
POST /api/v1/auth/logout   → revokes one refresh token
```

- Every other endpoint needs `Authorization: Bearer <accessToken>`.
- Access tokens are short-lived (15 min). On a `401`, call `/auth/refresh` with the stored
  refresh token and retry once; if that also fails, send the user back to login.
- **`/me/services` is advisory only** — it's for hiding nav items, not a security control. The
  real gate is: any call to a disabled service's endpoints returns `403 SERVICE_DISABLED`. Handle
  that response code generically (redirect out of the module, refetch `/me/services`) rather than
  assuming a green light from the nav means every call underneath it will succeed.

## 4. Roles & what they can see

| Role | Can do |
|---|---|
| Owner / Company Admin | Everything, including enabling/disabling services and admin actions |
| Inventory Manager | Full inventory.* |
| Warehouse Staff | Stock in/out/transfer only — not create/adjust/approve |
| HR Manager | Full employee.* |
| Finance Payroll Manager | Full payroll.*, plus payment.view/payment.approve |
| Employee (self-service) | payroll.view only (own payslip) |

Drive UI from `GET /api/v1/me/permissions`, not from the role name — permission codes are the
actual contract (e.g. gate a "Refund" button on `payment.refund`, not on "is this user Finance").

## 5. Error shape (every endpoint, every service)

```json
{ "error": { "code": "SERVICE_DISABLED", "message": "...", "requestId": "..." } }
```

| Code | HTTP | Meaning |
|---|---|---|
| `UNAUTHORIZED` | 401 | Missing/invalid/expired token — try refresh, else re-login |
| `FORBIDDEN_PERMISSION` | 403 | User lacks the permission — hide the action next time, don't retry |
| `SERVICE_DISABLED` | 403 | The org has this service turned off — redirect out, refetch `/me/services` |
| `VALIDATION_ERROR` | 422 | Bad input — show field errors |
| `CONFLICT` | 409 | e.g. duplicate SKU, insufficient stock |
| `IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_PAYLOAD` | 409 | Same `Idempotency-Key` header sent with a different body — a client bug, not a user-facing case normally |
| `NOT_FOUND` | 404 | Also returned (not 403) for another org's resource, deliberately, to avoid confirming it exists |

## 6. Endpoint reference by folder

Folder numbers match the Postman collection exactly.

**0. Auth** — see Section 3.

**1. Employees** — `GET/POST /api/v1/employees`, `GET/PATCH/DELETE /api/v1/employees/{id}`,
`GET /api/v1/employees/department/{dept}`, `GET /api/v1/employees/status/{status}`.

**2. Payroll - Salary Structures** — `POST /api/v1/salary-structures`,
`GET /api/v1/salary-structures/employee/{employeeId}`.

**3. Payroll - Individual Payslip** — `POST /api/v1/payroll/employees/{id}/generate`,
`GET /api/v1/payroll/employees/{id}/payslips[/{payslipId}][/html]`.

**4. Payroll - Batch Period Workflow** — create period → calculate → get → approve → process, in
that order; `process` is what actually triggers real bank payouts via Payment Service internally.

**5. Payment** *(new)* — read-only from the frontend's perspective:
- `GET /api/v1/payments/{paymentIntentId}` — status + transactions + refunds
- `GET /api/v1/payments/history?page=&size=` — paginated, org-scoped automatically
- `GET /api/v1/payments/batches/{batchId}` — a salary batch's per-employee results
- `POST /api/v1/payments/{paymentIntentId}/refund` — `{ amount, reason }`
- `GET /api/v1/payments/refunds/{refundId}`

There is **no "create payment" request** in this folder on purpose — a payment is always the
result of Payroll processing a period (folder 4's last step), never something a frontend screen
creates directly.

**6–15. Inventory** — categories, units, locations, products, suppliers, stock, stock movements
(stock-in/out/transfer/adjustment), wastage, purchase orders (incl. goods receipt, delay reason,
cancel), activities & cost roll-up. Mutating stock-movement endpoints (`stock-in`, `stock-out`,
`transfer`, `adjustment`, `wastage`) require an `Idempotency-Key` header — generate a fresh UUID
per user action and resend the *same* one on retry, never a new one, or a retried request will be
treated as a second, different action.

**16. Audit** *(new)* — `GET /api/v1/audit/events` — paginated, filterable by `action`,
`resourceType`, `resourceId`, `userId`, `occurredFrom`/`occurredTo`. Gated by `audit.view`
(Owner/Company Admin have it by default; no one else does unless explicitly granted). Build an
admin-only "Activity Log" screen against this if the product needs one — every service enable/
disable, and (best-effort) every domain event across the platform, shows up here.

## 7. Known gaps the frontend should design around

- **No custom-role creation UI backing yet.** Roles are the 7 fixed ones in Section 4; the schema
  supports per-org custom roles but there's no API to create one.
- **No location-scope enforcement surfaced yet** — a user scoped to one warehouse isn't actually
  restricted to it end-to-end yet; don't build UI that promises per-location data isolation.
- **`/me/services` polling:** the doc's recommended pattern is fetch-on-login + refetch-on-focus +
  a ~5 min periodic refresh, with the real enforcement always being the `403 SERVICE_DISABLED`
  response on the actual call — build the 403 handler first, treat the poll as a nice-to-have.
- **No WebSocket/real-time layer** — everything here is request/response; if a screen needs
  "live" updates, that's manual polling for now.
