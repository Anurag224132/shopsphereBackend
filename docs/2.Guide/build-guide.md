# ShopSphere — Build Guide (Zero to Working System)

| | |
|---|---|
| **Status** | v0.1 — living document |
| **Purpose** | Get from an empty folder to a system where a customer can register, browse, add to cart, checkout and pay — **naively but working** — then test it properly |
| **Next** | `load-testing.md` (put real traffic on it) → `learning.md` (break it and fix it) |

---

## The Core Idea: Build Ugly First

The strongest temptation in a learning project is to write the *correct* version immediately — atomic locking, idempotency, caching — because you've read that you should. Resist it. You will spend three weeks building infrastructure for problems you have never seen, and you will not understand any of it.

Instead:

```
Stage A: Make it work       (ugly, naive, single-threaded thinking)   ← weeks 1-4
Stage B: Make it correct    (break it under load, then fix)           ← weeks 5-7
Stage C: Make it fast       (measure, then optimize)                  ← weeks 8-10
Stage D: Make it resilient  (survive failure)                         ← weeks 11+
```

Stage A code will be **wrong**. That is intentional and planned. You will oversell inventory, create duplicate orders and lose payments. Stage B is where you discover each of those failures *yourself*, under load, and that discovery is the entire point of the project.

So: in Stage A, do not write locking, do not write idempotency, do not add Redis. Write the obvious code.

---

# Part 0 — Environment Setup (half a day)

## 0.1 Install

| Tool | Version | Check |
|---|---|---|
| JDK | 21 | `java -version` |
| Maven | 3.9+ | `mvn -v` |
| Docker + Compose | latest | `docker compose version` |
| psql client | 15+ | `psql --version` |
| k6 | latest | `k6 version` |
| Git | any | `git --version` |

Also get a REST client — **Bruno** or Postman. You'll be making hundreds of manual requests.

## 0.2 Project folder

```bash
mkdir shopsphere && cd shopsphere
git init
mkdir -p docs load-tests scripts
# copy prd.md, architecture.md, design.md, rules.md, tasks.md, memory.md, learning.md into docs/
```

## 0.3 Start PostgreSQL

`docker-compose.yml`:
```yaml
services:
  postgres:
    image: postgres:16-alpine
    container_name: shopsphere-db
    environment:
      POSTGRES_DB: shopsphere
      POSTGRES_USER: shopsphere
      POSTGRES_PASSWORD: localdev
    ports: ["5432:5432"]
    volumes: ["pgdata:/var/lib/postgresql/data"]
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U shopsphere"]
      interval: 5s
      retries: 10
volumes:
  pgdata:
```

```bash
docker compose up -d
psql "postgresql://shopsphere:localdev@localhost:5432/shopsphere" -c "SELECT version();"
```

If that last command prints a version string, your database works. **Verify each step before moving on** — debugging five broken things at once is miserable.

## 0.4 Generate the Spring Boot project

Go to https://start.spring.io — Maven, Java 21, Spring Boot 3.3.x, and these dependencies:

`Spring Web` · `Spring Data JPA` · `PostgreSQL Driver` · `Flyway Migration` · `Spring Security` · `Validation` · `Spring Boot Actuator` · `Lombok`

Add to `pom.xml` afterwards:
```xml
<dependency>
  <groupId>io.jsonwebtoken</groupId><artifactId>jjwt-api</artifactId><version>0.12.5</version>
</dependency>
<dependency>
  <groupId>io.jsonwebtoken</groupId><artifactId>jjwt-impl</artifactId><version>0.12.5</version><scope>runtime</scope>
</dependency>
<dependency>
  <groupId>io.jsonwebtoken</groupId><artifactId>jjwt-jackson</artifactId><version>0.12.5</version><scope>runtime</scope>
</dependency>
<dependency>
  <groupId>org.springdoc</groupId><artifactId>springdoc-openapi-starter-webmvc-ui</artifactId><version>2.5.0</version>
</dependency>
<!-- test -->
<dependency>
  <groupId>org.testcontainers</groupId><artifactId>postgresql</artifactId><scope>test</scope>
</dependency>
<dependency>
  <groupId>org.springframework.boot</groupId><artifactId>spring-boot-testcontainers</artifactId><scope>test</scope>
</dependency>
<dependency>
  <groupId>org.springframework.security</groupId><artifactId>spring-security-test</artifactId><scope>test</scope>
</dependency>
```

## 0.5 Configuration

`src/main/resources/application.yml`:
```yaml
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/shopsphere
    username: shopsphere
    password: ${DB_PASSWORD:localdev}
    hikari:
      maximum-pool-size: 10        # deliberately small — you'll exhaust it later on purpose
  jpa:
    hibernate.ddl-auto: validate   # Flyway owns the schema. NEVER change this to update.
    open-in-view: false            # important: prevents lazy loading in the view layer
    properties.hibernate.format_sql: true
  flyway:
    enabled: true
app:
  jwt:
    secret: ${JWT_SECRET:dev-only-secret-change-me-at-least-32-bytes-long}
    access-token-minutes: 15
logging:
  level:
    org.hibernate.SQL: DEBUG       # turn on during development; off during load tests
management:
  endpoints.web.exposure.include: health,info,metrics,prometheus
```

Create `.env.example` (committed) and `.env` (git-ignored).

## 0.6 Package skeleton

```
com.shopsphere
├── ShopSphereApplication.java
├── common/       (errors, security utils)
├── config/       (SecurityConfig, OpenApiConfig)
├── auth/  user/  catalog/  category/  inventory/  cart/  order/  payment/
```
Each module gets `api/`, `service/`, `domain/`, `repository/`.

**Checkpoint 0:** `mvn spring-boot:run` starts, and `curl localhost:8080/actuator/health` returns `{"status":"UP"}`.

---

# Part 1 — Walking Skeleton (1 day)

Before building features, prove one request can travel the whole stack: HTTP → controller → service → repository → PostgreSQL → back.

**Step 1.** First migration, `src/main/resources/db/migration/V1__init.sql`:
```sql
CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE users (
    user_id       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name          VARCHAR(120) NOT NULL,
    email         VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    mobile_number VARCHAR(20)  NOT NULL,
    role          VARCHAR(20)  NOT NULL CHECK (role IN ('CUSTOMER','ADMIN','INVENTORY_MANAGER')),
    status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
```

**Step 2.** Run the app. Flyway applies it. Verify:
```bash
psql $DB -c "\d users"
psql $DB -c "SELECT * FROM flyway_schema_history;"
```

**Step 3.** Entity, repository, a trivial `GET /api/v1/ping` that counts users.

**Step 4.** Permit everything in security *for now*:
```java
@Bean SecurityFilterChain chain(HttpSecurity http) throws Exception {
    return http.csrf(c -> c.disable())
               .authorizeHttpRequests(a -> a.anyRequest().permitAll())
               .build();
}
```
Lock it down in Part 2.4 — not before, or you'll fight 403s while learning JPA.

**Checkpoint 1:** `curl localhost:8080/api/v1/ping` returns a count from the real database. The pipe works end to end. Commit.

---

# Part 2 — Stage A: The Naive MVP (3–4 weeks)

**The one goal:** a customer can register → log in → browse products → add to cart → checkout → pay → see their order.

Ship it ugly. Specifically, in this stage you will **deliberately not** write: locking, idempotency, caching, async, rate limiting, or reconciliation. Every one of those is a Stage B lab.

## 2.1 Schema (2 days)

Write migrations `V2`–`V5` from `design.md` §3. Put **all** constraints in from day one — they're free correctness, and you want the database catching your bugs.

```sql
-- V3__orders.sql (excerpt showing the pattern)
CREATE TABLE orders (
    order_id     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      UUID NOT NULL REFERENCES users(user_id),
    status       VARCHAR(20) NOT NULL
                 CHECK (status IN ('CREATED','PAYMENT_PENDING','CONFIRMED','SHIPPED','DELIVERED','CANCELLED')),
    currency     CHAR(3) NOT NULL DEFAULT 'INR',
    total_amount NUMERIC(12,2) NOT NULL CHECK (total_amount >= 0),
    shipping_name VARCHAR(120), shipping_phone_number VARCHAR(20),
    shipping_address_line1 VARCHAR(255), shipping_address_line2 VARCHAR(255),
    shipping_landmark VARCHAR(255), shipping_city VARCHAR(100),
    shipping_state VARCHAR(100), shipping_country VARCHAR(100), shipping_pincode VARCHAR(12),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_orders_user ON orders(user_id);

-- The two partial unique indexes that do real work
CREATE UNIQUE INDEX ux_cart_one_active ON cart(user_id) WHERE status = 'ACTIVE';
CREATE UNIQUE INDEX ux_payment_one_success ON payment(order_id) WHERE status = 'SUCCESS';
```

**How to test a migration:** drop the database, recreate, let Flyway run from scratch. Then deliberately violate each constraint in `psql` and confirm it's rejected:
```sql
INSERT INTO products (name, price, sku, status) VALUES ('X', -5, 'S1', 'ACTIVE');
-- ERROR: new row violates check constraint "products_price_check"   ← what you want to see
```

**Checkpoint 2.1:** all 14 tables exist; every constraint rejects bad data when you try it by hand.

## 2.2 Auth (3 days)

Register, login, JWT issue and validate. Order of work: `UserEntity` → `UserRepository` → `PasswordEncoder` bean (BCrypt) → `AuthService` → `JwtService` → `JwtAuthFilter` → controller.

```java
// The naive-but-correct version. Auth is one place NOT to be naive.
public AuthResponse register(RegisterRequest req) {
    if (userRepo.existsByEmail(req.email())) throw new EmailTakenException();
    User u = User.builder()
        .name(req.name()).email(req.email().toLowerCase())
        .passwordHash(encoder.encode(req.password()))
        .mobileNumber(req.mobileNumber())
        .role(Role.CUSTOMER)        // hardcoded — never from the request
        .status(Status.ACTIVE).build();
    return toResponse(userRepo.save(u));
}
```

**Manual test:**
```bash
curl -s -X POST localhost:8080/api/v1/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"name":"Asha","email":"asha@test.com","password":"Password123","mobileNumber":"+919876543210"}'

TOKEN=$(curl -s -X POST localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"asha@test.com","password":"Password123"}' | jq -r .accessToken)
echo $TOKEN
```

**Things to verify by hand right now:**
| Try this | Expect |
|---|---|
| Register the same email twice | 409 |
| Register with `"role":"ADMIN"` in the body | 201, and role is still CUSTOMER |
| Login with wrong password | 401, message identical to unknown-email |
| Call a protected endpoint with no token | 401 |
| Call with a token where you edited one character | 401 |
| `SELECT password_hash FROM users` | a BCrypt hash, never the plaintext |

**Checkpoint 2.2:** you hold a JWT that opens protected endpoints.

## 2.3 Catalog + inventory (3 days)

Admin product/category CRUD, public listing and detail. Creating a product creates its inventory row in the same transaction.

Write the reservation method **naively** — this is Lab 1's bug, planted on purpose:
```java
@Transactional
public void reserve(UUID productId, int qty) {
    Inventory inv = inventoryRepo.findByProductId(productId).orElseThrow();
    if (inv.getQuantityAvailable() < qty) throw new InsufficientStockException();
    inv.setQuantityAvailable(inv.getQuantityAvailable() - qty);
    inv.setQuantityReserved(inv.getQuantityReserved() + qty);
    inventoryRepo.save(inv);
}
```
Add a `// TODO Lab 1: this is a race condition` comment so you remember it's deliberate.

## 2.4 Turn security on (1 day)

Now replace `permitAll()`:
```java
.authorizeHttpRequests(a -> a
    .requestMatchers("/api/v1/auth/**", "/actuator/health").permitAll()
    .requestMatchers(HttpMethod.GET, "/api/v1/products/**", "/api/v1/categories/**").permitAll()
    .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
    .requestMatchers("/api/v1/inventory/**").hasAnyRole("ADMIN","INVENTORY_MANAGER")
    .anyRequest().authenticated())
```

**The check people forget:** role checks are not ownership checks. Create two customers, have A request B's order, and confirm you get 404 — not B's data. Write that test now, because it's the most common real-world API vulnerability.

## 2.5 Cart (2 days)

Get-or-create the ACTIVE cart; add/update/remove/clear. Reject inactive products.

## 2.6 Checkout (4 days) — the heart of the project

```java
@Transactional
public OrderResponse checkout(UUID userId, UUID addressId) {
    Cart cart = cartRepo.findActiveByUser(userId).orElseThrow(EmptyCartException::new);
    if (cart.getItems().isEmpty()) throw new EmptyCartException();

    Order order = new Order(); order.setUserId(userId); order.setStatus(CREATED);
    copyShippingSnapshot(order, addressRepo.findOwned(addressId, userId));

    BigDecimal total = ZERO;
    for (CartItem ci : cart.getItems()) {
        Product p = productRepo.findById(ci.getProductId()).orElseThrow();
        if (p.getStatus() != ACTIVE) throw new ProductInactiveException(p.getId());
        BigDecimal unit = p.getPrice();              // price from DB, never from the client
        BigDecimal line = unit.multiply(valueOf(ci.getQuantity()));
        order.addItem(new OrderItem(p.getId(), ci.getQuantity(), unit, line));
        total = total.add(line);
    }
    order.setTotalAmount(total);
    orderRepo.save(order);

    for (OrderItem oi : order.getItems())          // naive: no ordering, no atomicity
        inventoryService.reserve(oi.getProductId(), oi.getQuantity());

    order.setStatus(PAYMENT_PENDING);
    cart.setStatus(CHECKED_OUT);
    return toResponse(order);
}
```

Everything here is wrong in an interesting way: one big transaction, a race in the reservation, no idempotency, and lock ordering that can deadlock. **Leave it.** Each of those is a lab.

## 2.7 Payment (3 days)

A mock gateway behind an interface, so you can make it fail on command later:
```java
public interface PaymentGateway { GatewayResult charge(ChargeRequest r); }

@Component @Profile("!prod")
public class MockGateway implements PaymentGateway {
    @Value("${mock.gateway.mode:success}") String mode;   // success | fail | timeout | slow | random
    @Value("${mock.gateway.delay-ms:100}") long delay;

    public GatewayResult charge(ChargeRequest r) {
        sleep(delay);
        return switch (mode) {
            case "fail"    -> GatewayResult.failed("DECLINED");
            case "timeout" -> { sleep(30_000); yield GatewayResult.timeout(); }
            case "random"  -> ThreadLocalRandom.current().nextInt(100) < 70
                                ? GatewayResult.success(ref()) : GatewayResult.failed("DECLINED");
            default        -> GatewayResult.success(ref());
        };
    }
}
```
That config switch is your chaos-engineering tool for the rest of the project.

**Checkpoint 2.7 — the big one:** run the full flow end to end.

`scripts/smoke-test.sh`:
```bash
#!/usr/bin/env bash
set -euo pipefail
API=http://localhost:8080/api/v1
EMAIL="test$RANDOM@x.com"

curl -sf -X POST $API/auth/register -H 'Content-Type: application/json' \
  -d "{\"name\":\"T\",\"email\":\"$EMAIL\",\"password\":\"Password123\",\"mobileNumber\":\"+911111111111\"}" > /dev/null
TOKEN=$(curl -sf -X POST $API/auth/login -H 'Content-Type: application/json' \
  -d "{\"email\":\"$EMAIL\",\"password\":\"Password123\"}" | jq -r .accessToken)
AUTH="Authorization: Bearer $TOKEN"

PID=$(curl -sf "$API/products?size=1" | jq -r '.content[0].productId')
ADDR=$(curl -sf -X POST $API/users/me/addresses -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"name":"T","phoneNumber":"+911111111111","addressLine1":"1 St","city":"Agra","state":"UP","country":"IN","pincode":"282001","addressType":"HOME"}' | jq -r .addressId)

curl -sf -X POST $API/cart/items -H "$AUTH" -H 'Content-Type: application/json' \
  -d "{\"productId\":\"$PID\",\"quantity\":2}" > /dev/null
ORDER=$(curl -sf -X POST $API/orders -H "$AUTH" -H 'Content-Type: application/json' -d "{\"addressId\":\"$ADDR\"}")
OID=$(echo "$ORDER" | jq -r .orderId)
echo "Order $OID status: $(echo "$ORDER" | jq -r .status)"

PAY=$(curl -sf -X POST $API/payments -H "$AUTH" -H 'Content-Type: application/json' \
  -d "{\"orderId\":\"$OID\",\"paymentMethod\":\"UPI\"}")
echo "Payment: $(echo "$PAY" | jq -r .status)  Order: $(echo "$PAY" | jq -r .orderStatus)"

FINAL=$(curl -sf "$API/orders/$OID" -H "$AUTH" | jq -r .status)
[ "$FINAL" = "CONFIRMED" ] && echo "✅ SMOKE TEST PASSED" || { echo "❌ got $FINAL"; exit 1; }
```

Run this after every change from now on. It takes two seconds and catches most breakage.

**🎉 Stage A complete.** You have a working e-commerce backend. It is also full of bugs you cannot see yet — which is exactly the right place to be.

---

# Part 3 — Automated Tests (1 week)

Manual curl doesn't scale past about twenty scenarios. Now build the safety net that lets you refactor aggressively in Stage B.

## 3.1 The shape

```
      /\      few:  E2E / smoke          (slow, whole flow)
     /  \     some: API tests            (controller + security + DB)
    /    \    more: integration          (repo/service + real Postgres)
   /______\   many: unit                 (pure logic, no Spring)
```
Rule of thumb: **if it has business rules, unit test it. If it has SQL or security, integration test it.**

## 3.2 Base class with Testcontainers

Use a real PostgreSQL, never H2. H2 will silently accept SQL that PostgreSQL rejects and won't reproduce locking behavior at all — which is the entire subject of this project.

```java
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureMockMvc
@Testcontainers
public abstract class IntegrationTestBase {
    @Container @ServiceConnection
    static PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:16-alpine");
    // static container = started once for the whole suite, not per test
}
```

## 3.3 Test cases to write, module by module

These are the actual cases — write one test method each.

### Auth
| # | Case | Expect |
|---|---|---|
| 1 | Register valid | 201, hash stored, role CUSTOMER |
| 2 | Duplicate email | 409 |
| 3 | Invalid email / short password / missing mobile | 400 each |
| 4 | Register with `role: ADMIN` in body | role is CUSTOMER |
| 5 | Login correct | 200 + token |
| 6 | Login wrong password | 401, same body as unknown email |
| 7 | Login as BLOCKED user | 401/403 |
| 8 | Protected endpoint, no token | 401 |
| 9 | Expired token | 401 |
| 10 | Tampered signature | 401 |
| 11 | `alg: none` token | 401 |

### Products / categories
| # | Case | Expect |
|---|---|---|
| 1 | Admin creates product | 201, inventory row auto-created with qty 0 |
| 2 | Duplicate SKU | 409 |
| 3 | Negative price | 400 |
| 4 | Customer tries to create | 403 |
| 5 | Public list excludes INACTIVE | absent |
| 6 | Admin list includes INACTIVE | present |
| 7 | Pagination boundaries (`size=0`, `size=1000`) | clamped/400 |
| 8 | Filter by category, price range, sort | correct set and order |
| 9 | Get nonexistent id | 404 |

### Inventory
| # | Case | Expect |
|---|---|---|
| 1 | Add stock | available += n |
| 2 | Adjust below zero | 409, unchanged |
| 3 | Reserve within stock | available−, reserved+ |
| 4 | Reserve beyond stock | InsufficientStock |
| 5 | Release | reverses reserve |
| 6 | Commit | reserved→sold |
| 7 | Customer calls inventory API | 403 |
| 8 | **Direct SQL insert of negative stock** | constraint rejects |

### Cart
| # | Case | Expect |
|---|---|---|
| 1 | First add creates ACTIVE cart | 1 cart |
| 2 | Add same product twice | quantity merges, one row |
| 3 | Quantity 0 or −1 | 400 |
| 4 | Add INACTIVE product | 409 |
| 5 | Update quantity | reflected |
| 6 | Remove item, clear cart | empty |
| 7 | Customer A reads B's cart item | 404 |
| 8 | Two concurrent first-adds by same user | still exactly one cart (partial index) |

### Checkout — the important ones
| # | Case | Expect |
|---|---|---|
| 1 | Happy path | order PAYMENT_PENDING, stock reserved, cart CHECKED_OUT |
| 2 | Empty cart | 400, no order |
| 3 | **Price changes after adding to cart** | order uses the DB price, `order_item.unit_price` = new price |
| 4 | **Client sends `"price": 1`** | ignored entirely |
| 5 | Insufficient stock | order CANCELLED, nothing reserved |
| 6 | One of three items out of stock | **all-or-nothing**: zero reserved |
| 7 | Product deactivated between cart and checkout | 409 |
| 8 | Checkout someone else's address id | 404/403 |
| 9 | Total = Σ(unit × qty) | exact, `BigDecimal` |

### Payment
| # | Case | Expect |
|---|---|---|
| 1 | Success | payment SUCCESS, order CONFIRMED, reserved→sold |
| 2 | Failure | payment FAILED, order stays PAYMENT_PENDING, stock still reserved |
| 3 | Retry after failure | attempt_number = 2, both rows kept |
| 4 | Pay an already-CONFIRMED order | 409 |
| 5 | Pay someone else's order | 404 |
| 6 | Client sends `"amount": 1` | charged the order total |
| 7 | Two SUCCESS rows for one order | DB unique index rejects |

### State machine (pure unit tests, fast)
```java
@ParameterizedTest
@CsvSource({ "CREATED,PAYMENT_PENDING,true", "CREATED,CONFIRMED,false",
             "DELIVERED,CANCELLED,false",    "PAYMENT_PENDING,CONFIRMED,true",
             "SHIPPED,CREATED,false",        "CANCELLED,CONFIRMED,false" })
void transitions(OrderStatus from, OrderStatus to, boolean allowed) {
    assertThat(OrderStateMachine.canTransition(from, to)).isEqualTo(allowed);
}
```
Cover **all 36 pairs** (6 statuses × 6). Forbidden transitions matter more than allowed ones.

## 3.4 Your first concurrency test

This one belongs here even though the fix comes later, because it's how you'll *prove* Lab 1:

```java
@Test
void only_one_customer_gets_the_last_unit() throws Exception {
    UUID productId = seedProductWithStock(1);
    int threads = 50;
    var pool = Executors.newFixedThreadPool(threads);
    var start = new CountDownLatch(1);
    var done  = new CountDownLatch(threads);
    var successes = new AtomicInteger();

    for (int i = 0; i < threads; i++) {
        String token = registerCustomerWithCartContaining(productId, 1);
        pool.submit(() -> {
            try {
                start.await();                       // all threads fire at the same instant
                if (checkout(token).getStatus() == 201) successes.incrementAndGet();
            } catch (Exception ignored) {
            } finally { done.countDown(); }
        });
    }
    start.countDown();
    done.await(30, SECONDS);

    var inv = inventoryRepo.findByProductId(productId).orElseThrow();
    assertThat(successes.get()).isEqualTo(1);
    assertThat(inv.getQuantityAvailable()).isZero();
    assertThat(inv.getQuantityAvailable()).isNotNegative();   // this is what fails today
}
```

**Run it against your Stage A code. It will fail.** That failure — an assertion showing `-23` — is the single most instructive moment in this project. The `CountDownLatch` matters: without it, threads start staggered and the race often won't reproduce.

## 3.5 Test hygiene

- **Independent:** each test creates its own data. Never depend on test order.
- **No `Thread.sleep`:** use `CountDownLatch` or Awaitility.
- **Fixed clock:** inject `Clock` so time-based logic is testable.
- **Builders:** `TestDataFactory.customer()`, `.product().withStock(5)`.
- **Never delete a failing test** to get green CI.

**Checkpoint 3:** `mvn verify` runs everything against real PostgreSQL. Concurrency test fails (expected). Commit with a message saying so.

---

# Part 4 — Seed Realistic Data (1 day)

You cannot measure anything on 20 rows. Do this before any load test.

`scripts/seed-large.sql`:
```sql
-- 1M products
INSERT INTO products (name, description, price, sku, status, created_at, updated_at)
SELECT 'Product ' || i, 'Description for product ' || i,
       (random() * 5000 + 100)::numeric(12,2), 'SKU-' || i,
       CASE WHEN random() < 0.9 THEN 'ACTIVE' ELSE 'INACTIVE' END, now(), now()
FROM generate_series(1, 1000000) i;

-- inventory for each
INSERT INTO inventory (product_id, quantity_available, quantity_reserved, quantity_sold, created_at, updated_at)
SELECT product_id, (random() * 500)::int, 0, 0, now(), now() FROM products;

-- 200k users (all share one known BCrypt hash of 'Password123' so load tests can log in)
INSERT INTO users (name, email, password_hash, mobile_number, role, status, created_at, updated_at)
SELECT 'User ' || i, 'user' || i || '@loadtest.local',
       '$2a$10$REPLACE_WITH_A_REAL_BCRYPT_HASH',
       '+9190000' || lpad(i::text, 5, '0'), 'CUSTOMER', 'ACTIVE', now(), now()
FROM generate_series(1, 200000) i;

ANALYZE;   -- critical: without fresh statistics the planner makes terrible choices
```

Then snapshot so you can reset in seconds:
```bash
docker exec shopsphere-db pg_dump -U shopsphere shopsphere > scripts/seed-snapshot.sql
# restore later:
docker exec -i shopsphere-db psql -U shopsphere shopsphere < scripts/seed-snapshot.sql
```

**Note the timing.** Seeding 1M rows takes ~30s with `generate_series` and ~20 minutes via JPA `save()` in a loop. That difference is itself a lesson about batch operations.

---

# Part 5 — Observability Before Load (2 days)

Do this *before* load testing, or you'll watch numbers get worse with no idea why.

## 5.1 Count queries per request

The highest-value 30 lines of code in this project:
```java
@Component
public class QueryCountFilter extends OncePerRequestFilter {
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        QueryCounter.reset();
        long t0 = System.nanoTime();
        try { chain.doFilter(req, res); }
        finally {
            long ms = (System.nanoTime() - t0) / 1_000_000;
            int n = QueryCounter.get();
            if (n > 10) log.warn("N+1? {} {} → {} queries, {}ms", req.getMethod(), req.getRequestURI(), n, ms);
        }
    }
}
```
Use `datasource-proxy` to increment the counter. The first time you hit `GET /products` and see `→ 201 queries`, the concept of N+1 stops being abstract forever.

## 5.2 Metrics and dashboards

Add Prometheus + Grafana to compose:
```yaml
  prometheus:
    image: prom/prometheus
    ports: ["9090:9090"]
    volumes: ["./scripts/prometheus.yml:/etc/prometheus/prometheus.yml"]
  grafana:
    image: grafana/grafana
    ports: ["3000:3000"]
    environment: { GF_SECURITY_ADMIN_PASSWORD: admin }
```
```yaml
# scripts/prometheus.yml
global: { scrape_interval: 5s }
scrape_configs:
  - job_name: shopsphere
    metrics_path: /actuator/prometheus
    static_configs: [{ targets: ['host.docker.internal:8080'] }]
```

Import Grafana dashboard **4701** (JVM Micrometer) and build one panel set of your own:

| Panel | Query |
|---|---|
| Request rate | `sum(rate(http_server_requests_seconds_count[1m])) by (uri)` |
| p95 latency | `histogram_quantile(0.95, sum(rate(http_server_requests_seconds_bucket[1m])) by (le, uri))` |
| Error rate | `sum(rate(http_server_requests_seconds_count{status=~"5.."}[1m]))` |
| **DB pool in use** | `hikaricp_connections_active` |
| **DB pool pending** | `hikaricp_connections_pending` ← the outage early-warning |
| JVM heap | `jvm_memory_used_bytes{area="heap"}` |

Add business counters too — these tell you *what* broke, not just *that* it broke:
```java
meterRegistry.counter("shopsphere.checkout", "result", "success").increment();
meterRegistry.counter("shopsphere.checkout", "result", "out_of_stock").increment();
meterRegistry.counter("shopsphere.payment", "status", result.name()).increment();
```

## 5.3 Correlation IDs

Filter that reads or generates `X-Request-Id`, puts it in MDC, echoes it in the response, and includes it in every log line. Without this, concurrent-request logs are unreadable.

**Checkpoint 5:** Grafana shows live traffic while you run `smoke-test.sh` in a loop.

---

# Part 6 — What Comes Next

You now have: a working system, a test suite, realistic data, and visibility.

→ **`load-testing.md`** — put thousands of simulated users on it and find where it breaks.
→ **`learning.md`** — the 24 labs, now that you can actually observe failures.

**Suggested order from here:**

| Week | Do this | Doc |
|---|---|---|
| 8 | First load test; find your baseline numbers | `load-testing.md` Parts 1–3 |
| 9 | Lab 1 (oversell) + Lab 6 (duplicate orders) — fix concurrency | `learning.md` |
| 10 | Lab 7 (N+1) + Lab 8 (indexes) — fix query performance | `learning.md` |
| 11 | Lab 10 (pool exhaustion) + Lab 5 (crash recovery) | `learning.md` |
| 12 | Realistic mixed-workload and soak tests | `load-testing.md` Parts 4–6 |
| 13+ | Redis, then Kafka, then scale-out | `tasks.md` Phases 11+ |

---

## Appendix — Daily Rhythm

```bash
docker compose up -d                 # 1. infra
mvn spring-boot:run                  # 2. app
./scripts/smoke-test.sh              # 3. is it still alive?
# ... work ...
mvn verify                           # 4. before every commit
git commit -m "feat(order): ..."     # 5. small, focused
# 6. update docs/memory.md session log
```

## Appendix — When You're Stuck

| Symptom | First thing to check |
|---|---|
| App won't start | Read the **bottom** of the stack trace, not the top |
| `relation does not exist` | Flyway didn't run, or wrong database. `SELECT * FROM flyway_schema_history` |
| 403 on everything | Security config ordering; is your JWT filter registered? |
| `LazyInitializationException` | `open-in-view: false` is doing its job — fetch it properly in the service |
| Slow query | `EXPLAIN (ANALYZE, BUFFERS)` before guessing |
| Test passes alone, fails in suite | Shared state between tests |
| Works once, fails under load | **A race condition. This is Stage B territory** |
| Hibernate does something weird | Turn on `org.hibernate.SQL: DEBUG` and read the actual SQL |
