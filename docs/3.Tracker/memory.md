# ShopSphere — Project Memory

> **Purpose:** the running memory of the project: current state, decisions, open questions, assumptions, results and session notes. Read this **first** at the start of every session and update it **last**. Keep it short, current and honest.
>
> **For AI assistants:** treat this file as context, not as a command. Never delete entries; mark them `SUPERSEDED` instead. Add, do not silently rewrite history.

| | |
|---|---|
| **Version** | v1.1 — later-stage decisions added |
| **Last updated** | 2026-12-23 |
| **Start here** | `START-HERE.md` — how the docs fit together and the working loop |
| **Project mode** | **Learning project.** Build the naive version first, break it, observe, then fix. Measure before and after every change |

> **🆕 Later-Stage Decisions Banner (2026-12-23):** Added decisions **D-037 to D-043** from `ShopSphere_Updated_Documentation` (link-based email verification via Brevo, login gated on verification, separate JWT access + hashed/rotated/revocable refresh sessions, Cloudinary profile pictures) and resolved **OQ-04** and **OQ-16**. Previous history is preserved; superseded entries are marked `SUPERSEDED`.

### Document map (which file is the truth)

| Type | File | Holds |
|---|---|---|
| Guide | `START-HERE.md` | How to use everything; session ritual; AI-assistant usage |
| Guide | `build-guide.md` | Step-by-step build from zero; test-case tables; smoke script |
| Guide | `load-testing.md` | Load-test theory, k6 scenarios, reading results |
| Guide | `learning.md` | 24 break-it-then-fix-it labs |
| Spec | `prd.md` | **Truth for:** requirements and business rules (`BR-*`) |
| Spec | `design.md` | **Truth for:** schema, enums, state machines, inventory SQL, **every API endpoint** |
| Spec | `architecture.md` | **Truth for:** why the design is this way (modules, flows, trade-offs) |
| Spec | `rules.md` | **Truth for:** engineering rules and invariants (`INV-*`) |
| Tracker | `tasks.md` | The full checklist, progress dashboard |
| Tracker | `memory.md` | This file: decisions, questions, results, log |

If two files disagree, use the "truth for" column. Fix the other file, or change the truth file and log a decision here. **Precedence between guides and spec:** see D-035.

---

## 1. Project Snapshot

| | |
|---|---|
| **Project** | ShopSphere — e-commerce backend platform |
| **Goal** | Secure, consistent, reliable, maintainable backend under concurrency and failure |
| **Style** | Modular monolith first; Redis, Kafka, Docker, cloud, observability, microservices added when justified |
| **Roles** | CUSTOMER, ADMIN, INVENTORY_MANAGER |
| **Data store** | PostgreSQL `18.6` (local `localhost:5432/shopsphere`; UUID keys; Flyway `V1`–`V4` applied & validated with Hibernate `ddl-auto: validate`) |
| **Stack** | Java 21 + **Spring Boot `4.2.1`** + Spring Data JPA + Spring Security + Flyway (`spring-boot-starter-flyway`) + PostgreSQL + Maven Wrapper `3.9.16` + `dotenv-java` + Brevo REST API (`RestClient`) — **DECIDED (D-002, D-038, D-044)** *(Actuator, springdoc OpenAPI, Testcontainers still pending)* |
| **Current stage** | Stage A — **Phase 2 (Auth and Users)** in progress on `feature/phase-2-auth-and-users` |
| **Last completed task** | Verified `EmailService`/`EmailServiceImpl` + `BrevoClient` end-to-end against Brevo API (`502 EMAIL_DELIVERY_FAILED` on failures); verified Flyway `V1`–`V4` + Hibernate `7.4.18.Final` `ddl-auto: validate` against PostgreSQL `18.6`; adopted layer-based package layout (**D-049**) |
| **Next task** | Phase 2: add `sendVerificationEmail(...)`, token generation/hashing, `SecurityConfig` (BCrypt + JWT), `POST /api/v1/auth/register`, `verify-email`, `resend-verification`, and `login` |
| **Blockers** | None. Answer OQ-01, 02, 03, 07 before Phase 6. *(OQ-04 & OQ-16 resolved 2026-12-23 — see D-037…D-041)* |

### Stage progress (mirror of `tasks.md` dashboard)

| Stage | Status |
|---|---|
| Setup (Phases 0–1) | ✅ core done |
| A — Make it work, naive (Phases 2–7) | 🟨 in progress |
| Safety net (tests, seed, dashboards) | ⬜ |
| B — Make it correct (Phase 10 + fixes) | ⬜ |
| C — Make it fast (query labs, Redis) | ⬜ ← good stopping point |
| Lifecycle (Phases 8–9) | ⬜ |
| D — Make it resilient (Phases 12–16) | ⬜ |
| Final analysis (Phase 17) | ⬜ |

### Known deliberate naivety (Stage A) — fix in the stage shown

Keep this list current. Anything here is *intentionally* wrong for now.

| Naive spot | Where | Fixed by |
|---|---|---|
| Read-check-write inventory reservation | `InventoryService.reserve` | Lab 1 (Stage B) |
| Checkout in one big transaction | `OrderService.checkout` | Lab 6 / Lab 10 (Stage B) |
| No idempotency on checkout/payment | `POST /orders`, `POST /payments` | Lab 6 (Stage B) |
| Unordered multi-item locking | reserve loop | Lab 3 (Stage B) |
| Gateway called inside a transaction | `PaymentService` | Lab 10 (Stage B) |
| No recovery for stuck payments/orders | — | Lab 5, reconciliation, webhook (Stage B) |
| Possible N+1 in product list | `GET /products` | Lab 7 (Stage C) |
| No cache | catalog reads | Phase 11 (Stage C) |

### The 7 core problems (never forget these)
1. Last-item concurrent purchase → no overselling
2. Payment succeeds but server crashes → recover
3. High read traffic for one product → cache (Redis, later, when justified)
4. Price changes during checkout → server-authoritative price + snapshot
5. DB/inventory consistency → Available / Reserved / Sold
6. Duplicate critical requests → idempotency
7. Security → authN, authZ, RBAC, hashing, validation, safe logs

### Order flow in one line
`Checkout → Order CREATED → Reserve inventory → (fail: CANCELLED | ok: PAYMENT_PENDING) → Payment → (SUCCESS: CONFIRMED | FAIL/TIMEOUT: retry or abandon → CANCELLED) → SHIPPED → DELIVERED → (Return → Refund)`

---

## 2. Decisions Log

**Status:** `DECIDED` (from the source document or confirmed by you) · `PROPOSED` (suggested in the docs, awaiting your confirmation) · `OPEN` · `SUPERSEDED`. Anything still `PROPOSED` is a suggestion, not law. Change it to `DECIDED` when you confirm it.

### From the source document

| ID | Decision | Status | Notes |
|---|---|---|---|
| D-001 | Start as a **modular monolith** | DECIDED | Extract to microservices later, only if justified |
| D-004 | Inventory is reserved **after** order creation | DECIDED | Source Q&A |
| D-005 | Order lifecycle `CREATED → PAYMENT_PENDING → CONFIRMED → SHIPPED → DELIVERED`; `CANCELLED` from allowed states | DECIDED | Source state machine |
| D-006 | Customer may cancel until shipped; after shipment only ADMIN; delivered orders never cancelled (return flow only) | DECIDED | Source Q&A |
| D-007 | Payment timeout → customer makes a new payment attempt on the order | DECIDED | Attempts are separate rows |
| D-008 | Refund only after an **approved** return (or a cancelled paid order) | DECIDED | Source Q&A |
| D-009 | Order stores a price snapshot (`unit_price`) and a shipping-address snapshot | DECIDED | Source DB design |
| D-010 | Payment attempts are retained; `UNIQUE (order_id, attempt_number)` | DECIDED | Source DB design |
| D-020 | Redis, Kafka, cloud, observability, microservices only in their phase, with a written justification | DECIDED | Source principle 7.3; checklist in `rules.md` §13 |

### Proposed by the docs (confirm or change)

| ID | Decision | Status | Notes |
|---|---|---|---|
| D-002 | ~~Stack: Java 21, Spring Boot 3, Spring Security + JWT, Spring Data JPA, Flyway, Maven, Testcontainers~~ → **Updated (2026-12-23):** Java 21, **Spring Boot `4.2.1`**, Spring Security, Spring Web MVC, Spring Data JPA, Validation, **Flyway (`spring-boot-starter-flyway` + `flyway-database-postgresql`)**, PostgreSQL (`18.6` local), Lombok, `dotenv-java`, **Maven Wrapper `3.9.16`** (base package `com.anurag.shopsphere`; Actuator, OpenAPI, Testcontainers, JWT still to add) | DECIDED | Confirmed from actual `shopsphere/pom.xml` & runtime logs; see **D-044** |
| D-003 | Inventory concurrency: **atomic conditional UPDATE** + `CHECK >= 0`; pessimistic lock as fallback | PROPOSED | Validate with Labs 1–2, then mark DECIDED with your measured numbers |
| D-011 | Idempotency via `Idempotency-Key` on `POST /orders` and `POST /payments`, enforced by a DB unique constraint | PROPOSED | Source has the key on payment only |
| D-012 | One SUCCESS payment per order via partial unique index | PROPOSED | Hard guarantee for BR-PAY-2 |
| D-013 | Table `orders` (not `order`); snake_case | PROPOSED | `ORDER` is a reserved SQL word |
| D-014 | Products/categories/users are deactivated, not hard-deleted | PROPOSED | Orders reference them |
| D-015 | Reservation expiry (default 15 min) + sweeper job | PROPOSED | Prevents stock held forever (OQ-01) |
| D-016 | Redis cache-aside; **fail open**; never cache inventory/order/payment/checkout price | PROPOSED | |
| D-017 | Transactional outbox for Kafka events | PROPOSED | Avoids the dual-write problem |
| D-018 | Mock payment gateway behind a port/interface | PROPOSED | Source names no gateway |
| D-019 | Enums stored as VARCHAR + CHECK, UPPER_CASE | PROPOSED | Source mixes case |
| D-021 | Signed **payment webhook** `POST /webhooks/payments/{provider}` + `webhook_event` dedupe table | PROPOSED | Push-based fix for core problem 2; reconciliation is the pull-based backup |
| D-022 | Public registration always creates CUSTOMER; privileged accounts only via `POST /admin/users` or seed | PROPOSED | Closes a privilege-escalation gap |
| D-023 | Separate admin read endpoints for inactive products/categories, plus reactivate | PROPOSED | Otherwise deactivation is irreversible via the API |
| D-024 | Add `POST /cart/validate` and `POST /orders/preview` | PROPOSED | Detect price/stock change before an order exists (OQ-06) |
| D-025 | Add order status history + `GET /orders/{id}/tracking` | PROPOSED | Source says shipped orders can "only be tracked" but has no endpoint |
| D-026 | Add refund read endpoints and `GET /orders/{id}/return-eligibility` | PROPOSED | Refunds were initiated but never visible |
| D-027 | Add password change/reset and optional email verification | SUPERSEDED *(email verification part)* | Password change/reset remain `PROPOSED`; email verification is now **required before login, link-based via Brevo** — see **D-037** and **D-038** *(2026-12-23)* |

### Learning-mode and process decisions

| ID | Decision | Status | Notes |
|---|---|---|---|
| D-028 | **Break-it-then-fix-it:** implement the naive version, reproduce the failure under load, then fix and re-measure | DECIDED | 24 labs in `learning.md` |
| D-029 | Seed **1M products / 200k users / 2M orders** before any performance work | DECIDED | Performance problems are invisible at small scale |
| D-030 | Baseline before any optimization; failed optimizations are **reverted**, not kept | DECIDED | Prevents cargo-cult complexity |
| D-031 | Optimization order: correctness → visibility → query performance → caching → async → scale-out → resilience | DECIDED | Most latency lives in the DB layer |
| D-032 | **Stage A builds deliberately naive code** (no locking/idempotency/cache); Stages B–D fix it after observing failures | DECIDED | Writing the broken one teaches a principle |
| D-033 | Load tests use the **open model** (`constant-arrival-rate`), Zipf product access and think time | DECIDED | Avoids coordinated omission; uniform access makes caching look useless |
| D-034 | Every load-test run is written up in `load-tests/results/` with a **named bottleneck** | DECIDED | A result without a bottleneck is not actionable |
| D-035 | **Precedence:** when the guides (`build-guide`, `learning`) and the spec (`tasks`, `architecture`) differ on *naive vs correct right now*, the guides win | DECIDED | The spec is the destination; the guides are the route |
| D-036 | **Execution order:** Setup → Stage A (Phases 2–7, naive) → Safety net → Stage B (Phase 10 + fixes) → Stage C (query labs, Redis) → Lifecycle (Phases 8–9) → Stage D (Phases 12–16) → Final (17) | DECIDED | Labs 1–6, 10, 23 happen in Stage B **after** the MVP and safety net exist. Stage C is the recommended stopping point |

### 🆕 Later-stage decisions (added 2026-12-23 from `ShopSphere_Updated_Documentation`)

| ID | Decision | Status | Notes |
|---|---|---|---|
| D-037 | **Email verification is link-based (not OTP-based)**; cryptographically random, single-use, expiring token stored **hashed only** (`email_verification_tokens`). Email link opens a frontend page which submits token via **`POST /api/v1/auth/verify-email`** (`GET` must never consume token due to scanner prefetching) | DECIDED *(later stage, 2026-12-23)* | Replaces optional/unspecified FR-AUTH-7; resend is rate-limited with generic non-enumerating response |
| D-038 | **Brevo Transactional Email API** is the email delivery provider (via dedicated adapter that does not own token lifecycle or account state; handle delivery failures explicitly) | DECIDED *(later stage, 2026-12-23)* | Credentials via env/secret manager; never commit or log secrets |
| D-039 | **Unverified customers CANNOT log in** (`email_verified = false` at registration; no access or refresh JWT issued before verification; return stable error e.g. `EMAIL_NOT_VERIFIED`) | DECIDED *(later stage, 2026-12-23)* | Resolves **OQ-16** |
| D-040 | **Separate short-lived access JWT + longer-lived refresh token** (`refresh_tokens` table, persisted as hashes only, **rotated** on refresh, revocable on `logout` and **`logout-all`**). Suggested configurable initial lifetimes: **15 min access / 7 days refresh** | DECIDED *(later stage, 2026-12-23)* | Resolves **OQ-04** |
| D-041 | **Browser refresh-token transport:** prefer `Secure`, `HttpOnly`, appropriately scoped `SameSite` cookie; design CSRF, credentialed CORS allowlists, cookie domain, and HTTPS together; avoid `localStorage` for refresh tokens | DECIDED *(later stage, 2026-12-23)* | Confirm against actual frontend deployment domain before enabling |
| D-042 | **Profile pictures stored in Cloudinary**; database stores `profile_picture_url` and `profile_picture_public_id` (no binary image bytes). Self-service endpoints operate only on the authenticated user's own profile; validate file type/size server-side; derive deletion public ID from DB | DECIDED *(later stage, 2026-12-23)* | Handle upload/DB/delete partial failures with compensating cleanup |
| D-043 | **Keep modular monolith scope:** do not create a separate auth microservice or add Kafka/Redis solely for email verification, JWT refresh, or profile pictures | DECIDED *(later stage, 2026-12-23)* | Reinforces D-001 and D-020 |
| D-044 | **Spring Boot `4.2.1` + Maven Wrapper `3.9.16` + `spring-boot-starter-flyway`:** Downgraded Maven Wrapper from `3.10.2` to `3.9.16` for IntelliJ `2026.2` compatibility; replaced bare `flyway-core` with `spring-boot-starter-flyway` because Spring Boot 4 modularizes auto-configuration (`flyway-core` alone silently skips migrations) | DECIDED *(2026-12-23)* | Verified: Flyway `12.11.0` ran `V1__test_flyway.sql` on PostgreSQL `18.6` (`Started ShopsphereApplication in 3.994 seconds`) |
| D-045 | **`.env` loading via `dotenv-java:3.0.0`:** `ShopsphereApplication` loads `.env` from `.` or `shopsphere/` (ignoring if missing) before `SpringApplication.run(...)` so both inner and outer working directories work; `shopsphere/.env` is git-ignored | DECIDED *(2026-12-23)* | Using local PostgreSQL `18.6` for now; Docker Compose not added yet |
| D-046 | **Git branching & environment strategy:** Use 3 long-lived branches — **`main`** (dev/integration, default), **`staging`**, and **`prod`** (no redundant 4th `dev` branch). Feature branches (`feature/<phase>-<short-name>`) merge via PR into `main` → `staging` → `prod`. Protected by GitHub Rulesets (no direct push/force-push/delete) and paired with Spring Boot profiles (`application-dev.yml`, `application-staging.yml`, `application-prod.yml`) + GitHub Environments | DECIDED *(2026-12-23)* | Direct-push block verified (`GH013`); PR #1 & #2 merged into `main` (`f167e0b`). Clean up leftover `origin/dev` & `origin/feature/phase-0-foundation` when convenient |
| D-047 | **ER diagram schema alignment (2026-12-24):** Refined `refresh_tokens` → **`user_session`** (`session_id`, `refresh_token_hash UNIQUE`, `device_info`, `ip_address`, `expires_at`, `revoked_at`, optional `replaced_by`, `created_at`, `updated_at`); added `order_item` product snapshots (`product_name`, `product_sku`, `total_amount`, timestamps), `orders` simplified address snapshot (`address_line`, `mobile_number`, `address_type`), `address.is_default`, `audit_log.entity_id` UUID + `created_at` + `EntityType` enum, `notification.updated_at`, and item-level `return_request.order_item_id`. SQL table remains **`orders`** (not reserved `order`); keeps `users.email_verified`, `profile_picture_url`, `profile_picture_public_id`, `password_hash`, and `email_verification_tokens` from D-037–D-042 | DECIDED *(2026-12-24)* | Updated `design.md` (v0.4), `architecture.md`, `tasks.md`, and `EntityType.java` (`REFRESH_TOKEN` → `USER_SESSION`) |
| D-048 | **Hybrid API response contract (2026-12-26):** Success (`200`/`201`) uses lightweight `ApiResponse<T>` (`data`, `message`, `traceId`, `timestamp` with `@JsonInclude(NON_NULL)`; `204` stays empty); errors use RFC 7807-style `ApiError` (`application/problem+json`: `type`, `title`, `status`, `code`, `detail`, `traceId`, `timestamp`, optional `errors`) handled centrally by `GlobalExceptionHandler` with semantic uppercase `ErrorCode` values and shared `TraceIdUtil` (MDC `traceId` with UUID fallback) | DECIDED *(2026-12-26)* | Updated `design.md` §10.1, `architecture.md` §6, `tasks.md`; ready for Phase 2 |
| D-049 | **Layer-based package structure (2026-12-28):** Standardized on lowercase layer-based packages (`client/`, `config/`, `controller/`, `dto/`, `entity/`, `enums/`, `exceptions/`, `repository/`, `service/impl/`, `utils/`) instead of feature-based module packages; moved `EmailService`/`EmailServiceImpl` out of `security/` into `service/` + `service/impl/` | DECIDED *(2026-12-28)* | Updated `architecture.md` §5, `rules.md` A1–A3, `tasks.md` |

---

## 3. Assumptions (verify these)

| # | Assumption | Impact if wrong |
|---|---|---|
| AS-1 | Backend only; no frontend | More scope |
| AS-2 | Java + Spring Boot | Code samples and `rules.md` §9 change |
| AS-3 | Single currency INR (₹) at first | Multi-currency needs a redesign |
| AS-4 | Payment gateway is simulated | Real integration adds webhook contracts, signatures, PCI concerns |
| AS-5 | Shipping/delivery updates are done manually by ADMIN | A carrier integration changes those endpoints |
| AS-6 | Customers self-register as CUSTOMER; privileged accounts come from admin or seed | Otherwise privilege-escalation risk |
| AS-7 | One warehouse; no per-location stock | Multi-warehouse changes the inventory model |
| AS-8 | Each order is paid in full by one successful payment | Split payments change payment rules |
| AS-9 | Cloud provider not chosen | Affects Phase 14 |

---

## 4. Open Questions

Resolve before the phase noted. Record the answer here, then update the affected doc. **Answer the first five before Phase 1 or 6.**

### 🔴 Blocking — answer first

| ID | Question | Needed by | Suggested answer |
|---|---|---|---|
| OQ-01 | **How long is stock reserved** for a `PAYMENT_PENDING` order, and what happens at expiry? Source defines no timeout | Phase 6 | 15-minute `reservationExpiresAt`; a job cancels the order and releases stock |
| OQ-02 | **Payment failure vs retry.** The lifecycle drawing goes `PAYMENT_PENDING → FAILED → CANCELLED` and releases stock, yet the Q&A says a timeout leads to attempt #2 on the same order. Is `FAILED` an order state? The status list omits it | Phase 6 | `FAILED` is a **payment** status only. The order stays `PAYMENT_PENDING` while retries are allowed; `CANCELLED` on expiry, after N failed attempts (e.g. 3), or on customer cancel |
| OQ-03 | Does `quantity_available` already exclude reserved? | Phase 1 | Yes (`design.md` §9) |
| OQ-04 | ~~**Logout with JWT.** Stateless tokens can't be revoked. How does logout work?~~ *(Resolved 2026-12-23 — see Answered questions & D-040)* | Phase 2 | Short access token (~15 min) + server-side hashed, rotated, revocable refresh token (`logout` / `logout-all`) |
| OQ-07 | **Refund model.** Refund status exists only on `return_request`, but a cancelled **paid** order also needs a refund, and payment has no `REFUNDED` status | Phase 8 | Add a `refund` table (S5 in `design.md`) |

### 🟡 Answer by the phase noted

| ID | Question | Needed by | Suggested answer |
|---|---|---|---|
| OQ-05 | When ADMIN cancels a `SHIPPED` order, does stock return to `available`? | Phase 8 | Not automatically; restock after an inspection/receipt step |
| OQ-06 | Price changed between add-to-cart and checkout: (a) charge new price with a notice, or (b) block and ask to confirm? | Phase 6 | (a) with an explicit price-changed field; never charge silently more than shown |
| OQ-09 | How is a product's return window stored, and does it start at `DELIVERED`? | Phase 8 | `products.return_window_days`; `orders.delivered_at` starts the clock |
| OQ-10 | The source `Inventory` table lists a `name` column. Intentional? | Phase 1 | Probably accidental; omit it |
| OQ-11 | Max payment attempts per order, and any cool-down | Phase 7 | 3 attempts within the reservation window |
| OQ-12 | How are privileged accounts (ADMIN, INVENTORY_MANAGER) created? | Phase 2 | Same `users` table; seed or admin endpoint only |
| OQ-13 | Does checkout empty the cart immediately or only after payment success? | Phase 6 | Cart → `CHECKED_OUT` on successful reservation; on cancellation optionally recreate an ACTIVE cart |
| OQ-14 | May inventory managers view orders? | Phase 4 | No. They get `/inventory/reserved` to see which orders hold stock |
| OQ-15 | Which payment provider's webhook contract, and where is the signing secret kept? | Phase 7 | Mock provider with HMAC-SHA256; secret from env/secret manager |
| OQ-16 | ~~Is email verification required before ordering?~~ *(Resolved 2026-12-23 — see Answered questions & D-037, D-039)* | Phase 2 | ~~Not for MVP~~ → **Required before login** |
| OQ-17 | Guest carts/checkout? | Phase 5 | No; authenticated customers only |
| OQ-18 | Who sets SHIPPED/DELIVERED: admin manually, or a carrier integration? | Phase 8 | Admin manually (AS-5) |
| OQ-19 | What are our real latency/throughput targets? | Stage C | Start from the budget table in `load-testing.md` Part 7 and adjust from measurements |

### 🟢 Later

| ID | Question | Needed by | Suggested answer |
|---|---|---|---|
| OQ-08 | Cloud provider and region | Phase 14 | AWS/GCP/Azure; choose by cost and familiarity |

### 🆕 Open implementation decisions (added 2026-12-23 from `ShopSphere_Updated_Documentation`)

| ID | Question | Needed by | Notes |
|---|---|---|---|
| OQ-20 | Exact access/refresh token expiry and refresh-session maximum age (15 min / 7 days are proposals) | Phase 2 | Make configurable via env/properties |
| OQ-21 | Exact JWT signing algorithm / key-management approach and claim set | Phase 2 | Validate issuer, audience (when configured), signature, expiry, allowed algorithms |
| OQ-22 | Should refresh-token reuse revoke only the presented token/session or the entire token family? | Phase 2 | Document policy when implementing `replaced_by` |
| OQ-23 | Frontend verification URL shape and deployment origin | Phase 2 | Coordinates with CORS/cookie domain/SameSite |
| OQ-24 | Allowed profile-picture image formats, max upload size, and Cloudinary folder/naming convention | Phase 2 | Validate actual content where practical |
| OQ-25 | Exact Flyway version numbers and SQL after inspecting current repository *(verified 2026-12-23: `shopsphere/src/main/resources/db/migration/` is currently empty after removing throwaway `V1__test_flyway.sql` — ready to start cleanly at `V1`)* | Phase 1 | Reset `public` schema in dev DB before adding real `V1__create_users.sql` |
| OQ-26 | Whether an existing `BaseEntity`/auditing convention should be reused for token entities | Phase 1 | Confirm when creating entities |

### Answered questions
*(Move answered questions here with the date and your final answer.)*

| ID | Answer | Date |
|---|---|---|
| OQ-04 | Separate short-lived access JWT (suggested 15 min) + longer-lived refresh token (suggested 7 days) stored as hashes in `refresh_tokens`, rotated on refresh, revocable via `logout` / `logout-all`. Browser refresh prefers `Secure`, `HttpOnly`, `SameSite` cookie with CSRF/CORS/HTTPS (**D-040**, **D-041**) | 2026-12-23 *(later-stage decision)* |
| OQ-16 | **Yes — required before login.** Link-based verification via Brevo (not OTP); POST-consumed from frontend; unverified customers cannot log in and receive no JWTs (**D-037**, **D-038**, **D-039**) | 2026-12-23 *(later-stage decision)* |

---

## 5. Inconsistencies Found in the Source Document

Not project errors, just places where the docs needed a decision.

1. **`FAILED` in the lifecycle drawing** but not in the order status enum (OQ-02).
2. **Return flow diagram** shows both *Approved* and *Rejected* leading to *Refund*; the text and the second diagram say refund only on approval. Docs follow the text (D-008).
3. **Order status names** are lowercase in places. Standardized to UPPER_CASE (D-019).
4. **`Inventory` table** has a stray `name` column (OQ-10).
5. **Idempotency key** exists only on `Payment`, yet checkout is also duplicate-prone (D-011).
6. **API list** omits roughly 50 endpoints the requirements need (logout, password change/reset, addresses, clear cart, cancel order, tracking, admin user/order/payment/return/audit management, refund visibility, inventory investigation, health). Full prioritized list: `design.md` §10.3.
7. **No payment webhook.** The source worries about "payment succeeds, server crashes" but only has the outbound call (D-021).
8. **Cart status** has no listed values (`design.md` §2 proposes them).
9. **`Cart`** is `1:N` from User but a partial unique index limits it to one ACTIVE cart. Consistent, just worth remembering.
10. **Delete vs deactivate** for products: schema uses status, requirements say "delete/deactivate" (D-014).
11. **No way to reactivate** a deactivated product, and no admin endpoint that can list inactive ones (D-023).
12. **No refund read path.** Refunds are initiated but nothing exposes them (D-026, OQ-07).

---

## 6. Glossary

| Term | Meaning |
|---|---|
| **Available / Reserved / Sold stock** | Sellable now / held for orders awaiting payment / committed to confirmed orders |
| **Reservation** | Moving units from available to reserved for a specific order |
| **Idempotency** | Repeating the same request has the same effect as doing it once |
| **Idempotency key** | Client-generated unique key identifying one logical operation |
| **Race condition** | Outcome depends on the timing of concurrent operations |
| **Deadlock** | Two transactions each hold a lock the other needs |
| **Cache-aside** | Read cache first; on a miss read the DB and fill the cache |
| **Cache stampede** | Many requests hit the DB at once when a hot key expires |
| **Outbox pattern** | Save the event in the DB with the state change, then publish it reliably |
| **Reconciliation** | Job comparing our records with the payment gateway and repairing differences |
| **Webhook** | The gateway calling *us* with a payment result |
| **Saga** | Multi-step business flow across services with compensating actions |
| **RBAC** | Role-based access control |
| **Least privilege** | Each role gets only the permissions it needs |
| **IDOR** | Accessing another user's resource by changing an ID |
| **Snapshot** | Copy of data at purchase time so history doesn't change |
| **Partial unique index** | Unique index applying only to rows that match a condition |
| **N+1 queries** | One query for a list plus one more per row |
| **p95 / p99** | Latency that 95% / 99% of requests beat. The slowest 5% / 1% |
| **Coordinated omission** | Load tools that wait for slow responses under-report the worst latency |
| **Zipf distribution** | A few items get most of the traffic (realistic product access) |
| **Little's Law** | concurrency = throughput × latency |
| **Soak test** | Long moderate-load test that finds leaks |
| **Bulkhead / circuit breaker** | Isolate a slow dependency / stop calling a failing one |

---

## 7. Conventions in Force

- Docs: the ten files in `docs/` are the single source of truth; update them **in the same commit** as the code.
- IDs: UUID. Money: `NUMERIC(12,2)` / `BigDecimal`. Time: UTC `TIMESTAMPTZ`.
- API prefix `/api/v1`. Success: `ApiResponse<T>` (`204` empty). Errors: RFC 7807-style `ApiError` (`application/problem+json`). Statuses/codes: UPPER_CASE.
- Schema: Flyway only, never edit an applied migration. `ddl-auto: validate`. Table `orders`.
- Branches `feature/<phase>-<name>`. Commits: Conventional Commits.
- Tests: real PostgreSQL via Testcontainers, never H2.
- Definition of Done: top of `tasks.md`.
- Load tests: open model, Zipf, warm-up excluded, one variable per run, bottleneck named.

---

## 8. Risks

| Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|
| Overselling from a concurrency bug | Med | High | DB constraint + atomic updates + Stage B tests |
| Stuck orders/payments after crashes | Med | High | Sweepers + reconciliation + webhook + persisted attempts |
| Premature technology adds complexity | Med | Med | `rules.md` §13 checklist |
| Ambiguous policy (OQ-01/02/07) blocks the state machine | High | Med | Answer before Phase 6 |
| JWT logout gap | Med | Med | OQ-04 resolved 2026-12-23; implement refresh rotation, `logout`/`logout-all`, and cookie/CSRF/CORS controls per D-040 & D-041 in Phase 2 |
| Optimizing on tiny data (misleading results) | High | Med | 1M-row seed (D-029) |
| Load test lies (closed model, uniform access) | Med | Med | D-033 |
| Scope creep | Med | Med | Backlog in `tasks.md` |
| Docs drift from code | Med | Med | Update docs in the same commit |
| Burnout from trying to finish all 17 phases | Med | Med | Stop at Stage C if needed |

---

## 9. Learnings and Design Changes (lab journal)

Log every lab and every design change here. The **"what surprised me"** column is the most valuable: measurements go stale, surprises keep teaching. Load-test run write-ups go in `load-tests/results/` (template: `load-testing.md` §6.1).

| Date | Lab / problem | Before (numbers) | After (numbers) | What surprised me | Docs updated |
|---|---|---|---|---|---|
| — | — | — | — | — | — |

**Prediction log** — write your prediction *before* each run:

| Date | Lab | My prediction | Actual result | Gap explained |
|---|---|---|---|---|
| — | — | — | — | — |

**Stage retrospectives**

| Stage | Date | Harder than expected | Easier than expected | Would change |
|---|---|---|---|---|
| — | — | — | — | — |

---

## 10. Session Log (append-only, newest at the bottom)

| Date | Stage / task | What was done | Decisions / questions | Next step |
|---|---|---|---|---|
| 2026-09-21 | Docs | Created `prd`, `architecture`, `design`, `rules`, `tasks`, `memory` from `ShopSphere.docx` | D-001…D-020; OQ-01…OQ-14; §5 inconsistencies | Answer priority open questions |
| 2026-09-21 | Docs | API gap analysis: `design.md` §10.3 expanded to ~50 prioritized endpoints (A–J) plus webhook design note; schema items S12–S16; requirements added to `prd.md` | D-021…D-027; OQ-15…OQ-18 | Confirm P0 endpoints |
| 2026-09-21 | Docs | Added `learning.md`: 24 labs across 6 tiers, wired into `tasks.md` | D-028…D-031; OQ-19 | Confirm stack |
| 2026-09-21 | Docs | Added `build-guide.md` and `load-testing.md` | D-032…D-034 | Start `build-guide` Part 0 |
| 2026-09-21 | Docs | Added `START-HERE.md`: doc roles, session ritual, AI-assistant template, learning method | D-035 | Setup |
| 2026-09-21 | Docs | **Consolidated** `tasks.md` and `memory.md` into v1.0: stage-based order, naive vs fix passes, dashboards, known-naivety table, doc map; fixed ordering and stale references | D-036 | Answer OQ-01/02/03/04/07 → `build-guide` Part 0 |
| 2026-12-23 | Docs *(later-stage update)* | Merged `ShopSphere_Updated_Documentation` into `prd.md`, `architecture.md`, `design.md`, `rules.md`, `tasks.md`, `memory.md` and highlighted all changes as later-stage decisions | D-037…D-043; resolved OQ-04 & OQ-16; added OQ-20…OQ-26 | Answer OQ-01/02/03/07 & OQ-20…OQ-26 → start Phase 1/2 implementation |
| 2026-12-23 | Setup / Phase 0 (`feature/phase-0-foundation`) | Pinned Maven Wrapper to `3.9.16` (fixed IntelliJ `3.10.2` Plexus/Guice error); configured PostgreSQL `18.6` + `application.yml` (`ddl-auto: validate`) + `dotenv-java` (loads `.env` from `.` or `shopsphere/`); unstaged `shopsphere/.env` and removed commented `application.properties`; added root `README.md` & pushed (`9e2599f`); switched `flyway-core` → `spring-boot-starter-flyway` + `flyway-database-postgresql`; verified Flyway `12.11.0` ran `V1__test_flyway.sql` and app started in `3.994s` on port `8080`; deleted test migration files | D-002 confirmed; added D-044, D-045; updated OQ-25 | Reset dev `public` schema, add `.env.example`, finish Phase 0 config (`open-in-view: false`, Actuator, OpenAPI, exception handler, package skeleton), create `V1__create_users.sql` |
| 2026-12-23 | Setup / Phase 0 (`feature/phase-0-foundation`) | Added Spring profiles `dev`, `staging`, and `prod` (`application-dev.yml`, `application-staging.yml`, `application-prod.yml`); switched default profile to `dev`, enabled `open-in-view: false`, set Hikari `maximum-pool-size: 10`, hardened staging/prod error & SQL logging and disabled DevTools restart/livereload in prod | — | Add `test` profile, `.env.example`, Actuator, OpenAPI, exception handler, package skeleton, and `V1__create_users.sql` |
| 2026-12-23 | Setup / GitHub Flow (`main` → `feature/phase-1-database-schema`) | Verified `dev` profile startup (`3.784s`, PostgreSQL `18.6`, clean `<< Empty Schema >>`, no `open-in-view` warning); verified GitHub ruleset rejects direct push (`GH013`); merged PR #1 (`44559c4`) and PR #2 (`f167e0b`) into `main`; settled on `main` (dev) / `staging` / `prod` branching + Spring profiles; created `feature/phase-1-database-schema` | D-046 | Resolve OQ-03/OQ-10 and add `V1__create_users.sql` (plus remaining Phase 0 items as needed) |
| 2026-12-24 | Phase 1 / Schema & Enums (`feature/phase-1-database-schema`) | Added `EntityType` enum (`USER_SESSION` replacing `REFRESH_TOKEN`); updated `design.md` (v0.4), `architecture.md`, `tasks.md`, and `memory.md` to match latest ER diagram (`user_session`, `address.is_default`, `order_item` snapshots, `return_request.order_item_id`, `audit_log` UUID/`created_at`) while retaining `orders` and `2026-12-23` auth/Cloudinary columns | D-047 | Write Flyway migrations (`V1__...sql`, `V2__...sql`, …) |
| 2026-12-26 | Phase 0/1 Wrap-up & Error Handling (`feature/api-response-error-handling`) | Merged `V1`–`V4` schema migrations + entity defaults into `main` (PR #7, `e9f7b50`; indexes/seeds deferred); implemented hybrid `ApiResponse<T>` + RFC 7807 `ApiError`, `GlobalExceptionHandler`, `ErrorCode`, `BusinessException`, `ErrorDetail`, `TraceIdUtil`; tested via Postman and removed temporary `testonly/` & `SecurityConfig` plus commented-out drafts; synced `design.md`, `architecture.md`, `tasks.md`, `memory.md` | D-048 | Commit & PR `feature/api-response-error-handling` → start Phase 2 (Auth and Users) |
| 2026-12-28 | Phase 2 / Repositories, Brevo Email & Structure Alignment (`feature/phase-2-auth-and-users`) | Merged PR #8 (`409670e`); added all 15 JPA repositories (`a117871`); implemented & cleaned up Brevo transactional email adapter (`BrevoProperties`, `BrevoClientConfig` with 5s/10s timeouts, `BrevoClient`, `BrevoRequestDto`, `BrevoResponseDto`, `EmailSendingException` → `502 EMAIL_DELIVERY_FAILED`); removed unused `spring-boot-starter-mail`; moved `EmailService`/`EmailServiceImpl` to `service/` + `service/impl/`; verified end-to-end against Brevo API and Flyway `V1`–`V4` + Hibernate `ddl-auto: validate` against PostgreSQL `18.6`; aligned docs with layer-based layout and ticked completed boxes | D-049 | Commit Brevo & doc changes → implement `sendVerificationEmail`, `SecurityConfig`, `register`/`verify-email`/`resend-verification`/`login` |

### Session entry template

```
| YYYY-MM-DD | Stage / task | What was done | Decisions (D-xxx) / new questions (OQ-xx) | Next step |
```

---

## 11. Start-of-Session Checklist

- [ ] Read §1 Snapshot and the last 3 rows of §10.
- [ ] Open the current stage in `tasks.md`; find the first unticked box.
- [ ] Check §4 for open questions blocking today's task.
- [ ] Run `./scripts/smoke-test.sh` (is yesterday's work still alive?).
- [ ] If the task is a 🧪 lab: write your **prediction** in §9 before running anything.

## 12. End-of-Session Checklist

- [ ] Tick finished boxes in `tasks.md`.
- [ ] Add a row to §10.
- [ ] Log any decision (D-xxx) or new question (OQ-xx).
- [ ] Update the "Known deliberate naivety" table if you added or fixed one.
- [ ] Fill in §9 for any lab (before/after numbers and what surprised you).
- [ ] If code and docs now disagree, fix whichever is wrong and say which in the commit.
