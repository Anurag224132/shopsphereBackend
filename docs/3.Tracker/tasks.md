# ShopSphere — Tasks and Roadmap

| | |
|---|---|
| **Version** | v1.1 — later-stage decisions added |
| **Last updated** | 2026-12-28 |
| **Current stage** | Stage A — **Phase 2 (Auth and Users)** in progress on `feature/phase-2-auth-and-users` (all 15 entities/repos, `V1`–`V4` schema, `ApiResponse`/`ApiError`, and Brevo email adapter done) |
| **Companion docs** | `START-HERE.md` (how to work) · `build-guide.md` (how to build) · `learning.md` (labs) · `load-testing.md` (traffic) · `memory.md` (state, decisions) |

> **🆕 Later-Stage Decisions Banner (2026-12-23):** Tasks marked `🆕 [Later-stage decision — 2026-12-23]` were added from `ShopSphere_Updated_Documentation` (link-based email verification via Brevo + login gate, JWT access & hashed/rotated/revocable refresh sessions, and Cloudinary profile pictures). Inspect actual Flyway migrations and table/column names before writing SQL — do not assume V16–V18 are unused.

---

## How to Use This File

1. Work **top to bottom within a stage**. Tick boxes as you finish.
2. Each phase has two kinds of work:
   - **Build** — write the feature. In Stage A the code is **deliberately naive** (`memory.md` D-032).
   - **Break & fix** — reproduce the failure under load, understand it, fix it (🧪 labs in `learning.md`).
3. A lab tag such as `🧪 [B] Lab 1` means: *do this lab in Stage B*. Do **not** do the correct version earlier. The failure is the lesson.
4. When this file and `build-guide.md` / `learning.md` disagree on *naive vs correct right now*, **the guides win** (`memory.md` D-035). This file is the complete list; the guides give the order.
5. At the end of every session: tick boxes here, then update `memory.md` (session log, decisions, questions).

**Legend:** `[ ]` todo · `[~]` in progress · `[x]` done · `[!]` blocked (write why) · 🔶 proposed, not in the original document · 🧪 lab · `(P0/P1/P2)` priority from `design.md` §10.3 · **(defer)** optional, can wait.

## Definition of Done (every task)

- [ ] Follows `rules.md`; no invariant (INV-*) weakened. *(In Stage A, known naive spots are marked `// TODO Lab N` and listed in `memory.md`.)*
- [ ] Unit + integration tests written and passing (Testcontainers/PostgreSQL where the DB matters).
- [ ] Security: authentication, role check **and** ownership check covered by tests.
- [ ] Flyway migration added if the schema changed; constraints live in the DB.
- [ ] OpenAPI updated; `design.md` updated if the design changed.
- [ ] No secrets or sensitive data in code or logs.
- [ ] `tasks.md` ticked; `memory.md` updated (session row + any decision/question).

---

## Progress Dashboard

Update this table at the end of each stage.

| Stage | Covers | Status | Finished on | Note |
|---|---|---|---|---|
| **Setup** | Phases 0–1 | ✅ core done | 2026-12-26 | Spring Boot `4.2.1`, PostgreSQL `18.6`, all 16 tables in `V1`–`V4` + entity defaults pushed (`b0c5657`); indexes/seeds deferred |
| **A — Make it work (naive)** | Phases 2–7, Build parts | 🟨 in progress | | Phase 2: 15 entities/repos + Brevo email adapter verified |
| **Safety net** | Tests, 1M-row seed, dashboards | ⬜ | | |
| **B — Make it correct** | Phase 10 + Break & fix in 4, 6, 7 | ⬜ | | |
| **C — Make it fast** | Query labs, Phase 11 (Redis) | ⬜ | | ← *good stopping point* |
| **Lifecycle** | Phases 8–9 | ⬜ | | |
| **D — Make it resilient** | Phases 12–16 | ⬜ | | |
| **Final** | Phase 17 | ⬜ | | |

## Phase → Stage Map

| Phase | Name | Done in | Outcome |
|---|---|---|---|
| 0 | Foundation | Setup | Running skeleton, Postgres in Docker |
| 1 | Database and migrations | Setup | Full schema with constraints; large seed |
| 2 | Auth and users | A | Register, login, JWT, RBAC |
| 3 | Catalog and categories | A (build) · C (perf labs) | Admin CRUD, public search/filter/sort |
| 4 | Inventory | A (build) · B (break & fix) | Stock management + safe reservation |
| 5 | Shopping cart | A | Cart with all cart rules |
| 6 | Checkout and orders | A (build) · B (break & fix) | Checkout, price snapshot, reservation, state machine |
| 7 | Payments | A (build) · B (break & fix) | Attempts, mock gateway, idempotency, recovery |
| — | Safety net (Checkpoint S) | after A | Automated tests, seed data, dashboards |
| 10 | Concurrency and failure hardening | B | Prove the 7 core problems |
| 11 | Redis | C | Caching and rate limiting |
| 8 | Cancellation, shipping, returns, refunds | Lifecycle | Full order lifecycle |
| 9 | Notifications and audit | Lifecycle | Side effects, admin audit view |
| 12 | Kafka and outbox | D | Event-driven notifications |
| 13 | Docker and CI/CD | D | Repeatable builds and delivery |
| 14 | Cloud deployment | D | Running in the cloud |
| 15 | Observability | D | Logs, metrics, traces, alerts |
| 16 | Microservices evolution | D | Extract only justified modules |
| 17 | Final analysis | Final | Scalability, reliability, failure report |

**Before Phase 6:** answer `memory.md` OQ-01, 02, 03, 07 (OQ-04 & OQ-16 resolved 2026-12-23 — see D-037…D-041). Everything else can wait for its phase.

---

# SETUP

## Phase 0 — Foundation  *(`build-guide` Parts 0–1)*
- [~] Create repository, `.gitignore`, `README.md`, `.env.example` (real `.env` git-ignored) *(repo, `README.md`, and `shopsphere/.gitignore` ignoring `.env` done; `.env.example` and root `.gitignore` still todo)*
- [x] Copy all 10 docs into `/docs`; link `START-HERE.md` from the README
- [ ] (Optional) add `CLAUDE.md` / `.cursorrules` from the template in `START-HERE.md` §5.1
- [~] Generate the Spring Boot project (Web, Validation, Security, Data JPA, PostgreSQL, Flyway, Actuator, springdoc, Lombok) *(done: Web MVC, Validation, Security, Data JPA, PostgreSQL, `spring-boot-starter-flyway` + `flyway-database-postgresql`, `dotenv-java`, DevTools, Lombok on **Java 21 + Spring Boot `4.2.1` + Maven Wrapper `3.9.16`**; **pending:** Actuator, springdoc OpenAPI)*
- [x] Module package skeleton per `architecture.md` §5 *(layer-based layout adopted — `client/`, `config/`, `dto/`, `entity/`, `enums/`, `exceptions/`, `repository/`, `service/impl/`, `utils/`; `memory.md` D-049)*
- [ ] `docker-compose.yml` with PostgreSQL *(using local PostgreSQL `18.6` for now)*
- [~] `application.yml`: `ddl-auto: validate`, `open-in-view: false`, Hikari pool = 10 (small on purpose), profiles `dev` / `staging` / `prod` / `test` *(done: `ddl-auto: validate`, `open-in-view: false`, Hikari pool = 10, `flyway.enabled: true`, `locations: classpath:db/migration`, `application-dev.yml`, `application-staging.yml`, `application-prod.yml` with default `dev`; **pending:** `test` profile)*
- [x] Global exception handler + error format (`design.md` §10.1) *(hybrid: `ApiResponse<T>` for success + RFC 7807-style `ApiError`, `GlobalExceptionHandler`, `ErrorCode`, `BusinessException`, `TraceIdUtil`)*
- [ ] Correlation/request-ID filter and structured logging baseline
- [ ] Testcontainers PostgreSQL base test class
- [ ] Formatter/linter wired into the build
- [ ] `GET /actuator/health` returns UP *(App boots cleanly on `http://localhost:8080` in ~4s with default Spring Security; Actuator not added yet)*
- [~] Walking skeleton: `V1` (users), entity, repository, `GET /api/v1/ping` counting rows *(Flyway verified end-to-end with throwaway `V1__test_flyway.sql`, now removed; dev `public` schema verified clean `<< Empty Schema >>` on `dev` profile boot in `3.784s`; ready for real `V1__create_users.sql`)*

**Done when:** `docker compose up` + `mvn verify` is green and `/ping` returns a count from the real database.

## Phase 1 — Database and Migrations  *(`build-guide` §2.1, Part 4)* — ✅ Complete *(core schema done; indexes, constraint tests & seeds deferred)*
- [x] Review `design.md` §3–§8; resolve OQ-03, OQ-10; accept/reject schema additions S1–S16 *(aligned with current 15 entities + `product_category` join table; future Stage-B tables deferred)*
- [x] Migrations (one file per group, pushed in `b0c5657`):
  - [x] `V1__create_user_email_verification_address_notification_audit_log_user_session.sql` — `users`, `email_verification_tokens`, `address`, `notification`, `audit_log`, `user_session`
  - [x] `V2__create_catalog_and_inventory.sql` — `category`, `products`, `product_category`, `inventory`
  - [x] `V3__create_cart.sql` — `cart`, `cart_item`
  - [x] `V4__create_orders_payment_and_return.sql` — `orders`, `order_item`, `payment`, `return_request`
  - [ ] `V5` accepted additions (refund, inventory_movement, idempotency_record, status history, webhook_event, …) *(deferred until those features are built)*
- [x] All CHECK constraints: price ≥ 0, stock ≥ 0, quantity > 0, totals ≥ 0, payment amount > 0, plus all enum checks
- [ ] Partial unique indexes: one ACTIVE cart per user; one SUCCESS payment per order *(deferred to `V5__add_indexes.sql` when data is added)*
- [x] `UNIQUE (order_id, attempt_number)`, `UNIQUE (cart_id, product_id)`, unique email/SKU, `UNIQUE (inventory.product_id)`, `UNIQUE (idempotency_key)`, unique token hashes
- [ ] Initial indexes (`design.md` §5) *(deferred to `V5__add_indexes.sql` when data is added)*
- [ ] **Constraint tests:** violate every constraint by hand in `psql`, then in an automated test *(deferred)*
- [ ] Small dev seed: admin, inventory manager, a few products — no real credentials *(deferred to Phases 2–3)*
- [ ] **Large-volume seeder:** 1M products, 200k users, 2M orders via `generate_series`, then `ANALYZE`, then a `pg_dump` snapshot 🧪 *(deferred — mandatory before any performance work)*

**Status (2026-12-26):** Phase 1 core schema complete (`V1`–`V4` for all 16 tables + matching `@Builder.Default` entity defaults compiled and pushed). **Moving to Phase 2 — Authentication and Users.** *(Indexes, DB validation test, constraint tests, and seeds tracked locally to add once data is inserted.)*

---

# STAGE A — Make It Work (naive on purpose)

> Goal: register → browse → cart → checkout → pay → view order. Ugly is fine. **Do not** add locking, idempotency, caching, async, rate limiting or reconciliation yet.

## Phase 2 — Authentication and Users  *(`build-guide` §2.2, §2.4)*
- [~] User entity, repository, service; role and status enums *(`User`, `UserRepository`, `UserRole`, `UserStatus`, plus all 14 other entities & repositories done; `UserService` pending)*
- [x] 🆕 **[Later-stage decision — 2026-12-23]** Schema & User model update (inspect existing Flyway versions & table/column names first):
  - [x] Add `email_verified` (`BOOLEAN NOT NULL DEFAULT false`), `profile_picture_url` (nullable), `profile_picture_public_id` (nullable) to `users`
  - [x] Add `email_verification_tokens` entity, repository, migration *(FK, NOT NULL, UNIQUE `token_hash` done; lookup/cleanup indexes deferred)*
  - [x] Add `user_session` entity, repository, migration *(renamed from `refresh_tokens` 2026-12-24; FK, NOT NULL, UNIQUE `refresh_token_hash`, `device_info`, `ip_address`, `revoked_at`, optional `replaced_by` done; indexes deferred)*
  - [x] Confirm app starts with Hibernate schema validation (`ddl-auto: validate`) once Flyway owns schema *(verified on PostgreSQL `18.6`, Hibernate `7.4.18.Final`)*
- [ ] `POST /auth/register` — validation, unique email, BCrypt hash, **role hard-coded to CUSTOMER**, `email_verified = false`, generic non-enumerating response where appropriate 🆕 **[2026-12-23]**
- [ ] 🆕 **[Later-stage decision — 2026-12-23] Link-based email verification (Brevo, NOT OTP):**
  - [ ] Cryptographically secure random token generation + hash before persistence + configurable expiry
  - [x] Integrate Brevo transactional email adapter *(env credentials via `BrevoProperties`, timeouts, `EmailService`/`EmailServiceImpl` + `BrevoClient`, `EmailSendingException` → `502 EMAIL_DELIVERY_FAILED`; verified end-to-end against Brevo API)*
  - [ ] Send frontend verification URL; **`POST /api/v1/auth/verify-email`** validates expiry, one-time use, and ownership (`GET` link prefetch must **never** consume token)
  - [ ] `POST /api/v1/auth/resend-verification` with rate limiting and generic public response (supersede earlier active tokens)
  - [ ] Test that unverified users cannot log in and receive **no** JWTs (`EMAIL_NOT_VERIFIED`)
- [ ] `POST /auth/login` — verify password, account status (`BLOCKED`/`INACTIVE` rejected), **and `email_verified = true`**; same generic message for unknown email and wrong password 🆕 **[2026-12-23]**
- [ ] 🆕 **[Later-stage decision — 2026-12-23] JWT access & refresh-token sessions (OQ-04 resolved):**
  - [ ] Short-lived access JWT generation & validation (configurable, suggested initial 15 min; issuer/audience/signature/expiry/algorithm checks)
  - [ ] Longer-lived refresh token generation & hash persistence (configurable, suggested initial 7 days)
  - [ ] `POST /api/v1/auth/refresh` with **rotation** (invalidate old token) + reuse/replay detection policy
  - [ ] `POST /api/v1/auth/logout` (idempotent, revoke current session) and `POST /api/v1/auth/logout-all` (revoke all active sessions)
  - [ ] Configure refresh transport for actual frontend (prefer `Secure`, `HttpOnly`, `SameSite` cookie + CSRF + CORS + HTTPS; no `localStorage`)
  - [ ] Tests: expired, revoked, reused, and unknown refresh tokens; blocked/inactive account refresh rejected
- [ ] Security config: replace `permitAll()`; public auth/health/GET catalog; `/admin/**` ADMIN; `/inventory/**` ADMIN + INVENTORY_MANAGER
- [ ] `GET/PATCH /users/me` (cannot change own role/status)
- [ ] 🆕 **[Later-stage decision — 2026-12-23] Cloudinary profile pictures:**
  - [ ] Cloudinary config via env variables / secret manager + upload/delete adapter
  - [ ] `POST /api/v1/users/me/profile-picture` (multipart; validate content type, actual image content where practical, and max size)
  - [ ] `DELETE /api/v1/users/me/profile-picture` (use stored public ID only; never accept arbitrary client public ID)
  - [ ] Persist secure URL & public ID; handle replacement deletion and upload-OK / DB-fail compensating cleanup
  - [ ] Tests: one user cannot modify/delete another user's profile picture; Cloudinary failure & DB failure scenarios
- [ ] Address CRUD `/users/me/addresses` + set default 🔶 (P0/P1)
- [ ] Change password `POST /users/me/password`, revokes other sessions 🔶 (P0)
- [ ] Admin: list/view users, change status/role, **create ADMIN/INVENTORY_MANAGER accounts** 🔶 (P0)
- [ ] Forgot/reset password with single-use hashed token 🔶 (P1) **(defer)**
- [ ] Audit entries: USER_REGISTERED, USER_STATUS_CHANGED
- [ ] Tests (`build-guide` §3.3 Auth + 2026-12-23 addendum): no token → 401; wrong role → 403; register with `role: ADMIN` stays CUSTOMER; tampered/`alg:none` token → 401; hash never returned; expired/invalid/used verification links rejected; logs redact credentials & tokens

**Suggested Phase 2 implementation order 🆕:** (1) User schema & verification-token persistence → (2) registration → Brevo email → POST verification → login gate → (3) refresh-token rotation & logout/logout-all → (4) Cloudinary profile-picture upload/delete. Keep the first working version straightforward; add elaborate token-family tracking or cleanup jobs only when required.

**Done when:** you hold a valid verified-user access/refresh token pair, unverified login is blocked, profile picture upload/delete works against Cloudinary, and the Auth test table passes.

## Phase 3 — Catalog and Categories: Build  *(`build-guide` §2.3)*
- [ ] Category entity + admin CRUD (deactivate, not delete)
- [ ] Product entity + admin create/update/deactivate; unique SKU; price ≥ 0
- [ ] Creating a product creates its inventory row (qty 0) **in the same transaction**
- [ ] Product–category assignment (many-to-many)
- [ ] Public `GET /products`: pagination, search by name, filter by category and price range, sort. *(Write it the obvious way. It may be N+1; you'll find out in Stage C.)*
- [ ] Public `GET /products/{id}` — only ACTIVE visible to customers
- [ ] Public `GET /categories`, `GET /categories/{id}`
- [ ] Admin views of all products/categories including inactive, plus **reactivate** 🔶 (P0)
- [ ] `PUT /admin/products/{id}/categories` 🔶 (P1)
- [ ] Product images 🔶 (P1) **(defer)**
- [ ] Audit entries for admin changes
- [ ] Tests (`build-guide` §3.3 Products): inactive hidden from public, duplicate SKU → 409, negative price → 400, non-admin → 403

## Phase 4 — Inventory: Build (naive)  *(`build-guide` §2.3)*
- [ ] Inventory service: `addStock`, `adjustStock`, `reserve`, `release`, `commit`, `restock`
- [ ] **`reserve` is the naive read-check-write** with a `// TODO Lab 1: race condition` comment
- [ ] `GET /inventory`, `GET /inventory/{productId}`
- [ ] `POST/PATCH /inventory/{productId}/stock` for INVENTORY_MANAGER and ADMIN
- [ ] Inventory movement ledger + audit on every change 🔶
- [ ] `GET /inventory/{productId}/movements` 🔶 (P0)
- [ ] `GET /inventory/low-stock`, `GET /inventory/reserved` 🔶 (P1)
- [ ] Tests: add/adjust/reserve/release/commit math; adjust below zero → 409; direct SQL negative stock rejected by CHECK

## Phase 5 — Shopping Cart  *(`build-guide` §2.5)*
- [ ] Get-or-create the single ACTIVE cart
- [ ] `GET /cart` (current prices for **display only**)
- [ ] `POST /cart/items` — merge quantity if the product exists; reject INACTIVE product
- [ ] `PATCH /cart/items/{id}` (quantity > 0), `DELETE /cart/items/{id}`
- [ ] `DELETE /cart` clear cart 🔶 (P0)
- [ ] `POST /cart/validate` pre-checkout stock + price check 🔶 (P0)
- [ ] Ownership enforced on every cart operation
- [ ] Tests (`build-guide` §3.3 Cart): merge quantities, quantity ≤ 0 → 400, inactive product → 409, other user's item → 404, one active cart per user

## Phase 6 — Checkout and Orders: Build (naive)  *(`build-guide` §2.6)*
- [ ] Resolve OQ-01 (reservation expiry), OQ-02 (order statuses), OQ-06 (price change behavior)
- [ ] **Order state machine class** with `canTransition(from,to)` + exhaustive **36-pair** unit test (correct from day one)
- [ ] `POST /orders` — one transaction: validate cart, load prices **from the DB**, snapshot price + shipping address, compute total, reserve each item, status → `PAYMENT_PENDING`, cart → `CHECKED_OUT`. *(Naive on purpose: one big transaction, no idempotency, unordered locks.)*
- [ ] `GET /orders`, `GET /orders/{id}` — owner only, paginated
- [ ] `POST /orders/preview` dry run 🔶 (P1)
- [ ] Order status history + `GET /orders/{id}/tracking` 🔶 (P1)
- [ ] Tests (`build-guide` §3.3 Checkout): happy path, empty cart → 400, **price changes after add-to-cart → order uses DB price**, **client-sent `price` ignored**, insufficient stock, **all-or-nothing on multi-item**, inactive product → 409, other user's address → 404/403, total = Σ(unit × qty)

## Phase 7 — Payments: Build (naive)  *(`build-guide` §2.7)*
- [ ] `PaymentGateway` interface + **mock adapter** with modes `success | fail | timeout | slow | random` and configurable delay 🔶
- [ ] Payment state machine + tests
- [ ] `POST /payments` — check order ownership and state; amount = order total (client amount ignored); call gateway; update payment and order
- [ ] On SUCCESS: payment SUCCESS, order `CONFIRMED`, inventory reserved → sold
- [ ] On FAILED/TIMEOUT: record outcome; order stays `PAYMENT_PENDING` for retry
- [ ] Attempt numbering; keep failed attempts
- [ ] `GET /payments/{id}`, `GET /orders/{id}/payments` 🔶 (P0/P1)
- [ ] Tests (`build-guide` §3.3 Payment): success, failure, retry creates attempt #2, pay confirmed order → 409, pay someone else's order → 404, client amount ignored, DB rejects two SUCCESS rows
- [ ] **`scripts/smoke-test.sh`** runs the whole flow and ends with `✅ SMOKE TEST PASSED`

**🎉 Stage A done when:** `smoke-test.sh` passes. Your system works — and is full of bugs you can't see yet.

---

# SAFETY NET — Checkpoint S  *(`build-guide` Parts 3–5)*

- [ ] `mvn verify` runs everything against real PostgreSQL
- [ ] Test suites from `build-guide` §3.3 complete for every module
- [ ] First concurrency test written (`build-guide` §3.4). **It should FAIL today** (stock goes negative). Commit with a message saying so.
- [ ] Large seed loaded and `ANALYZE`d; snapshot saved
- [ ] `QueryCountFilter` (datasource-proxy): warn on any request issuing > 10 queries
- [ ] Prometheus + Grafana in Docker Compose; JVM dashboard imported; pool-pending panel added
- [ ] Business counters: checkout result, payment status
- [ ] Load-test scaffolding: `load-tests/{scenarios,lib,data,results}`; `users.json`, `products.json` generated from the seeded DB
- [ ] Smoke k6 script passes (`load-testing` §2.2)
- [ ] **Baseline recorded** in `load-tests/results/` (`load-testing` §2.3) with a **named bottleneck**

---

# STAGE B — Make It Correct

> Reproduce each failure with load, watch it happen, *then* fix. Predict the result before every run.

## Phase 4 — Inventory: Break & Fix
- [ ] 🧪 **[B] Lab 1** — run the oversell test (`load-testing` §5.1). Predict first. Watch stock go negative.
- [ ] Fix: atomic conditional `UPDATE … WHERE quantity_available >= :q`, check affected rows (`design.md` §9); keep `CHECK >= 0`
- [ ] Concurrency test now passes: **exactly 1 success, stock never < 0**
- [ ] 🧪 **[B] Lab 2** — implement all four strategies (atomic / pessimistic / optimistic / SERIALIZABLE), measure, fill in the comparison table
- [ ] 🧪 **[B] Lab 3** — reproduce a deadlock with items `[A,B]` vs `[B,A]`; fix with ordered locking (sort by `product_id`)
- [ ] 🧪 **[B] Lab 4** — isolation-level anomalies in two `psql` sessions
- [ ] Decision **D-003** finalized in `memory.md` with your measured numbers

## Phase 6 — Checkout: Break & Fix
- [ ] 🧪 **[B] Lab 6** — run the duplicate-submission test (`load-testing` §5.2); implement idempotency the wrong way (check-then-act), watch it race
- [ ] Fix: `Idempotency-Key` header; insert-first with `UNIQUE (user_id, scope, key)`; request-hash mismatch → 422 🔶
- [ ] Split checkout into TX-1 (create order) and TX-2 (reserve); failed reserve → `CANCELLED` with reason 🔶
- [ ] Sweeper for stuck `CREATED` orders 🔶
- [ ] Tests: duplicate key → one order; price change during checkout → snapshot price; **two customers, last unit → one proceeds, one is cancelled**

## Phase 7 — Payments: Break & Fix
- [ ] 🧪 **[B] Lab 10** — call the gateway *inside* the transaction; run 50 concurrent checkouts with a 3s gateway (`load-testing` §5.3); watch the pool exhaust and unrelated endpoints die
- [ ] Fix: TX-A (persist attempt `INITIATED`) → release connection → call gateway with timeout → TX-B (finalize)
- [ ] 🧪 **[B] Lab 5** — `kill -9` at three points in the payment flow; find the paid-but-unconfirmed order
- [ ] Idempotency on `POST /payments`; `UNIQUE (order_id, attempt_number)` and one-SUCCESS-per-order verified under concurrency
- [ ] Reconciliation job for stuck `INITIATED/PROCESSING/TIMEOUT` payments (`SKIP LOCKED`) 🔶
- [ ] Reservation-expiry job: cancel and release abandoned `PAYMENT_PENDING` 🔶
- [ ] **`POST /webhooks/payments/{provider}`**: HMAC signature check, `webhook_event` dedupe table, idempotent finalize, out-of-order safety 🔶 *(highest-value addition)*
- [ ] Admin: `GET /admin/payments`, `POST /admin/payments/{id}/reconcile` 🔶
- [ ] Tests: retry after timeout → attempt #2; duplicate key → one charge; **crash after gateway success → recovery confirms order**; failed payment never confirms order

## Phase 10 — Concurrency and Failure Hardening
Turn each core problem into a permanent automated test.
- [ ] P1: N parallel checkouts on stock = 1 → exactly 1 success, stock ≥ 0
- [ ] P2: crash injection at each step of checkout/payment → consistent state after recovery
- [ ] P4: price changes during checkout → order uses snapshot price
- [ ] P5: **invariant checker** — `available + reserved + sold` consistent with orders after a random workload
- [ ] P6: parallel duplicate requests with one key → one order / one charge
- [ ] Deadlock test on multi-item orders in opposite item order
- [ ] Webhook tests: forged signature rejected; duplicate event → one state change; `failed` after `succeeded` does not downgrade
- [ ] 🧪 **[B] Lab 23** — attack your own API: IDOR, JWT `alg=none`, mass assignment (`role`), price tampering, negative/huge quantity, rate-limit bypass, log leakage. Write a permanent test for each.
- [ ] Load test on checkout (k6) to find bottlenecks
- [ ] Record every result in `memory.md` §9 and `load-tests/results/`

**Stage B done when:** the oversell, duplicate and crash tests pass repeatedly (run them 50×), and the invariant checker stays green.

---

# STAGE C — Make It Fast

> Order matters: query count → indexes → payload → connections → **then** cache. Caching a bad query hides a bad query.

## Phase 3 — Catalog: Performance Labs
- [ ] 🧪 **[C] Lab 7** — find and fix N+1 on the product list (target: ~200 queries → 2). Add a test that fails if an endpoint exceeds a query budget.
- [ ] 🧪 **[C] Lab 8** — `EXPLAIN (ANALYZE, BUFFERS)` the listing query on 1M rows; test selectivity, composite column order `(status, price)`, and `pg_trgm` for `ILIKE '%x%'`; measure the insert cost of each index
- [ ] 🧪 **[C] Lab 9** — measure `OFFSET` at page 10,000; implement keyset (cursor) pagination
- [ ] Add only the indexes the queries justify (`design.md` §5) 🔶
- [ ] 🧪 **[C] Lab 11** — `pg_stat_statements`: rank queries by **total** time (calls × mean), not mean
- [ ] Re-run the realistic k6 scenario; record before/after with a named bottleneck

## Phase 11 — Redis
- [ ] Write the Problem / Options / Trade-offs / Decision entry in `memory.md` (`rules.md` §13)
- [ ] 🧪 **[C] Lab 12** — baseline first (throughput, p50/p95/p99, DB CPU, queries/sec); test **both** uniform and Zipf access
- [ ] Add Redis to Docker Compose
- [ ] Cache-aside for `GET /products/{id}` and listing; TTL with jitter
- [ ] Invalidate on admin product/category update
- [ ] 🧪 **[C] Lab 13** — serve a stale price after an admin update; feel why checkout must never read cached prices
- [ ] 🧪 **[C] Lab 14** — trigger a stampede (1,000 readers, delete the key); fix with jitter + single-flight; consider negative caching
- [ ] 🧪 **[C] Lab 15** — `docker pause redis` mid-test; fix with 50 ms timeouts, fail-open, circuit breaker
- [ ] Redis-backed rate limiting for login / checkout / payment
- [ ] Measure hit ratio and DB-load reduction against the baseline
- [ ] Confirm inventory, order state, payment state and checkout price are **not** cached
- [ ] 🧪 **[C] Lab 24** — write the performance budget table (`load-testing` Part 7); enforce a short k6 check in CI; run a 2-hour **soak** test

**🎯 Stage C is a good stopping point.** You will have a working, correct, measured, cached system, and the parts of this project that matter most.

---

# LIFECYCLE — Complete the Order Journey

## Phase 8 — Cancellation, Shipping, Returns and Refunds
- [ ] Resolve OQ-05 (stock on admin cancel after shipment), OQ-07 (refund model), OQ-09 (return window), OQ-18 (who ships)
- [ ] `POST /orders/{id}/cancel` — customer: `CREATED`/`PAYMENT_PENDING`/`CONFIRMED` only 🔶 (P0)
- [ ] Cancel effects: release/restock inventory, start refund if a SUCCESS payment exists, notification
- [ ] Admin: `POST /admin/orders/{id}/ship | deliver | cancel` 🔶 (P0); `GET /admin/orders[/{id}]` 🔶 (P0)
- [ ] Refund table + initiation (mock) 🔶; `GET /refunds/{id}`, `GET /orders/{id}/refunds`, `GET /admin/refunds`, retry failed refund 🔶
- [ ] `POST /orders/{orderId}/return` — eligibility: `DELIVERED`, within return window, no open return
- [ ] `GET /returns` (own), `GET /returns/{id}` (owner or admin) 🔶
- [ ] `GET /orders/{id}/return-eligibility` 🔶 (P1)
- [ ] Admin: `GET /admin/returns`; `POST /admin/returns/{id}/inspection | approve | reject` 🔶 (P0/P1); **refund only on approve**
- [ ] Tests: customer cannot cancel SHIPPED/DELIVERED; admin can cancel SHIPPED; return outside window rejected; rejected return → no refund; cancel after payment → stock released + refund started

## Phase 9 — Notifications and Audit
- [ ] Notification service; write `IN_APP` notifications for all 7 types
- [ ] Simulated EMAIL sender: `PENDING → SENT/FAILED` with retry
- [ ] Notification failure **never** rolls back a business transaction
- [ ] `GET /notifications`, mark read, read-all, unread count 🔶 (P1/P2)
- [ ] Notification preferences 🔶 (P2) **(defer)**
- [ ] Complete audit coverage per `design.md` §13
- [ ] `GET /admin/audit-logs` with filters (user, entity, action, date) 🔶 (P0)
- [ ] `GET /admin/dashboard`: orders by status, stuck payments, low stock, pending returns 🔶 (P1)
- [ ] Tests: each event creates the right notification; audit rows are append-only

---

# STAGE D — Make It Resilient

## Phase 12 — Kafka and Outbox
- [ ] Decision entry: which flows actually need async (start with notifications)
- [ ] 🧪 **[D] Lab 17** — measure checkout p99 with a synchronous 2 s email, then move it async and re-measure. Design what the customer sees if the email later fails.
- [ ] 🧪 **[D] Lab 16** — dual-write the naive way, pause Kafka, lose an event
- [ ] Add Kafka to Docker Compose
- [ ] `outbox` table; write events in the same transaction as the state change
- [ ] Outbox relay → Kafka; events per `architecture.md` §13
- [ ] Notification consumer: idempotent (event-id), retries, dead-letter topic
- [ ] Tests: Kafka down → events retained then published; duplicate delivery → no duplicate notification

## Phase 13 — Docker and CI/CD
- [ ] Multi-stage `Dockerfile` (non-root, pinned base image, no secrets)
- [ ] Full stack in Docker Compose (app + Postgres + Redis + Kafka)
- [ ] CI: build, unit, integration (Testcontainers), lint, dependency scan
- [ ] CI: k6 performance-budget check (from Lab 24)
- [ ] CI: build and push image on `main`
- [ ] CD: auto-deploy to staging; manual approval to production; smoke tests after deploy
- [ ] 🧪 **[D] Lab 18** — run **3 instances** behind nginx; hunt what breaks (`@Scheduled` ×3, in-memory rate limiter ×3, in-memory state). Fix with `SKIP LOCKED` / ShedLock / Redis.
- [ ] 🧪 **[D] Lab 22** — zero-downtime schema change with expand/contract
- [ ] Documented rollback procedure

## Phase 14 — Cloud Deployment
- [ ] Choose provider and record the decision (OQ-08)
- [ ] Managed PostgreSQL, secrets manager, networking, TLS
- [ ] Deploy the app (+ Redis/Kafka equivalents if adopted)
- [ ] Staging and production separated; no secrets in the image or repo
- [ ] Backups **and a tested restore**
- [ ] 🧪 **[D] Lab 19** — add a read replica, induce lag, break read-your-writes, route fresh reads to the primary

## Phase 15 — Observability
- [ ] Micrometer metrics → Prometheus → Grafana (requests, checkout outcomes, payment statuses, reservation failures, cache hit ratio, job lag)
- [ ] OpenTelemetry tracing across API → DB → gateway → Kafka
- [ ] Health/readiness probes
- [ ] Alerts: stuck payments, reservation-failure spike, invariant breach, error-rate spike
- [ ] 🧪 **[D] Lab 21** — make checkout intermittently slow, fail to diagnose it from logs alone, then add tracing
- [ ] 🧪 **[D] Lab 20** — make the gateway *slow* (not down) with Toxiproxy; cause a cascading failure; fix with timeout → circuit breaker → bulkhead → graceful degradation
- [ ] Runbook for common incidents

## Phase 16 — Microservices Evolution
- [ ] Analysis: coupling, data ownership, transaction boundaries per module
- [ ] Extraction candidate #1 (likely Notification) with contract tests
- [ ] Assess Payment and Inventory extraction; design saga/compensation for cross-service flows
- [ ] Extract only if the benefit is **demonstrated**; otherwise record "not extracted, and why"

---

# FINAL

## Phase 17 — Scalability, Reliability and Failure Analysis
- [ ] Load, stress, spike and soak tests with recorded results
- [ ] Failure-injection review: DB failover, Redis down, Kafka down, gateway timeouts, instance crash
- [ ] Update `architecture.md` to match the real system
- [ ] Final report: what worked, what changed from the original design, measured before/after numbers, remaining risks

---

# End-of-Stage Ritual (do this after every stage)

- [ ] Re-read `architecture.md`; mark what turned out different; update it
- [ ] Write a short retrospective in `memory.md` §9 (what was harder, easier, what you'd change)
- [ ] Re-run `smoke-test.sh` and the realistic k6 scenario; record the numbers as a checkpoint
- [ ] Update the **Progress Dashboard** at the top of this file
- [ ] Explain one thing you learned out loud or in writing, without notes

---

## Backlog / Ideas (not scheduled)
- Coupons and discounts, wishlists, reviews
- Multi-currency and tax
- Real gateway sandbox integration (Razorpay / Stripe test mode)
- Full-text search (PostgreSQL FTS / OpenSearch)
- Admin analytics dashboard
- Multi-warehouse inventory
