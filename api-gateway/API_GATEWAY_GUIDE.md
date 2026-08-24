# API Gateway — Guide

Implements architecture doc Section 10 (API Gateway): single public entry point, request routing
to the four business/platform services, centralized JWT-backed identity resolution, CORS, and a
common error shape — instead of clients (and services) calling each of Auth/Employee/Payroll/
Inventory directly.

Runs on **port 8080**, registers with Eureka (`http://localhost:8761`), owns no database of its
own. Built on Spring Cloud Gateway (WebFlux/reactive — the only non-Servlet service in this repo;
Gateway has no MVC/servlet variant).

---

## 1. What it does

For **every** incoming request:

1. Strips any client-supplied `X-Org-Id`, `X-User-Id`, `X-Permissions`, `X-Roles`,
   `X-Location-Scope` headers. These are trust-bearing headers a downstream service (inventory-
   service's `TenantFilter`, in particular) reads without re-verifying — before this service
   existed, a caller could set them directly. Stripping happens unconditionally, on public and
   protected routes alike.
2. Assigns (or propagates, if already present) `X-Request-Id` / `X-Correlation-Id` for tracing
   across the whole call chain, and echoes them back on the response.
3. Routes the request to the matching downstream service by path prefix (see the table below),
   using Eureka service discovery + client-side load balancing (`lb://<service-name>`).

For **protected** routes specifically (everything except `/api/v1/auth/**` and the gateway's own
`/actuator/**`), it additionally:

4. Requires an `Authorization: Bearer <jwt>` header — missing or malformed is an immediate `401`,
   never proxied.
5. Calls Auth Service's `GET /api/v1/me/context` with that same bearer token to resolve
   `userId`/`organizationId`/`roles`/`permissions`. This is the **only** place token validity is
   actually checked (signature, expiry, `token_version` revocation, account status) — the gateway
   itself never parses or verifies the JWT; Auth Service remains the single source of truth.
6. On success, injects the resolved `X-Org-Id`, `X-User-Id`, `X-Permissions` (comma-joined),
   `X-Roles` (comma-joined) headers and forwards the request.
7. On failure (invalid/expired token, or Auth Service unreachable/erroring), returns an error and
   never proxies to the downstream service — **fails closed**, matching inventory-service's own
   `ServiceStatusGuard` posture for the same kind of dependency.

## 2. Route table

| Path prefix | Routed to | Public? |
|---|---|---|
| `/api/v1/auth/**` | Auth Service (`:8084`) | Yes — signup/login/refresh/logout |
| `/api/v1/me/**` | Auth Service | No — Auth Service's own `AuthenticationFilter` re-validates too |
| `/api/v1/admin/**` | Auth Service | No |
| `/api/v1/employees/**` | Employee Service (`:8081`) | No |
| `/api/v1/payroll/**`, `/api/v1/salary-structures/**` | Payroll Service (`:8082`) | No |
| `/api/v1/inventory/**` | Inventory Service (`:8083`) | No |

`/internal/v1/**` routes are **not** in this table on purpose — those are service-to-service calls
authenticated by a shared internal-service-token (e.g. Inventory Service calling Auth Service's
service-config endpoint, or Payroll calling Employee's internal endpoint) and are always called
directly, never through the gateway, exactly as before this service existed.

## 3. Error shape

Same `{"error":{"code","message","requestId"}}` shape every other service in this repo uses
(architecture doc §33):

```json
{ "error": { "code": "UNAUTHORIZED", "message": "Missing or malformed Authorization header", "requestId": "..." } }
```

| Code | Status | When |
|---|---|---|
| `UNAUTHORIZED` | 401 | Missing/malformed `Authorization` header, or Auth Service says the token is invalid/expired |
| `AUTH_SERVICE_ERROR` | 502 | Auth Service reachable but returned an unexpected error |
| `AUTH_SERVICE_UNAVAILABLE` | 503 | Auth Service unreachable or timed out — fail closed |
| `NOT_FOUND` | 404 | No route matches the request path |
| `REQUEST_ERROR` | 503 | Route matched but no healthy Eureka instance was found for the target service |
| `INTERNAL_ERROR` | 500 | Anything unexpected |

## 4. Why one extra network hop (`/me/context`) instead of gateway-side JWT verification

The gateway could parse and verify the JWT itself (same HS256 secret as Auth Service) and skip the
call entirely. Deliberately not done that way:

- Auth Service checks `token_version` against the DB on every request — that's what makes a
  password change or "log out everywhere" invalidate existing access tokens immediately (§8).
  Gateway-side-only verification would miss that unless it also queried the DB, which just moves
  the same coupling.
- Permissions are intentionally **not** embedded in the JWT (§39's explicit anti-pattern) — they're
  resolved fresh from `role`/`permission`/`role_permission` on every request. The gateway would
  need to query that data itself either way.
- Keeping JWT parsing/verification in exactly one service means the signing secret only needs to
  live in one place, and any future move to asymmetric JWKS (§8's actual spec, not yet built —
  see Auth Service's own documented simplification) only touches Auth Service, not the gateway too.

Documented trade-off: one extra HTTP round trip per protected request. For an MVP on a handful of
services this is a reasonable trade; a later optimization (short-lived in-gateway cache of
`/me/context` results, keyed by token, bounded by the access token's own 15-minute TTL) is a
contained change if it turns out to matter.

## 5. Known gaps / deliberate simplifications

- **No rate limiting.** Spring Cloud Gateway's built-in `RequestRateLimiter` needs Redis, which
  isn't part of this stack yet — out of scope for this pass.
- **No TLS termination.** Everything in this repo runs over plain HTTP on localhost; the gateway is
  consistent with that, not ahead of it.
- **Direct access to :8081–:8084 still works.** The gateway is where clients are *supposed* to
  enter, but nothing currently prevents calling a business service's port directly and bypassing it
  — that requires network-level isolation (firewall rules / not exposing those ports outside a
  private network), a deployment concern outside any single service's code.
- **No response caching / retries / circuit breaker.** Spring Cloud Gateway supports all three;
  none are configured here — a downstream outage today surfaces as a normal error response, not a
  cached fallback.
- **`X-Location-Scope` is never set.** Auth Service doesn't expose a user's location-scope
  assignments through any endpoint yet (see its own guide, §1's `UserLocationScope` row), so the
  gateway has nothing to inject here. inventory-service's `TenantFilter` already treats an absent
  header as "no location restriction" — correct for every role that has full-org access, silently
  too-permissive for the one scoped-to-one-location case the architecture doc describes (§9's
  "Rahul scoped to Warehouse A"). Closing this needs an Auth Service change first.
