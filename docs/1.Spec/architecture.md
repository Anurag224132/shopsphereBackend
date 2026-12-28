# ShopSphere — Architecture

| | |
|---|---|
| **Status** | Draft v0.3 — living document |
| **Last updated** | 2026-12-23 |
| **Depends on** | `prd.md` (what) · `design.md` (data/API detail) · `rules.md` (constraints) |

> **Legend:** ✅ = stated in the source document. 🔶 = **Proposed** by this document; confirm before relying on it. 🆕 **[Later-stage decision — 2026-12-23]** = decision taken at a later stage (from `ShopSphere_Updated_Documentation`). The source says the final approach for concurrency, caching and eventing is "selected during design based on trade-offs". Where a choice is made here, it is a *leading candidate* recorded in `memory.md`.

> **🆕 Later-Stage Decisions Banner (2026-12-23):** ShopSphere remains a **modular monolith** (auth, user/profile, email delivery, and media storage are separate modules/adapters, **not** separate microservices). Later-stage additions: **(1)** link-based email verification via **Brevo** adapter (POST-consumed, hash stored, login gated), **(2)** separate **JWT access + hashed/rotated/revocable refresh-token sessions** (prefer `Secure`/`HttpOnly` cookie for browser refresh), and **(3)** **Cloudinary** adapter for customer profile pictures. This documents the agreed plan — not a claim that code/migrations are already implemented.

---

## 1. Architectural Vision

ShopSphere starts as a **modular monolith** ✅ ("modular backend application"). The goal is strong module boundaries first, so that selected modules can later be extracted into services **after their domain boundaries are understood** ✅.

Principles ✅
1. **Backend is the source of truth** for price, total, role, inventory and order status.
2. **Business rules before database design.**
3. **Technology must solve a problem** (Problem → Options → Trade-offs → Choice → Implementation).
4. **Critical operations** (inventory reservation, order creation, payment) get stronger consistency and failure handling than reads.
5. **Design evolves.** When tests reveal a problem: analyze → improve design → update docs → implement → test.

## 2. Technology Stack

The source mentions PostgreSQL, JWT, Redis, Kafka, Docker, CI/CD, cloud, observability, and "Java packages". The rest is 🔶 assumed.

| Concern | Choice | Introduced | Status | Why |
|---|---|---|---|---|
| Language / runtime | Java 21 (LTS) | Phase 0 | 🔶 | Source refers to Java packages |
| Framework | Spring Boot `4.2.1` | Phase 0 | ✅ *(updated 2026-12-23 from 3.x)* | Actual project parent version; uses modular starters (e.g. `spring-boot-starter-webmvc`, `spring-boot-starter-flyway`) |
| Security | Spring Security + JWT | Phase 2 | ✅ JWT | JWT-based authentication is a stated requirement |
| Persistence | Spring Data JPA (Hibernate) + jOOQ/JdbcTemplate for hot SQL | Phase 1 | 🔶 | JPA for CRUD; explicit SQL for atomic inventory updates |
| Database | PostgreSQL (`18.6` local) | Phase 0 | ✅ | Durable transactional data, constraints, partial indexes |
| Migrations | Flyway (`spring-boot-starter-flyway` + `flyway-database-postgresql`) | Phase 0 | ✅ *(updated 2026-12-23)* | Versioned, repeatable schema changes (Spring Boot 4 requires the starter for auto-config) |
| Build | Maven Wrapper (`3.9.16`) | Phase 0 | ✅ *(updated 2026-12-23)* | Pinned from `3.10.2` for IntelliJ `2026.2` compatibility |
| Local env loading | `dotenv-java` (`3.0.0`) | Phase 0 | ✅ *(added 2026-12-23)* | Loads `.env` from `.` or `shopsphere/` before Spring startup |
| API docs | springdoc OpenAPI | Phase 0 | 🔶 | Keeps `design.md` and code aligned |
| Testing | JUnit 5, Mockito, Testcontainers (PostgreSQL) | Phase 0 | 🔶 | Real-DB concurrency tests are essential |
| Cache / rate limit | Redis | Phase 11 | ✅ (when justified) | Only after measurement shows a benefit |
| Messaging | Kafka | Phase 12 | ✅ (when justified) | Async workflows, notifications |
| Containers | Docker, Docker Compose | Phase 0 (DB) / 13 (app) | ✅ | Repeatable dev environment |
| CI/CD | GitHub Actions (or equivalent) | Phase 13 | ✅ / 🔶 tool | Automated test + delivery |
| Cloud | Provider TBD | Phase 14 | ✅ / 🔶 provider | Deploy and operate |
| Observability | Micrometer, Prometheus, Grafana, OpenTelemetry, structured logs | Phase 15 | ✅ / 🔶 tools | Operate and analyze the system |
| Transactional Email | Brevo Transactional Email API | Phase 2 | 🆕 **[Later-stage decision — 2026-12-23]** | Link-based email verification delivery |
| Media Storage | Cloudinary | Phase 2 | 🆕 **[Later-stage decision — 2026-12-23]** | Customer profile picture storage (URL + public ID in DB) |

## 3. High-Level View (initial)

```
                    ┌──────────────────────────┐
   Clients  ───────▶│  REST API  (/api/v1/...)  │
 (Customer/Admin/   │  Security filter (JWT)    │
  Inventory Mgr)    │  Validation · Error model │
                    └────────────┬─────────────┘
                                 │
        ┌──────────┬─────────────┼─────────────┬───────────┐
        ▼          ▼             ▼             ▼           ▼
   ┌────────┐ ┌─────────┐  ┌──────────┐  ┌─────────┐ ┌──────────┐
   │  Auth  │ │ Catalog │  │   Cart   │  │  Order  │ │ Inventory│
   │ + User │ │+Category│  │          │  │         │ │          │
   └────────┘ └─────────┘  └──────────┘  └────┬────┘ └────┬─────┘
                                              │           │
                                         ┌────▼────┐      │
                                         │ Payment │      │
                                         └────┬────┘      │
        ┌─────────────┐  ┌──────────┐         │           │
        │Notification │  │  Audit   │◀────────┴───────────┘
        └─────────────┘  └──────────┘
                                 │
                                 ▼
                          ┌─────────────┐
                          │ PostgreSQL  │   (Redis, Kafka added later)
                          └─────────────┘
```

Later evolution (Phases 11–12):

```
Clients ─▶ API ─▶ Modules ─▶ PostgreSQL
                    │   ▲
                    │   └── Redis (cache-aside, rate limit)
                    └── Outbox ─▶ Kafka ─▶ Notification / other consumers
```

## 4. Modules (business domains ✅)

The source lists 11 business domains. Each becomes a top-level package.

| Module | Responsibility | Owns tables | Depends on |
|---|---|---|---|
| **auth** | Registration, login, JWT access/refresh issue/validate/rotate, logout & logout-all, link-based email verification token lifecycle, account-state checks 🆕 *(updated 2026-12-23 / 2026-12-24)* | `email_verification_tokens`, `user_session` (uses users) | user, email adapter |
| **user** | Profile, addresses, profile-picture upload/delete coordination, admin user management 🆕 *(updated 2026-12-23)* | `users`, `address` | cloudinary adapter |
| **email delivery adapter** 🆕 | Brevo Transactional Email API wrapper; does **not** own token lifecycle or account state; surfaces delivery errors explicitly | — | — |
| **cloudinary adapter** 🆕 | Uploads/deletes image assets via env credentials; retains public IDs for replace/delete | — | — |
| **catalog** | Products, search/filter/sort, product–category links | `products`, `product_category` | category |
| **category** | Category CRUD | `category` | — |
| **inventory** | Stock levels; reserve / release / commit; adjustments | `inventory` | catalog (id only) |
| **cart** | Active cart and items | `cart`, `cart_item` | catalog, user |
| **order** | Order lifecycle, state machine, cancellation, shipping status | `orders`, `order_item` | cart, catalog, inventory, payment, user |
| **payment** | Payment attempts, gateway adapter, recovery | `payment` | order |
| **returns** | Return requests, inspection, refund initiation | `return_request` | order, payment |
| **notification** | Create/send notifications | `notification` | user |
| **audit** | Append-only action log | `audit_log` | user |
| **admin** | Admin-facing endpoints that orchestrate other modules (thin) | — | many |

**Boundary rule:** a module accesses another module's data **only through that module's public service interface**, never its repository or tables. This is what makes later extraction possible.

## 5. Layering and Package Structure ✅

```
com.anurag.shopsphere
├── ShopsphereApplication
├── client/            # external API adapters (e.g. BrevoClient; later Cloudinary, payment gateway)
├── config/            # configuration & typed @ConfigurationProperties (JpaAuditing, Brevo, Security)
├── controller/        # REST controllers (added as Phase 2+ endpoints are built)
├── dto/               # immutable request/response DTOs (Java records)
├── entity/            # JPA entities + BaseEntity
├── enums/             # domain enums & ErrorCode
├── exceptions/        # BusinessException, EmailSendingException, GlobalExceptionHandler
├── repository/        # Spring Data JPA repositories
├── service/           # service interfaces (public module contracts)
│   └── impl/          # service implementations + transaction boundaries
└── utils/             # cross-cutting helpers (ApiResponse, ApiError, ErrorDetail, TraceIdUtil)
```

Dependency direction: `controller → service → repository/entity`, with external HTTP calls isolated in `client/` (called from `service/impl/`). Controllers contain no business logic. Entities are never returned from controllers. Transactions start at the service layer. *(Switched from feature-based to layer-based layout — see `memory.md` D-049.)*

## 6. Cross-Cutting Concerns

| Concern | Approach |
|---|---|
| **AuthN/AuthZ** | Stateless JWT filter; roles `CUSTOMER`, `ADMIN`, `INVENTORY_MANAGER`; method-level checks plus ownership checks in services |
| **Validation** | Bean Validation at the API edge; business validation in services; DB constraints as the final guard |
| **API responses & error handling** | Success (`200`/`201`) uses `ApiResponse<T>` (`data`, `message`, `traceId`, `timestamp`; `204` stays empty); errors use one global exception handler returning RFC 7807-style `ApiError` (`application/problem+json`) with stable uppercase codes and no stack traces or internals leaked |
| **Audit** | Service-level audit calls for important actions (product change, stock adjustment, cancellation, admin actions, refunds) |
| **Logging** | Structured JSON, correlation/request ID on every log line, never log passwords, tokens, card data, or full PII |
| **Config & secrets** | Environment-based config; secrets from env/secret manager; nothing sensitive in Git. 🆕 **[Later-stage decision — 2026-12-23]** Also store **Brevo** API key + verified sender config, **Cloudinary** cloud name/API key/secret, **JWT** signing key/private key, frontend verification base URL, token lifetimes, and upload limits in env/secret manager; never log raw verification/refresh tokens, passwords, or provider credentials |
| **Time & money** | UTC timestamps; money as `NUMERIC(12,2)` / `BigDecimal`, never floating point |
| **IDs** | UUID primary keys ✅ |

## 7. Critical Flows

### 7.1 Checkout (order + reservation)

Follows the source policy: **create order → reserve inventory → payment**.

```
POST /api/v1/orders   (Idempotency-Key: K)
   │
   ├─ 0. Idempotency check on (userId, K)
   │      seen & finished → return stored response
   │      seen & in progress → 409 / return current state
   │
   ├─ TX-1  Validate cart (non-empty, owned by caller, products ACTIVE)
   │        Load authoritative price from DB (ignore client price)
   │        Insert order (CREATED) + order_items (unitPrice snapshot)
   │        + shipping address snapshot; total = Σ items      ── COMMIT
   │
   ├─ TX-2  Reserve inventory for all items (atomic, all-or-nothing)
   │          success → order PAYMENT_PENDING, cart → CHECKED_OUT ── COMMIT
   │          fail    → (TX-3) order CANCELLED (reason: OUT_OF_STOCK)
   │
   └─ Return order + status
```

Why separate transactions: a crash between TX-1 and TX-2 leaves an order in `CREATED`, which a recovery sweeper can detect and finish or cancel. Nothing is lost silently.

### 7.2 Payment and recovery

```
POST /api/v1/payments  {orderId, method}   (Idempotency-Key: K)
   │
   ├─ Check order: owned by caller, status PAYMENT_PENDING, no SUCCESS payment
   ├─ TX-A  Insert payment attempt: status INITIATED, attemptNumber = n+1,
   │        idempotencyKey = K                                 ── COMMIT
   ├─ Mark PROCESSING, call gateway (timeout-bounded)
   ├─ Result:
   │    SUCCESS → TX-B: payment SUCCESS + order CONFIRMED
   │              + inventory reserved→sold + audit + notification/outbox
   │    FAILED / TIMEOUT → payment FAILED/TIMEOUT; order stays PAYMENT_PENDING
   │              (customer may retry; see §7.5 for abandonment)
   └─ Return payment status
```

**Crash after gateway success but before TX-B:** the payment row is still `INITIATED/PROCESSING`. Two independent safety nets recover it:

1. **Webhook (push) 🔶** — `POST /webhooks/payments/{provider}` receives the gateway's callback, verifies the HMAC signature, deduplicates on the provider event id, and runs the same idempotent TX-B.
2. **Reconciliation job (pull)** — re-queries the gateway by `transactionReference` for stuck attempts (§11).

Either path alone fixes the order; both together mean the order is fixed quickly *and* is still fixed if the webhook never arrives. Because TX-B is idempotent, running it twice is safe.

### 7.3 Cancellation

```
Customer/Admin cancels
   → check eligibility (customer: CREATED | PAYMENT_PENDING | CONFIRMED; admin: also SHIPPED)
   → TX: order CANCELLED
         + release inventory (reserved→available, or sold→available if CONFIRMED)
         + if a SUCCESS payment exists → start refund
         + audit + notification
```

### 7.4 Return and refund

```
DELIVERED → customer requests return (within return window) → eligibility check
   → ReturnRequest REQUESTED → inspection → APPROVED | REJECTED
   → APPROVED → refund initiated → REFUND_INITIATED notification
   → REJECTED → closed, no refund
```

### 7.5 Reservation expiry and payment abandonment 🔶

The source says a payment timeout means the customer tries again with a new attempt. It does not say how long stock stays reserved. Proposed: each order in `PAYMENT_PENDING` has a `reservationExpiresAt` (default 15 minutes, configurable). A scheduled job cancels expired orders that have no successful payment and releases their stock. This prevents stock being held forever by abandoned checkouts. See `memory.md` OQ-01.

### 7.6 🆕 Email Verification Flow *(Later-stage decision — 2026-12-23)*

```
1. Client submits registration → backend validates input & creates user (email_verified = false)
2. Backend generates high-entropy random token; persists cryptographic hash + expiry + created_at
3. Backend calls Brevo adapter to send email containing frontend verification URL + raw token
4. User opens frontend page (GET must NOT consume the token — scanner/prefetch safe)
5. Frontend submits token to backend via POST /api/v1/auth/verify-email
6. Backend hashes submitted token, verifies record exists / unused / unexpired → marks email_verified = true & consumes token
7. Login is allowed only after successful verification
```

- Email delivery is an **external side effect** and cannot be made atomic with the DB transaction. Handle delivery failures explicitly; never report failed delivery as success.
- Resend issues a fresh token and invalidates/supersedes earlier active tokens according to the chosen implementation.

### 7.7 🆕 JWT Access & Refresh Session Flow *(Later-stage decision — 2026-12-23)*

```
1. User submits credentials → backend checks password, account status, AND email_verified
2. Backend issues short-lived access JWT + longer-lived refresh token
3. Backend stores ONLY the refresh-token hash + session metadata (`device_info`, `ip_address`) + expiry in `user_session`
4. Client sends access token on protected API calls
5. On access expiry → client calls POST /api/v1/auth/refresh
6. Backend validates refresh-token hash + session state → revokes/consumes old token → issues new pair (rotation)
7. Logout revokes current refresh session; logout-all revokes all active sessions for the user
```

- For browser clients, prefer refresh tokens in a **`Secure`, `HttpOnly`, appropriately scoped `SameSite` cookie** (never `localStorage`). Design CSRF protection, CORS allowlists, cookie domain, and HTTPS deployment together. Access-token transport should match the frontend threat model.

### 7.8 🆕 Profile-Picture Flow *(Later-stage decision — 2026-12-23)*

```
1. Authenticated user uploads image to self-profile endpoint
2. Backend checks authorization, allowed media type, and max size
3. Backend uploads image to Cloudinary
4. Backend persists returned secure URL + public ID on users
5. On replacement: delete previous Cloudinary asset AFTER new upload & DB update succeed;
   run compensating cleanup if DB persistence fails after upload
6. On deletion: delete Cloudinary asset & clear DB references with explicit partial-failure handling
```

- Never trust a client-supplied public ID for arbitrary deletion; always derive it from the authenticated user's stored profile data.

## 8. Concurrency Strategy (Problem 2.1 & 2.5)

The source requires evaluating four approaches. Comparison for the "last item" problem:

| Approach | How it works | Pros | Cons | Fit |
|---|---|---|---|---|
| **Atomic conditional UPDATE** | `UPDATE … SET available = available - q WHERE product_id = ? AND available >= q`; check rows affected | Simple, fast, no explicit lock held across app logic, impossible to go negative | Needs SQL discipline; multi-item needs ordered updates | ★ Best for this case |
| Pessimistic lock (`SELECT … FOR UPDATE`) | Lock the inventory row, check, update | Very clear semantics | Holds locks, more contention, deadlock risk | Good fallback |
| Optimistic lock (`version` column) | Update only if version unchanged; retry on conflict | No locks on read | Heavy retries under a hot row (flash sale) | Weak for hot items |
| Higher isolation (SERIALIZABLE) | DB detects anomalies | Strongest | Retry logic everywhere, lower throughput | Overkill here |

**Leading candidate 🔶: atomic conditional UPDATE**, with `CHECK (quantity_available >= 0)` as a safety net. The database is the last line of defense, so even a buggy service cannot drive stock negative.

Multi-item orders: reserve items **in a fixed order (by productId)** inside one transaction to avoid deadlocks; if any item fails, the whole transaction rolls back (all-or-nothing).

**Inventory model (3 counters ✅):**

| Event | available | reserved | sold |
|---|---|---|---|
| Reserve | −q | +q | — |
| Release (cancel/expire before payment) | +q | −q | — |
| Commit (payment success) | — | −q | +q |
| Cancel after CONFIRMED, before ship | +q | — | −q |
| Manual add stock | +q | — | — |

Invariant: none of the three is ever negative. Detail in `design.md` §9.

## 9. Idempotency Design (Problem 2.6)

- Clients send `Idempotency-Key: <uuid>` on `POST /orders` and `POST /payments`. 🔶 The source stores `idempotencyKey` on `Payment` only; checkout also needs one.
- Store keys with the request fingerprint and stored response, with a **unique constraint** on `(scope, userId, key)`.
- Flow: insert key first → if the unique constraint fires, a request with this key already exists → return the stored result (or "in progress"). A same key with a **different** request body → `422`.
- The unique constraint, not application code, is the arbiter of concurrent duplicates.
- Payments additionally have `UNIQUE (orderId, attemptNumber)` ✅ and `UNIQUE (idempotencyKey)`.
- 🔶 One successful payment per order enforced by a partial unique index (`UNIQUE (order_id) WHERE status = 'SUCCESS'`). This is the hard guarantee for BR-PAY-2.
- Keys expire (e.g. 24–48 h) and are cleaned by a scheduled job.

## 10. Pricing (Problem 2.4)

- The client never sends a price that the server uses.
- Price is read from the DB **inside the checkout transaction (TX-1)** and copied to `order_item.unit_price`. That snapshot is the price the customer pays, even if the catalog price changes a second later.
- Cart displays current prices for information only. If the price at checkout differs from what the cart showed, the response includes a price-changed notice 🔶 (open question OQ-06).

## 11. Failure Recovery and Reconciliation

Scheduled jobs (start as Spring `@Scheduled` with DB row-level locking `FOR UPDATE SKIP LOCKED`; move to a proper scheduler if the app runs on multiple instances):

| Job | Finds | Action |
|---|---|---|
| Stuck `CREATED` orders | older than N min with no reservation result | Retry reservation, or cancel |
| Stuck payments | `INITIATED`/`PROCESSING` older than N min | Query gateway by `transactionReference`; finalize |
| Expired reservations | `PAYMENT_PENDING` past `reservationExpiresAt`, no SUCCESS payment | Cancel order, release stock |
| Idempotency key cleanup | expired keys | Delete |
| Unprocessed webhook events 🔶 | rows in `webhook_event` with `processed_at IS NULL` | Re-process idempotently |
| Failed refunds 🔶 | refunds stuck in `FAILED`/`INITIATED` | Retry with backoff; alert after N |
| Consistency audit | any drift | Report if `available + reserved + sold` disagree with expected (diagnostic) |

## 12. Caching Design — Redis (Problem 2.3)

Introduced in Phase 11, **only after** measuring DB load on product reads.

| Topic | Decision 🔶 |
|---|---|
| Pattern | **Cache-aside**: read cache → on miss read DB → populate |
| What to cache | Product details and listing pages (stable, read-heavy) |
| **Never cache** | Inventory used for purchase decisions, order/payment state, prices used in checkout |
| TTL | 5–10 min with random jitter to avoid synchronized expiry |
| Invalidation | On admin product/category update, evict the key (write-through invalidate) |
| Stale data | Acceptable for browsing; the checkout always re-reads from DB |
| Cache stampede | Per-key lock / single-flight on miss; jitter; optionally cache a short-lived "null" for missing ids |
| Redis failure | **Fail open**: on Redis error, go straight to the DB (with a short circuit breaker); log and alert |
| Rate limiting | Login, register, payment, checkout via Redis token bucket / fixed window |

## 13. Asynchronous Events — Kafka (Phase 12)

Introduced when a workflow genuinely benefits from decoupling (notifications first).

- **Transactional outbox** 🔶: write the event to an `outbox` table in the **same transaction** as the state change; a relay publishes to Kafka. This avoids the "DB committed but event lost" (dual-write) problem.
- Events: `OrderConfirmed`, `OrderCancelled`, `PaymentSucceeded`, `PaymentFailed`, `OrderShipped`, `OrderDelivered`, `RefundInitiated`. These match the notification types ✅.
- Consumers must be **idempotent** (at-least-once delivery). Failed messages go to a dead-letter topic after N retries.
- Partition key: `orderId` (keeps per-order ordering).
- Order/payment/inventory state changes remain **synchronous and transactional**. Kafka is for reactions, not for the core consistency path.

## 14. Security Architecture (Problem 2.7)

| Area | Design |
|---|---|
| Authentication | Email + password (with `email_verified = true` required) → short-lived JWT access token + longer-lived hashed, rotated, revocable refresh token 🆕 **[Later-stage decision — 2026-12-23]** (OQ-04 resolved; browser refresh prefers `Secure` `HttpOnly` `SameSite` cookie with CSRF/CORS/HTTPS) |
| Passwords | BCrypt or Argon2 with per-user salt; never logged or returned |
| Authorization | RBAC via roles in the token; **ownership checks** on every customer resource (cart, order, address, return) |
| Least privilege | Inventory manager has stock endpoints only; admin has admin endpoints; customers have neither |
| Object-level access | Accessing another user's resource returns 404 (preferred, avoids leaking existence) or 403 |
| Input validation | All request bodies/params validated; reject unknown/oversized input |
| Mass assignment | DTOs only; clients cannot set `role`, `status`, `price`, `total` |
| Transport | HTTPS in every deployed environment |
| Secrets | Env/secret manager; rotated; not in Git or logs |
| Rate limiting | Login/register/payment/checkout (Redis, Phase 11; in-memory limiter before that) |
| Errors | Generic messages to clients; detail in server logs only |
| Audit | Admin and stock actions logged with user and IP |
| Dependencies | Automated vulnerability scanning in CI |

## 15. Environments and Delivery (Phases 0, 13, 14)

| Environment | Purpose | Notes |
|---|---|---|
| **local** | Development | Docker Compose: PostgreSQL (later Redis, Kafka) |
| **test/CI** | Automated tests | Testcontainers; every push |
| **staging** | Pre-production checks | Cloud, production-like |
| **prod** | Live | Cloud, provider TBD |

CI pipeline: build → unit tests → integration tests (Testcontainers) → static analysis / dependency scan → build image → push → deploy to staging → smoke tests → manual gate → prod.

## 16. Observability (Phase 15)

- **Logs:** structured, correlation ID, no sensitive data.
- **Metrics (Micrometer → Prometheus → Grafana):** request rate/latency/errors, checkout success/failure, reservation failures, payment outcomes by status, cache hit ratio, DB pool usage, job lag.
- **Tracing (OpenTelemetry):** request → DB → gateway → Kafka.
- **Health:** liveness/readiness endpoints.
- **Alerts:** payment stuck > N min, reservation failure spike, negative-stock invariant breach, error-rate spike.

## 17. Microservices Evolution (Phase 16)

Extract only after boundaries are proven. Suggested order 🔶:

| Candidate | Why it extracts cleanly | Prerequisite |
|---|---|---|
| **Notification** | Already async, no shared transactions | Kafka + outbox |
| **Payment** | Distinct failure model and gateway | Stable payment API, event-driven order updates |
| **Inventory** | Hot, distinct scaling profile | Reservation protocol (reserve/commit/release) hardened |
| Catalog | Read-heavy | Redis in place |
| Order (orchestrator) | Last: depends on everything | Saga/orchestration design |

Extraction implies replacing DB transactions across modules with sagas and compensations. That is the reason it comes last, and only if the analysis justifies it.

## 18. Failure-Mode Summary

| Failure | Consequence if unhandled | Mitigation |
|---|---|---|
| Two buyers, one unit | Oversell | Atomic conditional UPDATE + CHECK constraint |
| Crash after payment success | Paid but unconfirmed order | Persist attempt first; reconciliation job; idempotent TX-B |
| Crash between order creation and reservation | Orphan `CREATED` order | Sweeper retries or cancels |
| Duplicate submit | Duplicate order/charge | Idempotency key + unique constraints |
| Price changes mid-checkout | Wrong charge/dispute | Server-side price snapshot in TX-1 |
| Abandoned checkout | Stock locked forever | Reservation expiry job |
| Gateway timeout | Unknown payment outcome | `TIMEOUT` status + reconciliation by reference |
| Redis down | Slow or failed reads | Fail open to PostgreSQL |
| Cache stampede | DB spike | Single-flight + TTL jitter |
| Kafka down | Lost events | Outbox retains until published |
| Deadlock on multi-item reserve | Failed checkout | Fixed lock order + retry |
| Token theft | Account takeover | Short expiry, HTTPS, rotation, rate limits, password change revokes sessions |
| Forged payment webhook | Fake order confirmation | HMAC signature verification, event-id dedupe, IP allowlist |
| Out-of-order webhook events | Terminal state downgraded | State machine rejects invalid transitions; terminal states are never overwritten |

## 19. Decisions

Architecture decisions are logged in `memory.md` (Decisions Log, `D-xxx`). When a decision changes, update this file and add a log entry.
