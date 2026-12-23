# ShopSphere — Product Requirements Document (PRD)

| | |
|---|---|
| **Last updated** | 2026-12-23 |
| **Source** | `ShopSphere.docx` (project requirements & design notes) + 🆕 `ShopSphere_Updated_Documentation` (**later-stage decisions added 2026-12-23**) |
| **Related docs** | `architecture.md` · `design.md` · `rules.md` · `tasks.md` · `memory.md` |

> **🆕 Later-Stage Decisions Banner (2026-12-23):** Sections marked with `🆕 [Later-stage decision — 2026-12-23]` supersede or extend the original `2026-09-21` baseline based on `ShopSphere_Updated_Documentation`: **(1)** link-based email verification via Brevo (not OTP), **(2)** unverified customers cannot log in, **(3)** separate JWT access + hashed, rotated, revocable refresh-token sessions (including `logout-all`), and **(4)** customer profile pictures stored in Cloudinary (URL + public ID in DB). This reflects the agreed plan — not a claim that repository code/migrations are already implemented.


---

## 1. Overview

ShopSphere is an e-commerce **backend platform** built to demonstrate real-world backend engineering beyond basic CRUD. Customers browse and search products, keep a cart, place and cancel orders, and pay. Admins manage users, products, categories, inventory, orders and audit information. Inventory managers monitor and manage stock.

The system starts as a **modular backend application**. Redis, Kafka, Docker, cloud infrastructure, observability and microservices are added progressively, **only when there is a clear engineering need**.

**Primary goal:** a system that stays **secure, consistent, reliable and maintainable** under concurrent use and under failure.

## 2. Goals and Non-Goals

### Goals
1. Model a realistic e-commerce domain, not a set of unrelated CRUD endpoints.
2. Secure authentication and role-based authorization (RBAC, least privilege).
3. Keep inventory correct under concurrent checkout.
4. Drive order and payment workflows through explicit states and valid transitions.
5. Handle duplicate critical requests with idempotency.
6. Use PostgreSQL for durable transactional data, with proper constraints and indexes.
7. Add Redis where caching or rate limiting gives measurable value.
8. Add Kafka for suitable asynchronous, event-driven workflows.
9. Evolve selected modules toward microservices once their boundaries are understood.
10. Containerize, automate testing and delivery (CI/CD), deploy to the cloud.
11. Add observability and finish with a scalability, reliability and failure analysis.

### Non-Goals (Proposed — confirm)
- A frontend or UI (this is a backend project; APIs are the product).
- A real payment gateway or shipping carrier integration. A simulated/mock gateway is assumed at first.
- Multi-vendor marketplace, coupons/discounts, recommendations, reviews, wishlists.
- Multi-currency. The source shows only ₹ (INR); `currency` is stored so this can grow later.

## 3. Roles

| Role | Purpose |
|---|---|
| **CUSTOMER** | Shops: browse, cart, checkout, pay, view and cancel own orders, request returns |
| **ADMIN** | Manages the platform: users, products, categories, inventory, orders, audit |
| **INVENTORY_MANAGER** | Manages stock only. Does **not** get admin permissions automatically |

Principle: **least privilege**. A customer may only access their own resources (Customer A must never read Order B).

## 4. Core Problems the System Must Solve

Each problem is a product requirement and an acceptance target.

| # | Problem | Required outcome | Acceptance signal |
|---|---|---|---|
| P1 | Two customers buy the last unit at the same time | Exactly one succeeds; no overselling | Concurrency test: N parallel checkouts on stock=1 → 1 success, N-1 clean failures, stock never < 0 |
| P2 | Payment succeeds but the server crashes | No paid order is lost or left in a wrong state | Crash-injection test: after recovery the order is `CONFIRMED` and stock is correctly sold |
| P3 | Thousands read the same product | DB is protected; data stays acceptably fresh | Load test shows reduced DB reads with Redis; behaves correctly if Redis is down |
| P4 | Price changes during checkout | Backend is authoritative; historical price preserved | Order item stores `unitPrice`; a client-sent price is ignored |
| P5 | Inventory/DB consistency | Clear rules for Available / Reserved / Sold | Invariant checks hold after every scenario |
| P6 | Duplicate checkout/payment requests | No duplicate orders or charges | Same `Idempotency-Key` replayed → same result, one order, one charge |
| P7 | Security | Auth, RBAC, hashing, validation, safe errors and logs | Security tests: forbidden access returns 403/404; no secrets or PII in logs |

## 5. Functional Requirements

Priority: **MVP** = needed for the core flow. **Later** = after MVP or tied to a later technology phase.

### 5.1 Authentication and Users
| ID | Requirement | Priority |
|---|---|---|
| FR-AUTH-1 | A user can register with name, email, password and mobile number. 🆕 **[Later-stage decision — 2026-12-23]** New accounts start with `email_verified = false` and trigger a link-based verification email via Brevo | MVP |
| FR-AUTH-2 | Only authenticated, verified, active users can use protected features. 🆕 **[Later-stage decision — 2026-12-23]** Login rejects unverified accounts (`EMAIL_NOT_VERIFIED`) and issues a short-lived JWT access token + longer-lived refresh token (suggested initial configurable values: 15 min access / 7 days refresh) | MVP |
| FR-AUTH-3 | Passwords are stored only as strong hashes | MVP |
| FR-AUTH-4 | A user can log out (current refresh-token session revoked). 🆕 **[Later-stage decision — 2026-12-23]** Also supports `logout-all` to revoke all active refresh-token sessions for the user (`memory.md` OQ-04 resolved) | MVP |
| FR-AUTH-5 | A user can change their own password with the current password; other sessions are revoked 🔶 | MVP |
| FR-AUTH-6 | A user can reset a forgotten password via a single-use, short-lived token 🔶 | MVP |
| FR-AUTH-7 | ~~Email ownership is verified before/soon after first use 🔶 (Later)~~ → **Superseded:** 🆕 **[Later-stage decision — 2026-12-23]** **Link-based email verification (not OTP)** is required **before login**. Cryptographically secure single-use token (hash stored only); Brevo sends a frontend URL; frontend submits token via `POST` (never consume on `GET` prefetch); expired/used/revoked/invalid tokens rejected; resend is rate-limited with safe non-enumerating responses | MVP *(updated)* |
| FR-USER-1 | A customer can view and update their own profile (`/users/me`) | MVP |
| FR-USER-2 | A customer can manage saved addresses (Proposed — `Address` table exists, no endpoint yet) | MVP |
| FR-USER-3 | An admin can manage users, including status ACTIVE / BLOCKED / INACTIVE | MVP |
| FR-USER-5 | Only an admin can create ADMIN or INVENTORY_MANAGER accounts; public registration always creates a CUSTOMER 🔶 | MVP |
| FR-USER-4 | Blocked/inactive users cannot log in or refresh/transact | MVP |
| FR-USER-6 | 🆕 **[Later-stage decision — 2026-12-23]** An authenticated customer can upload, replace, or remove **their own** profile picture (stored in Cloudinary; DB stores `profile_picture_url` and `profile_picture_public_id` only — no binary bytes; server-side file type & size validation) | MVP *(added)* |

### 5.2 Product Catalog and Categories
| ID | Requirement | Priority |
|---|---|---|
| FR-CAT-1 | Customers can list, search, filter and sort **active** products | MVP |
| FR-CAT-2 | Customers can view product details | MVP |
| FR-CAT-3 | Admin can create, update and deactivate/delete products | MVP |
| FR-CAT-4 | Admin can create and manage categories; a product can belong to many categories | MVP |
| FR-CAT-5 | Product listing is paginated (Proposed) | MVP |
| FR-CAT-6 | An admin can list and view **all** products and categories, including deactivated ones, and reactivate them 🔶 | MVP |
| FR-CAT-7 | Products can carry images 🔶 | Later |

### 5.3 Inventory
| ID | Requirement | Priority |
|---|---|---|
| FR-INV-1 | Inventory manager and admin can view inventory and per-product stock | MVP |
| FR-INV-2 | Inventory manager can add stock and adjust stock | MVP |
| FR-INV-3 | Inventory stays consistent under concurrent order operations | MVP |
| FR-INV-4 | Stock changes are audited (Proposed) | MVP |
| FR-INV-5 | An inventory manager can view a product's stock movement history in order to investigate issues 🔶 | MVP |
| FR-INV-6 | An inventory manager can see low-stock products and which orders hold reserved stock 🔶 | MVP |

### 5.4 Shopping Cart
| ID | Requirement | Priority |
|---|---|---|
| FR-CART-1 | A customer has one ACTIVE cart | MVP |
| FR-CART-2 | Add a product, update quantity, remove one item | MVP |
| FR-CART-3 | Clear the whole cart | MVP |
| FR-CART-4 | Inactive products cannot be added | MVP |
| FR-CART-5 | Cart data is visible only to its owner | MVP |
| FR-CART-6 | A customer can validate the cart before checkout (availability and current prices) 🔶 | MVP |

### 5.5 Orders and Checkout
| ID | Requirement | Priority |
|---|---|---|
| FR-ORD-1 | A customer can check out the active cart, which creates an order | MVP |
| FR-ORD-2 | Backend recomputes prices and total; client price is ignored | MVP |
| FR-ORD-3 | Order items store the purchase price (`unitPrice`, `totalPrice`) | MVP |
| FR-ORD-4 | Order stores a snapshot of the shipping address | MVP |
| FR-ORD-5 | Customer can list their orders and view order details | MVP |
| FR-ORD-6 | Customer can cancel an order while it is eligible (see §6) | MVP |
| FR-ORD-7 | Admin can view and manage all orders, including marking SHIPPED / DELIVERED (Proposed) | MVP |
| FR-ORD-8 | Repeating a checkout request does not create a second order | MVP |
| FR-ORD-9 | A customer can track an order: its status history with timestamps 🔶 | MVP |
| FR-ORD-10 | An admin can list and filter all orders 🔶 | MVP |

### 5.6 Payment
| ID | Requirement | Priority |
|---|---|---|
| FR-PAY-1 | A customer can pay for their own order in `PAYMENT_PENDING` | MVP |
| FR-PAY-2 | Each attempt is a separate record; failed attempts are kept | MVP |
| FR-PAY-3 | A repeated payment request does not charge twice | MVP |
| FR-PAY-4 | Supported methods: CARD, UPI, NET_BANKING, WALLET | MVP |
| FR-PAY-5 | Partial failures (crash after payment) are recovered automatically | MVP |
| FR-PAY-6 | The system accepts **signed payment webhooks** from the gateway and finalizes the order idempotently 🔶 | MVP |
| FR-PAY-7 | A customer can see the status of each payment attempt for their order 🔶 | MVP |
| FR-PAY-8 | An admin can view payments, force reconciliation, and view/retry refunds 🔶 | MVP |

### 5.7 Returns and Refunds
| ID | Requirement | Priority |
|---|---|---|
| FR-RET-1 | A customer can request a return for a DELIVERED order within the product's return window | MVP |
| FR-RET-2 | Return goes through eligibility check, request, inspection, approve/reject | MVP |
| FR-RET-3 | A refund is initiated only after a return is **approved**, or when a paid order is cancelled | MVP |
| FR-RET-4 | A customer can check return eligibility and see their own return requests 🔶 | MVP |
| FR-RET-5 | An admin can list returns, record the inspection result, and approve or reject 🔶 | MVP |
| FR-RET-6 | A customer and an admin can view refunds for an order 🔶 | MVP |

### 5.8 Notifications, Audit, Administration
| ID | Requirement | Priority |
|---|---|---|
| FR-NOT-1 | Users get notifications on: ORDER_CONFIRMED, ORDER_CANCELLED, PAYMENT_SUCCESS, PAYMENT_FAILED, ORDER_SHIPPED, ORDER_DELIVERED, REFUND_INITIATED | MVP |
| FR-NOT-2 | Notification channels: EMAIL, SMS, PUSH, IN_APP (start with IN_APP/EMAIL) | Later |
| FR-AUD-1 | Important actions are written to an audit log (who, what, entity, when, IP) | MVP |
| FR-AUD-2 | Admin can view audit information | MVP |
| FR-NOT-3 | A user can list in-app notifications and mark them read 🔶 | MVP |
| FR-ADM-1 | An admin has an operational dashboard: orders by status, stuck payments, low stock, pending returns 🔶 | Later |
| FR-OPS-1 | The service exposes health and readiness endpoints 🔶 | MVP |

## 6. Order Policy (from the source Q&A)

| Question | Decision |
|---|---|
| What does `CREATED` mean? | Customer started checkout and the backend created an order from the current cart |
| Reserve inventory before or after order creation? | **After** order creation. Reserve fails → order `CANCELLED`. Reserve succeeds → `PAYMENT_PENDING` |
| Cancel after payment? | Yes, until the order is shipped. Then release inventory and refund payment |
| Cancel after shipment? | Customer cannot. Customer can only track. **Admin** can cancel if something goes wrong |
| Cancel after delivery? | Never. Return/refund only, within the product's return policy window |
| Payment timeout? | Customer must make a new payment attempt (attempt #2, #3…) on the order |
| When is a refund created? | Only when the return is requested within the allowed period and then approved after inspection. Also when a paid order is cancelled |
| Who inspects a return? | The receiving agent at the customer's location checks whether the product was used |

Customer-cancellable states: `CREATED`, `PAYMENT_PENDING`, `CONFIRMED`. Not cancellable by customer: `SHIPPED`, `DELIVERED`. See `design.md` §7 for the full transition table.

## 7. Business Rules

### Product
- **BR-PRD-1** Every product has a unique SKU.
- **BR-PRD-2** Price must not be negative.
- **BR-PRD-3** Only ACTIVE products can be purchased.
- **BR-PRD-4** Available inventory must never be negative.

### Cart
- **BR-CRT-1** A customer has one ACTIVE cart.
- **BR-CRT-2** Cart quantity must be greater than zero.
- **BR-CRT-3** Inactive products cannot be added to a cart.
- **BR-CRT-4** Cart data belongs to its owner.

### Order
- **BR-ORD-1** An order has at least one item.
- **BR-ORD-2** The backend calculates the order total.
- **BR-ORD-3** The client cannot set the final price.
- **BR-ORD-4** An order item stores the price applicable at purchase.
- **BR-ORD-5** An order can be cancelled by the customer only in a cancellable state.
- **BR-ORD-6** An order is never `CONFIRMED` unless its inventory was successfully reserved.

### Payment
- **BR-PAY-1** A payment belongs to an order.
- **BR-PAY-2** One logical operation never produces multiple successful charges.
- **BR-PAY-3** Payment status follows valid transitions only.
- **BR-PAY-4** A failed payment never leaves an order incorrectly confirmed.

## 8. Key Use Case — Checkout

**Actor:** Customer. **Preconditions:** authenticated; active cart; cart has at least one item.

**Main flow**
1. Customer initiates checkout.
2. System validates the cart.
3. System loads authoritative product data.
4. System determines the applicable prices.
5. System validates inventory.
6. System attempts to reserve the inventory.
7. System creates/processes the order.
8. Payment is processed.
9. Order state is updated from the payment result.
10. Downstream actions run (notification, audit, events).

**Alternative flows**

| Flow | Situation | Expected behavior |
|---|---|---|
| A | Product no longer available | Reject; order not confirmed; clear error message |
| B | Quantity exceeds available stock | Reservation fails → order `CANCELLED`; nothing reserved (all-or-nothing) |
| C | Payment fails | Attempt recorded as FAILED/TIMEOUT; customer may retry; if abandoned, inventory is released and order `CANCELLED` |
| D | Duplicate checkout request | Same idempotency key returns the original result; no second order |
| E | Server crashes after payment succeeds | Recovery job finalizes the order to `CONFIRMED`; no double charge |

## 9. Non-Functional Requirements

| Area | Requirement |
|---|---|
| **Consistency** | Inventory and order/payment state are strongly consistent (ACID). Stock never negative; overselling impossible |
| **Reliability** | Every critical operation is idempotent and recoverable; no silent partial state |
| **Security** | JWT auth, RBAC, hashed passwords, request validation, secrets outside code, rate limiting on sensitive endpoints, no PII/secrets in logs, safe error messages |
| **Performance** | Targets to be set with measurement (Proposed starting point: p95 < 300 ms for catalog reads, < 800 ms for checkout at expected load) |
| **Scalability** | Stateless app instances; read scaling via cache; async work via events when introduced |
| **Maintainability** | Modular boundaries, clear layering, documented decisions, automated tests |
| **Observability** | Structured logs, correlation IDs, metrics, health checks, tracing (phased) |
| **Testability** | Concurrency, idempotency and failure scenarios each have automated tests |
| **Portability** | Runs identically locally and in CI through containers |

## 10. Technology Introduction Rule

Every technology follows: **Problem → possible solutions → trade-offs → chosen solution → implementation.** No technology is added just to lengthen the stack. The planned order is in `tasks.md`; decisions are tracked in `memory.md`.

## 11. Scope by Release

| Release | Contents |
|---|---|
| **MVP (Phases 0–9)** | Auth, users, catalog, categories, inventory, cart, checkout, payment, cancellation, returns/refunds, notifications (basic), audit |
| **Hardening (Phase 10)** | Concurrency, idempotency and failure test suite |
| **Scale-out (Phases 11–17)** | Redis, Kafka, Docker/CI-CD, cloud, observability, microservices evolution, final analysis |

## 12. Open Questions

Tracked in `memory.md` under **Open Questions** (the source document leaves several policy gaps, such as reservation timeout, retry limits, and refund tracking).

---

## 13. 🆕 Later-Stage Update Addendum (2026-12-23)

> **Decision taken at a later stage** (recorded from `ShopSphere_Updated_Documentation`, 2026-12-23). The existing catalog, cart, inventory, order, payment, notification, admin, and audit requirements remain in force.

### 13.1 Link-based email verification (replaces earlier "Later / optional" status)
- New accounts are created with `email_verified = false`.
- A cryptographically secure, single-use, expiring verification token is generated; **only its hash** is persisted.
- **Brevo** sends a verification email containing a **frontend verification URL**.
- **Link handling:** Opening the URL with `GET` must **not** consume the token (email security scanners may prefetch links). The frontend page submits the token to the backend via **`POST`**.
- **User-visible outcomes:**
  - Registration: account created; verification email requested/sent.
  - Login before verification: rejected with a stable error indicating email verification is required (no tokens issued).
  - Verification success: `email_verified = true`, token consumed; user can then log in.
  - Invalid / expired / used / revoked token: rejected; user can request a replacement link (rate-limited, safe response behavior).

### 13.2 JWT access & refresh-token session lifecycle
- Separate short-lived **access token** (suggested configurable default: 15 min) for protected API authorization and longer-lived **refresh token** (suggested configurable default: 7 days) used only to obtain a new token pair.
- Refresh tokens are tracked per session/device, stored as **hashes**, **rotated** on successful refresh (old token invalidated), and **revocable**.
- `logout` revokes the current session; `logout-all` revokes all active sessions for the user.
- Blocked/inactive users cannot create or refresh an authenticated session.

### 13.3 Profile-picture management (new scope)
- Authenticated customers can upload, replace, or delete **only their own** profile picture via self-service endpoints.
- Images are stored in **Cloudinary**; PostgreSQL stores `profile_picture_url` and `profile_picture_public_id` (no binary image bytes).
- Backend validates file type and size before upload.

### 13.4 Explicitly out of scope for this update
- OTP-based email verification.
- Storing image bytes in PostgreSQL.
- Building a separate authentication microservice.
- Introducing Kafka or Redis solely for these features.
- Social login, MFA, and additional account recovery workflows unless separately approved.
