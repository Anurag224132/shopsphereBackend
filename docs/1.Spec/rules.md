# ShopSphere — Engineering Rules

| | |
|---|---|
| **Status** | Draft v0.3 — living document |
| **Last updated** | 2026-12-23 |
| **Audience** | Developers **and AI coding assistants** working on this repository |

> **🆕 Later-Stage Decisions Banner (2026-12-23):** Rules `S16`–`S19` and expanded `S13` / `S2` reflect decisions added at a later stage (`ShopSphere_Updated_Documentation`): link-based email verification (POST-only, Brevo, login gated), separate JWT access + hashed/rotated/revocable refresh tokens (cookie transport requirements), and Cloudinary profile pictures.

These rules are binding. When a rule and a shortcut conflict, follow the rule. When a rule is wrong, **change the rule and log the decision in `memory.md`**. Do not silently bypass it.

Business rule IDs (`BR-*`) live in `prd.md` §7. Schema and API detail lives in `design.md`.

---

## 0. How to Use These Docs (read this first)

1. Before starting work, read `memory.md` (current status, open questions) and the relevant section of `tasks.md`.
2. Source-of-truth order when documents disagree: `prd.md` → `design.md` → `architecture.md` → `rules.md` → code comments. If code and docs disagree, one of them is wrong. Decide which, fix it, and record it.
3. Do not invent requirements. If something is missing or ambiguous, add it to **Open Questions** in `memory.md` and ask, rather than guessing silently.
4. Prefer the smallest change that satisfies the current task. Do not start later-phase work (Redis, Kafka, microservices) early.
5. After finishing a task: tick it in `tasks.md`, update `memory.md` (status, decisions, session log), and update `design.md`/`architecture.md` if the design changed.

## 1. Core Principles

1. **Backend is the source of truth.** Never trust the client for price, order total, user role, inventory quantity or order status.
2. **Business rules before database design.** Tables and code derive from workflows.
3. **Technology must solve a problem.** Adopt Redis/Kafka/Kubernetes/etc. only after writing: *Problem → Options → Trade-offs → Choice → Implementation* (record in `memory.md`).
4. **Critical operations must be reliable.** Inventory reservation, order creation and payment need transactions, idempotency and failure handling.
5. **Design evolves.** Found a problem? Analyze → improve design → update docs → implement → test.
6. **Least privilege.** Every role gets only the permissions it needs.
7. **The database is the last line of defense.** Enforce invariants with constraints even when the application also checks them.

## 2. Business Invariants (must never be violated)

Any code, migration or test that breaks these is a bug.

| ID | Invariant |
|---|---|
| INV-1 | `quantity_available`, `quantity_reserved`, `quantity_sold` are never negative (BR-PRD-4) |
| INV-2 | Two buyers can never both obtain the same last unit |
| INV-3 | An order is `CONFIRMED` only if its inventory was successfully reserved and payment succeeded (BR-ORD-6, BR-PAY-4) |
| INV-4 | An order has ≥ 1 item; its total is computed by the backend (BR-ORD-1..3) |
| INV-5 | `order_item.unit_price` is the price at purchase and is never updated afterwards (BR-ORD-4) |
| INV-6 | An order never has more than one `SUCCESS` payment (BR-PAY-2) |
| INV-7 | Payment and order status changes follow the defined transition tables only (BR-PAY-3) |
| INV-8 | A customer can access only their own cart, orders, addresses, payments and returns (BR-CRT-4) |
| INV-9 | Only ACTIVE products can be added to a cart or purchased (BR-PRD-3, BR-CRT-3) |
| INV-10 | A user has at most one ACTIVE cart (BR-CRT-1) |
| INV-11 | A `DELIVERED` order is never cancelled; a `SHIPPED` order is cancelled by an ADMIN only |
| INV-12 | A refund is created only for an approved return or a cancelled paid order |
| INV-13 | Failed payment attempts are retained, never overwritten |
| INV-14 | Repeating a checkout/payment request with the same idempotency key never creates a second order or charge |

## 3. Architecture Rules

- **A1** Modular monolith using a consistent **layer-based** package layout (`architecture.md` §5, `memory.md` D-049): `client/`, `config/`, `controller/`, `dto/`, `entity/`, `enums/`, `exceptions/`, `repository/`, `service/` (+ `service/impl/`), and `utils/`. Keep package names lowercase.
- **A2** Layers: `controller → service → repository/entity`, with external providers isolated in `client/`. No business logic in controllers. No web types (`HttpServletRequest`, DTOs) in entities or repositories.
- **A3** Prefer calling business logic through `service/` interfaces rather than bypassing directly into another domain's repository from a controller or unrelated adapter.
- **A4** Never return JPA entities from controllers. Use request/response DTOs.
- **A5** Transaction boundaries live in the **service** layer. Keep transactions short. Never call an external system (payment gateway, Kafka, HTTP) while holding a database lock or inside a long transaction.
- **A6** Order and payment state changes go through a single state-machine class per aggregate (`canTransition(from,to)`). No `setStatus(...)` scattered around the code.
- **A7** Side effects (notification, audit, events) must not roll back a successful business transaction. Use after-commit hooks or the outbox pattern (Phase 12).
- **A8** Do not add a new dependency without a reason recorded in `memory.md`.

## 4. Database Rules

- **D1** Schema changes only through **versioned Flyway migrations**. Never edit an applied migration; add a new one. Never let Hibernate auto-create the schema outside throwaway tests (`ddl-auto=validate`).
- **D2** SQL table names are `snake_case`. The order table is `orders` (`ORDER` is reserved).
- **D3** Primary keys are UUIDs. Money is `NUMERIC(12,2)` mapped to `BigDecimal`. **Never** use `float`/`double` for money.
- **D4** Every table has `created_at` and `updated_at` (`TIMESTAMPTZ`, UTC).
- **D5** Put PK, FK, NOT NULL, UNIQUE and CHECK constraints in the migration, not only in Java.
- **D6** Inventory changes use the **atomic conditional UPDATE** pattern (`design.md` §9). Always check the affected-row count. Never do "read quantity, compute in Java, write back" for stock.
- **D7** Lock/update multiple inventory rows in a fixed order (by `product_id`) to avoid deadlocks.
- **D8** No hard deletes on products, categories, users, orders, payments. Deactivate instead.
- **D9** `audit_log` is append-only.
- **D10** Add an index only for a real query and verify with `EXPLAIN`. Avoid `SELECT *` on hot paths. Avoid N+1 queries (use fetch joins/batching, and add a test where relevant).
- **D11** Use `SELECT … FOR UPDATE SKIP LOCKED` for background jobs that pick work rows, so multiple instances don't process the same row.

## 5. API Rules

- **P1** Base path `/api/v1`. Resource-oriented plural nouns. Correct verbs and status codes (`design.md` §10.1).
- **P2** `POST /orders` and `POST /payments` **require** an `Idempotency-Key` header.
- **P3** All list endpoints are paginated with a capped page size.
- **P4** Use the single global error format. No stack traces, SQL, class names, or internal IDs in error responses.
- **P5** Validate every request at the edge (Bean Validation) **and** re-validate business conditions in the service.
- **P6** Request DTOs must not contain fields the client must not control (`role`, `status`, `price`, `totalAmount`, `userId`). Ignore or reject unknown properties.
- **P7** Identify the acting user from the security context, never from a request parameter.
- **P8** For another user's resource, return `404` (preferred) or `403`; be consistent.
- **P9** Every endpoint documented in OpenAPI and reflected in `design.md`.
- **P10** Breaking API changes require a new version path.
- **P11** Incoming webhooks (`/webhooks/**`) are exempt from JWT auth but **must** verify the provider signature over the raw body, deduplicate on the provider event id via a unique constraint, and be idempotent. A webhook must never downgrade a terminal state.
- **P12** Admin read endpoints may expose inactive/deactivated records; public endpoints must not.

## 6. Security Rules

- **S1** Passwords: BCrypt/Argon2 only. Never store, log, return, or email a password or hash.
- **S2** JWT: short expiry, signed with a strong secret/key from environment, validated on every request (signature, expiry, issuer). Do not put sensitive data in the token.
- **S3** Authorization = role check **plus** ownership check. Role checks alone are not enough for customer resources.
- **S4** Secrets (DB password, JWT key, gateway keys) come from environment/secret manager. **Never commit secrets.** Provide `.env.example` with fake values.
- **S5** Never log: passwords, tokens, full card data, OTPs, full personal data. Mask email/phone in logs.
- **S6** Rate-limit login, registration, checkout and payment endpoints.
- **S7** Use parameterized queries only. No string-concatenated SQL.
- **S8** Return the same generic message for "unknown email" and "wrong password".
- **S9** Blocked/inactive users cannot authenticate or act, including with a still-valid token (check status on each request or on token refresh).
- **S10** Enforce HTTPS outside local development; set secure headers and restrictive CORS.
- **S11** Run dependency vulnerability scans in CI; fix or justify high findings.
- **S12** Public registration creates a `CUSTOMER` only. Privileged accounts come from `POST /admin/users` or a seed script.
- **S13** Password reset and email verification tokens are single-use, short-lived, stored **hashed**, and invalidated on use. `forgot-password` always returns 200 so it cannot be used to discover accounts. 🆕 **[Later-stage decision — 2026-12-23]** For email verification: every new customer starts with `emailVerified = false`, **cannot log in**, and receives **no access or refresh token** until verified; tokens are cryptographically random; **opening a link with `GET` must never consume the token** (frontend submits via `POST`); resend requests are rate-limited with non-enumerating responses; never log raw verification tokens.
- **S14** Changing a password revokes other active sessions/refresh tokens.
- **S15** Webhook signing secrets, like all secrets, come from the environment and are rotatable.
- **S16** 🆕 **[Later-stage decision — 2026-12-23] JWT & refresh-session rules:** Validate JWT issuer, audience (when configured), signature, expiry, and allowed algorithms; never place secrets or unnecessary personal data in claims. Persist **only refresh-token hashes**; rotate refresh tokens on successful use and invalidate the previous token; reject expired, revoked, unknown, or reused refresh tokens; revoke current session on `logout` and all active sessions on `logout-all`. Blocked/inactive users cannot log in or refresh.
- **S17** 🆕 **[Later-stage decision — 2026-12-23] Browser refresh-token transport:** Do **not** store long-lived refresh tokens in browser `localStorage`. Cookie-based refresh requires HTTPS, `Secure` and `HttpOnly` attributes, appropriate `SameSite` policy, CSRF defenses, and strict credentialed CORS allowlists.
- **S18** 🆕 **[Later-stage decision — 2026-12-23] Profile pictures (Cloudinary):** Only authenticated users can change/delete their own profile picture on self-service endpoints. Validate file size and allowed image media types server-side — do not trust filename or MIME header alone (validate actual content where practical). Store Cloudinary secure URL and public ID (never image bytes). Never expose Cloudinary API secrets to clients. Use the stored public ID for deletion (never accept arbitrary client-supplied public IDs). Handle upload/DB/delete partial failures and avoid orphaned assets where practical.
- **S19** 🆕 **[Later-stage decision — 2026-12-23] External provider calls & logging:** Keep provider calls (Brevo, Cloudinary) outside long-running DB transactions where practical. Never return password hashes, token hashes, raw tokens, or provider credentials in API responses. Use structured logging and redact sensitive fields.

## 7. Concurrency, Idempotency and Failure Rules

- **C1** Every operation that changes stock, order state or payment state must be safe under concurrent execution. Prove it with a test (Phase 10).
- **C2** Duplicate protection is enforced by a **database unique constraint**, not an in-memory check or a "look first, then insert" race.
- **C3** Payment attempts are persisted (`INITIATED`) **before** calling the gateway. Never call the gateway without a durable record.
- **C4** Handlers of "payment succeeded" and "release inventory" must be **idempotent**. Running them twice yields the same result.
- **C5** Every call to an external system has a timeout and a defined failure outcome. No unbounded waits.
- **C6** Retries use bounded attempts with backoff and jitter, and only for idempotent operations.
- **C7** Any state that can be "stuck" (`CREATED`, `PAYMENT_PENDING`, `INITIATED`, `PROCESSING`) has a recovery/expiry path (architecture §11).
- **C8** The client's price and total are ignored (BR-ORD-3). Read price from the DB inside the checkout transaction and snapshot it.

## 8. Caching, Messaging and Infra Rules (when introduced)

- **R1** Redis is a cache, not a source of truth. **Fail open**: Redis errors must never fail a request that the DB can serve.
- **R2** Never cache inventory used for purchase decisions, order/payment state, or the price used at checkout.
- **R3** Every cache entry has a TTL (with jitter). Every write path that changes cached data invalidates or updates the cache.
- **R4** Kafka events are published via the **outbox**, never directly after commit. Consumers are idempotent and have a dead-letter path.
- **R5** Docker images: small, non-root, no secrets baked in, pinned versions.
- **R6** Infrastructure as code where possible; no manual production changes.

## 9. Coding Standards

- **K1** Java 21, Spring Boot `4.2.1` (confirmed in `memory.md` D-002 / D-044). Follow the project's formatter/linter config (e.g. Spotless/Checkstyle). CI fails on violations.
- **K2** Naming: packages lowercase; classes `PascalCase`; methods/fields `camelCase`; constants `UPPER_SNAKE_CASE`; DB `snake_case`.
- **K3** Constructor injection only. No field injection. No static mutable state.
- **K4** Prefer immutable DTOs (`record`). Use `Optional` for absent return values, never for fields/parameters.
- **K5** No magic numbers/strings for statuses, roles, timeouts, limits. Use enums and configuration.
- **K6** Domain exceptions (e.g. `InsufficientStockException`, `InvalidStateTransitionException`) mapped to HTTP codes in one place. Never catch and swallow exceptions silently.
- **K7** Methods do one thing; keep them short. Comments explain *why*, not *what*. Remove dead code and commented-out code.
- **K8** Time: inject a `Clock`; never call `Instant.now()` deep in business logic if it needs testing.
- **K9** No `System.out.println`; use the logging framework at the right level.

## 10. Testing Rules

| Level | Rule |
|---|---|
| **Unit** | Domain logic, state machines (every allowed **and** forbidden transition), price/total calculation, validation. Fast, no DB. |
| **Integration** | Repositories, migrations, constraints and services against **real PostgreSQL via Testcontainers**. Do not use H2 for behavior that depends on PostgreSQL. |
| **API** | Controller + security: authentication, role checks, **ownership** (customer A cannot read customer B), validation errors, error format. |
| **Concurrency** | Parallel checkout of the last unit; parallel duplicate idempotency-key requests; parallel payment attempts. Run with real threads against a real DB. |
| **Failure** | Simulated crash between order creation and reservation; after gateway success before commit; gateway timeout; Redis down; Kafka down. |
| **Regression** | Every bug fixed gets a test that failed before the fix. |

- **T1** A task is not done without tests for its rules (see Definition of Done in `tasks.md`).
- **T2** Tests are deterministic. No sleeps as synchronization (use latches/awaitility). No dependence on test order or wall-clock time.
- **T3** Never disable or delete a failing test to make CI pass.
- **T4** Test data through builders/fixtures; do not reuse production-like real personal data.

## 11. Logging and Observability Rules

- **L1** Structured logs with a correlation/request ID on every line. Include `orderId`, `paymentId`, `userId` (ID only) where relevant.
- **L2** Levels: `ERROR` = needs action; `WARN` = unexpected but handled; `INFO` = business milestones (order created/confirmed/cancelled, payment result); `DEBUG` = development detail.
- **L3** Log state transitions with `from → to` and the reason.
- **L4** Never log secrets or sensitive data (S5).

## 12. Git and Delivery Rules

- **G1** Small, focused commits. Conventional Commits style: `feat(order): reserve inventory on checkout`.
- **G2** Branch per task: `feature/<phase>-<short-name>`; `main` serves as the dev/integration branch (default), promoting via PR to `staging` and `prod` (all protected by GitHub Rulesets — `memory.md` D-046).
- **G3** Every change goes through a pull request with green CI and at least one review (self-review checklist when working solo).
- **G4** A PR that changes behavior must also update the relevant docs (`design.md`, `architecture.md`, `prd.md`) and `memory.md`.
- **G5** Never commit: secrets, `.env`, build output, IDE files, large binaries.

## 13. Technology Adoption Checklist

Before introducing Redis, Kafka, a new database, a scheduler, a service split, etc., write this in `memory.md` (Decisions Log):

1. **Problem** — what measurable problem exists now?
2. **Options** — at least two, including "do nothing" and "solve in PostgreSQL".
3. **Trade-offs** — complexity, cost, consistency, operations.
4. **Decision** — chosen option and why.
5. **Implementation plan** — including failure behavior and rollback.
6. **Verification** — how we prove it helped (metric or test).

If there is no problem, do not add the technology.

## 14. Do Not (quick list)

- ❌ Trust client-sent price, total, role, status or user ID.
- ❌ Read-modify-write stock in application code.
- ❌ Call the payment gateway without first persisting the attempt.
- ❌ Hold a DB transaction open across a network call.
- ❌ Overwrite or delete payment attempts.
- ❌ Hard-delete products/users referenced by orders.
- ❌ Return entities or stack traces from the API.
- ❌ Log passwords, tokens or card data.
- ❌ Cache inventory, order state or checkout prices.
- ❌ Add Redis/Kafka/microservices before their phase and justification.
- ❌ Change status fields directly instead of through the state machine.
- ❌ Edit an applied Flyway migration.
- ❌ Disable a failing test to get green CI.
- ❌ Make silent assumptions: write them in `memory.md`.
