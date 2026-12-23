# ShopSphere — Learning Labs (Break It, Then Fix It)

| | |
|---|---|
| **Status** | v0.1 — living document |
| **Purpose** | Turn each production concept into an experiment you run yourself: build the naive version, break it, watch it fail, then fix it and prove the fix |
| **Related** | `tasks.md` (what to build) · `architecture.md` (why) · `memory.md` §9 (where to record what you learned) |

---

## 0. How to Use This Guide

Every lab has the same shape:

> **Goal** → **Build the naive version** → **Break it** → **What you should see** → **Why it happens** → **Fix it** → **Prove the fix** → **What you actually learned**

Three rules that make the difference between doing labs and learning from them:

1. **Never skip the naive version.** If you implement the correct solution first, you learn a pattern. If you implement the broken one first and watch it fail, you learn a *principle*. The failure is the lesson; the fix is just the ending.
2. **Always measure before and after.** A number before and a number after. "It feels faster" is not a result. Write both numbers in `memory.md` §9.
3. **One variable at a time.** If you add an index *and* a cache *and* a connection-pool change, you have learned nothing about any of them.

### The thing that will block you first: data volume

**You cannot learn performance with 20 rows.** PostgreSQL will happily sequential-scan 20 rows faster than it can use an index, so every "optimization" you make on a toy dataset will look useless or even harmful, and you'll conclude the concept is fake.

Before Lab 3, write a seeder that generates **1,000,000 products, 200,000 users and 2,000,000 orders**. Do it once, keep it as a script, and take a database dump so you can restore in seconds rather than re-seeding for twenty minutes.

```sql
-- Fast bulk seed, far faster than 1M INSERTs from Java
INSERT INTO products (product_id, name, price, sku, status, created_at, updated_at)
SELECT gen_random_uuid(),
       'Product ' || i,
       (random() * 5000)::numeric(12,2),
       'SKU-' || i,
       CASE WHEN random() < 0.9 THEN 'ACTIVE' ELSE 'INACTIVE' END,
       now(), now()
FROM generate_series(1, 1000000) AS i;
```

Realistic distribution matters too. Real traffic is **not uniform**: 1% of your products get 50% of the views. If you seed uniform random access, your cache hit ratio will look terrible and you'll wrongly conclude caching doesn't help. Use a Zipf/power-law distribution in your load tests.

### Your toolbox

| Purpose | Tool |
|---|---|
| Load generation | **k6** (JS, easiest to start) or Gatling |
| Query analysis | `EXPLAIN (ANALYZE, BUFFERS)`, `pg_stat_statements` |
| SQL visibility | Hibernate SQL logging + **datasource-proxy** (counts queries per request) |
| Metrics | Micrometer → Prometheus → Grafana |
| Tracing | OpenTelemetry + Jaeger |
| Profiling | **async-profiler** (flame graphs), JFR |
| DB load | `pg_top`, `pg_stat_activity` |
| Chaos | `kill -9`, `docker pause`, `tc netem` for latency injection, Toxiproxy |

### Discipline: the performance loop

```
Measure baseline → Form a hypothesis → Change ONE thing → Measure again
   → Did it help? Keep it. Did it not? REVERT IT and write down why.
```

Reverting failed optimizations is the habit that separates engineers from cargo cultists. Most "optimizations" don't help, and keeping them all leaves you with a complicated system that is no faster.

---

# Tier 1 — Correctness Under Concurrency
*Do these in Phases 4–7. Nothing else matters until these pass.*

## Lab 1 — Make your system oversell
**Goal:** feel the race condition that the whole project exists to prevent.
**Phase:** 4 · **Difficulty:** ★☆☆ · **The single most important lab here.**

**Build the naive version**
```java
@Transactional
public void reserve(UUID productId, int qty) {
    Inventory inv = repo.findByProductId(productId);   // read
    if (inv.getQuantityAvailable() >= qty) {           // check
        inv.setQuantityAvailable(inv.getQuantityAvailable() - qty);  // modify
        repo.save(inv);                                // write
    } else throw new InsufficientStockException();
}
```
This looks correct. It reads, checks, then writes. It is wrong.

**Break it**
```javascript
// k6: 200 virtual users, all buying the last unit at once
import http from 'k6/http';
export const options = { vus: 200, iterations: 200 };
export default function () {
  http.post('http://localhost:8080/api/v1/orders',
    JSON.stringify({ addressId: __ENV.ADDR }),
    { headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${__ENV.TOKEN}` } });
}
```
Set `quantity_available = 1` first. Then:
```sql
SELECT quantity_available FROM inventory WHERE product_id = '...';
SELECT count(*) FROM orders WHERE status <> 'CANCELLED';
```

**What you should see:** stock at something like **-37**, and dozens of confirmed orders for one unit. Not one extra order — *dozens*. That gap between "I expected maybe one bug" and "37 customers are getting refund emails" is the lesson.

**Why:** the read-check-write is three separate operations. Between your read and your write, 199 other threads did the same read. Every one of them saw `available = 1` and every one decided yes. `@Transactional` did **not** save you: the default `READ COMMITTED` isolation permits exactly this.

**Fix it** — make the check and the write a single atomic statement, and let the database enforce the invariant:
```java
int rows = jdbc.update("""
    UPDATE inventory
       SET quantity_available = quantity_available - :q,
           quantity_reserved  = quantity_reserved  + :q
     WHERE product_id = :pid AND quantity_available >= :q
    """, params);
if (rows == 0) throw new InsufficientStockException();
```
Plus `CHECK (quantity_available >= 0)` as a backstop.

**Prove it:** re-run. Exactly 1 success, 199 clean `409`s, stock at 0.

**What you learned:** "read, check, then write" is not atomic no matter how many `@Transactional` annotations you add. The row lock taken by `UPDATE ... WHERE` is what serializes the writers. The database is your last line of defense, so put the constraint there even when the code is correct.

---

## Lab 2 — Compare all four concurrency strategies
**Goal:** stop guessing which locking approach to use.
**Phase:** 4 · **Difficulty:** ★★☆

Implement the reservation **four ways** behind the same interface: atomic conditional UPDATE, pessimistic (`SELECT ... FOR UPDATE`), optimistic (`@Version` + retry), and `SERIALIZABLE` isolation with retry.

Run the same 200-user test against each and fill in this table yourself:

| Strategy | Correct? | Throughput (req/s) | p99 latency | Retries/failures | Code complexity |
|---|---|---|---|---|---|
| Atomic UPDATE | | | | | |
| Pessimistic lock | | | | | |
| Optimistic lock | | | | | |
| SERIALIZABLE | | | | | |

**What you should see:** all four are *correct*. They differ enormously in cost. Optimistic locking will show a brutal retry storm on a single hot row — possibly 90% of attempts failing and retrying — because every retry re-collides. That is the key insight: **optimistic locking is for low-contention data, and "the last unit of a popular product" is the highest-contention data in the system.**

**What you learned:** you now have a real, measured answer for design decision D-003 instead of an opinion. Record the numbers in `memory.md`. This is also an excellent thing to be able to discuss in an interview.

---

## Lab 3 — Cause a deadlock, on purpose
**Goal:** understand lock ordering.
**Phase:** 4 · **Difficulty:** ★★☆

**Break it:** two concurrent orders, one containing items `[A, B]` and the other `[B, A]`. Reserve them in the order the items arrive in the request.

**What you should see:**
```
ERROR: deadlock detected
DETAIL: Process 1234 waits for ShareLock on transaction 5678; blocked by process 5679.
```
PostgreSQL detects the cycle after `deadlock_timeout` (default 1s) and kills one transaction. Note the *latency* cost: that customer waited a full second to get an error.

**Why:** order 1 holds A and wants B. Order 2 holds B and wants A. Neither can proceed.

**Fix:** always acquire locks in a globally consistent order — sort items by `product_id` before reserving. A cycle becomes impossible.

**What you learned:** deadlocks aren't random; they're a cycle in the lock graph, and sorting removes the cycle. Also: your retry logic must distinguish a deadlock (retryable) from a business failure (not retryable).

---

## Lab 4 — Watch isolation levels behave differently
**Goal:** understand what `READ COMMITTED` actually promises.
**Phase:** 4 · **Difficulty:** ★★☆

Open two `psql` sessions side by side. Run the classic anomalies at each isolation level: non-repeatable read, phantom read, lost update, write skew.

```sql
-- Session 1                          -- Session 2
BEGIN;                                BEGIN;
SELECT quantity_available             
  FROM inventory WHERE ...;  -- 10
                                      UPDATE inventory SET quantity_available = 5 WHERE ...;
                                      COMMIT;
SELECT quantity_available
  FROM inventory WHERE ...;  -- 5 at READ COMMITTED, still 10 at REPEATABLE READ
```

Then reproduce **write skew** (the one `REPEATABLE READ` does *not* prevent in PostgreSQL but `SERIALIZABLE` does) and watch `SERIALIZABLE` throw `could not serialize access due to read/write dependencies`.

**What you learned:** isolation levels are a menu of guarantees with costs, not a difficulty setting. And critically: **higher isolation means your application must handle serialization failures and retry.** Most people who say "just use SERIALIZABLE" have never written that retry loop.

---

## Lab 5 — Kill the server mid-payment
**Goal:** live through the crash your document is most worried about.
**Phase:** 7 · **Difficulty:** ★★★

**Break it:** in your mock gateway, after returning success, `System.exit(1)` — or better, `kill -9` the process from another terminal while a payment is in flight. Do it at three different points: after the gateway call but before the DB write; after the DB write but before the commit; after commit but before the notification.

**What you should see:** a customer who has been charged and an order sitting in `PAYMENT_PENDING` forever. Money taken, nothing delivered. Now go look at the database and try to figure out, *from the data alone*, whether that customer paid. If your schema can't tell you, that's a schema bug — and it's why `payment` rows are written *before* the gateway call.

**Fix:** the two safety nets from `architecture.md` §7.2 — the reconciliation job (pull) and the webhook (push). Make the finalize transaction idempotent so both can run.

**Prove it:** run the crash test 50 times at random points in the flow. After recovery, assert every paid order is `CONFIRMED` exactly once and no order is charged twice.

**What you learned:** distributed systems fail *between* your steps, not during them. Any two operations that aren't in the same transaction can be interrupted. Write the durable record before the irreversible action.

---

## Lab 6 — Double-click checkout
**Goal:** see why idempotency isn't optional.
**Phase:** 6 · **Difficulty:** ★★☆

**Break it:** fire two identical checkout requests simultaneously with the same idempotency key. Then try to implement idempotency the obvious wrong way:
```java
if (repo.existsByKey(key)) return stored();   // check
repo.save(new IdempotencyRecord(key, ...));   // then act  ← race lives here
```

**What you should see:** two orders. You have just recreated Lab 1's bug in a different costume. The check-then-act pattern is the same race every time.

**Fix:** insert first, let the **unique constraint** decide the winner:
```java
try {
    repo.insert(new IdempotencyRecord(key, requestHash));  // UNIQUE (user_id, scope, key)
} catch (DuplicateKeyException e) {
    return waitForOrReturnStored(key);
}
```

**What you learned:** in concurrent code, "check if it exists, then create it" is always a race. The database's unique constraint is the only arbiter that actually works. This is the same lesson as Lab 1 — notice the pattern repeating.

---

# Tier 2 — Query and Database Performance
*Phases 3–10. This is where the vast majority of your latency lives.*

## Lab 7 — Find your N+1 queries
**Goal:** discover that one HTTP request is firing 201 SQL queries.
**Phase:** 3 · **Difficulty:** ★☆☆ · **Highest effort-to-payoff ratio in this guide.**

**Build the naive version:** `GET /products` that loads products, then for each one touches `product.getCategories()` (lazy). Add datasource-proxy to count queries per request, and log any request exceeding 10.

**What you should see:**
```
GET /api/v1/products?size=100 → 201 queries, 890ms
```
One for the products, one per product for categories, one per product for inventory. Each query is only 2ms, which is why nobody notices in code review — but 201 × 2ms + 201 round trips is your whole latency budget.

**Fix:** fetch joins, `@EntityGraph`, `@BatchSize`, or a flat DTO projection. For read-heavy list endpoints, a hand-written projection query is usually the right answer.

**Prove it:** 201 queries → 2. 890ms → 45ms.

**What you learned:** ORMs hide the query count, and query *count* often matters more than query *speed*. Add the per-request query counter permanently and fail your tests if an endpoint exceeds a threshold — this is the single most effective performance regression test you can write.

---

## Lab 8 — Read a query plan and add the right index
**Goal:** stop adding indexes by superstition.
**Phase:** 3 · **Difficulty:** ★★☆ · Requires the 1M-row seed.

```sql
EXPLAIN (ANALYZE, BUFFERS)
SELECT * FROM products WHERE status = 'ACTIVE' AND name ILIKE '%phone%'
ORDER BY price LIMIT 20;
```

**What you should see:** `Seq Scan on products (cost=... rows=1000000) (actual time=1243ms)` plus an external merge sort spilling to disk.

Now experiment deliberately:
- Add `idx_products_status` alone. Barely helps — 90% of rows are ACTIVE, so **selectivity is poor**.
- Add a composite `(status, price)`. Now the sort disappears. Notice that column **order** matters: `(price, status)` won't serve this query the same way.
- Try the `ILIKE '%phone%'` — discover that a leading wildcard **cannot use a B-tree index at all**, and that you need a `pg_trgm` GIN index or full-text search.
- Add an index to a write-heavy table and measure the **insert** slowdown. Indexes aren't free.

**What you learned:** to read `EXPLAIN ANALYZE` (estimated vs actual rows is where lies live), that index selectivity determines usefulness, that composite column order encodes which queries it can serve, and that every index taxes every write.

---

## Lab 9 — Break pagination at page 10,000
**Goal:** understand why `OFFSET` is a trap.
**Phase:** 3 · **Difficulty:** ★★☆

```sql
EXPLAIN ANALYZE SELECT * FROM products ORDER BY created_at LIMIT 20 OFFSET 200000;
```

**What you should see:** page 1 is 2ms; page 10,000 is 1,800ms. `OFFSET` doesn't skip rows — the database **fetches and discards all 200,000** of them.

**Fix:** keyset (cursor) pagination — `WHERE (created_at, id) < (:lastCreatedAt, :lastId) ORDER BY created_at DESC, id DESC LIMIT 20`. Constant time at any depth.

**What you learned:** the trade-off is real (you lose "jump to page 500"), which is why infinite-scroll APIs use cursors and admin tables use offsets. Also: a `COUNT(*)` for `totalPages` on a large filtered table is often slower than the page query itself.

---

## Lab 10 — Exhaust your connection pool
**Goal:** understand the most common production outage in Spring apps.
**Phase:** 7 · **Difficulty:** ★★☆

**Break it:** make your mock payment gateway take 3 seconds, and call it **inside** the `@Transactional` method. Set HikariCP to 10 connections. Send 50 concurrent checkouts.

**What you should see:** total collapse. `HikariPool-1 - Connection is not available, request timed out after 30000ms`. Not just checkout — **every endpoint in the application dies**, including the product listing that doesn't need the gateway at all.

**Why:** each in-flight payment holds a DB connection for 3 seconds while doing nothing but waiting on a socket. Ten requests consume the entire pool. This is **resource starvation cascading into total failure**.

**Fix:** never hold a transaction across a network call. Restructure: commit the payment attempt (TX-A) → release the connection → call the gateway → open a new transaction (TX-B) for the result. This is exactly why `architecture.md` §7.2 splits the payment into two transactions — now you know it's not academic neatness.

**Prove it:** re-run. Throughput scales with the gateway's concurrency, not your pool size, and other endpoints stay healthy.

**What you learned:** pool sizing, that a slow dependency becomes a total outage without isolation, and why "just increase the pool to 200" is the wrong fix (your database has its own connection limit and each connection costs memory). Then read about **bulkheads** — separate pools so one slow dependency can't starve everything.

---

## Lab 11 — Find the queries actually hurting you
**Goal:** optimize based on evidence, not guesses.
**Phase:** 10 · **Difficulty:** ★☆☆

Enable `pg_stat_statements`, run a realistic mixed load for 30 minutes, then:
```sql
SELECT calls, mean_exec_time, total_exec_time, query
FROM pg_stat_statements ORDER BY total_exec_time DESC LIMIT 20;
```

**What you should see:** the top entry by *total* time is usually a fast query called constantly, not the slow one you were worried about. A 5ms query called 100,000 times costs far more than a 2-second report run twice.

**What you learned:** `total_time = mean × calls` is the metric that matters. Optimize by total cost. This one query reorients how you think about performance work.

---

# Tier 3 — Caching
*Phase 11. Only after Tier 2 — caching a bad query just caches the badness.*

## Lab 12 — Prove you need Redis before adding it
**Goal:** practice the discipline from `rules.md` §13.
**Phase:** 11 · **Difficulty:** ★★☆

**Baseline first.** Load-test `GET /products/{id}` with a Zipf distribution. Record: throughput, p50/p95/p99, DB CPU, and DB queries/sec. **Write these down.** You cannot claim an improvement without a before.

Now add cache-aside Redis. Re-measure the same five numbers.

**What you should see:** DB CPU dropping from ~85% to ~10%, p99 improving several-fold — *if* your access pattern is skewed. If you load-test with uniform random product IDs across 1M products, your hit ratio will be near zero and Redis will make things **slower** (you pay a cache lookup and still hit the DB). Run both distributions and see the difference yourself.

**What you learned:** caching helps in proportion to access skew and read/write ratio. This is why "add a cache" is not universally good advice, and why you baseline first.

---

## Lab 13 — Serve a customer a stale price
**Goal:** feel cache invalidation.
**Phase:** 11 · **Difficulty:** ★★☆

**Break it:** cache the product with a 10-minute TTL, then update its price via the admin API. Fetch it. Stale price for 10 minutes. Now attempt checkout with that stale price in hand.

**What you should see:** the listing shows ₹1,000, the order charges ₹1,200. The customer is angry and technically you're right.

This teaches the real rule: it's fine for *browsing* to be slightly stale, but **checkout must never read the price from cache.** Your design already says this (`architecture.md` §12) — now you've felt why. The customer-facing fix isn't "invalidate faster", it's showing a clear price-changed notice at checkout (OQ-06).

Then try to invalidate *correctly* and discover the hard cases: which keys hold this product? The detail key, but also every listing page and every category page containing it. Now you understand why people reach for cache tags, versioned keys, or short TTLs instead of precise invalidation.

**What you learned:** invalidation is hard not because deleting a key is hard, but because *knowing which keys* is hard. And that the right answer is often "shorter TTL plus never cache the authoritative path," not "smarter invalidation."

---

## Lab 14 — Trigger a cache stampede
**Goal:** see a cache *cause* an outage.
**Phase:** 11 · **Difficulty:** ★★★

**Break it:** cache one very hot product. Put 1,000 concurrent readers on it. Then delete the key (or let the TTL expire) while the load is running.

**What you should see:** a DB spike as 1,000 requests simultaneously miss and all run the same query — potentially worse than having no cache at all. Now imagine 10,000 keys expiring at the same second because you populated them all during a deploy with identical TTLs.

**Fix:** TTL jitter (`ttl + random(0, 10%)`) so expiries spread out, plus single-flight/lock so exactly one thread repopulates while the rest wait or serve stale.

**What you learned:** caches change failure modes rather than just improving speed, and synchronized expiry is a self-inflicted DDoS. Also learn the related term: *cache penetration* (repeated misses for keys that don't exist) and its fix, negative caching.

---

## Lab 15 — Kill Redis during a load test
**Goal:** understand fail-open vs fail-closed.
**Phase:** 11 · **Difficulty:** ★★☆

**Break it:** `docker pause redis` mid-test.

**What you should see (if you were naive):** every request fails. You added a cache to make the site faster and accidentally made Redis a **single point of failure** for a system that has a perfectly good database sitting right there.

Then make it worse in an instructive way: `docker pause` (hang) rather than `docker stop` (refuse). With no timeout configured, your threads block forever. Hanging dependencies are far more dangerous than dead ones — a dead one fails fast.

**Fix:** aggressive timeouts (50ms), catch-and-fall-through to the DB, circuit breaker so you stop trying for a while.

**What you learned:** every dependency needs a timeout and a defined failure behavior. Classify each one: is it *required* (database) or *optional* (cache)? Optional dependencies must degrade, never fail.

---

# Tier 4 — Asynchrony and Events
*Phase 12.*

## Lab 16 — Lose an event with a dual write
**Goal:** understand why the outbox pattern exists.
**Phase:** 12 · **Difficulty:** ★★★

**Build the naive version:**
```java
@Transactional
public void confirm(Order o) {
    orderRepo.save(o);                       // DB commit
    kafka.send("order-confirmed", event);    // then publish
}
```

**Break it:** `docker pause kafka` (or kill the app between the two lines).

**What you should see:** the order is confirmed in the database and the customer never gets a notification. Now try the other order — publish first, then save — and discover you can send a notification for an order that was never committed. **There is no ordering of two systems that makes this safe.**

**Fix:** the transactional outbox. Write the event into an `outbox` table *inside the same DB transaction*, and let a separate relay publish it. One atomic commit, no dual write.

Then break the fix: make the relay publish the same event twice (it will — at-least-once delivery is the norm) and watch the customer get two emails. Fix that with idempotent consumers keyed on event id.

**What you learned:** the dual-write problem, why "just use a transaction" doesn't extend across systems, at-least-once vs exactly-once delivery, and that **idempotent consumers are mandatory**, not a nicety.

---

## Lab 17 — Move slow work out of the request path
**Goal:** see latency drop by doing less, not by going faster.
**Phase:** 12 · **Difficulty:** ★★☆

Measure checkout p99 with a synchronous email send that takes 2s. Then move it to the outbox/Kafka path and measure again.

**What you should see:** p99 falling from ~2,400ms to ~180ms without optimizing a single line of business logic.

Then ask the harder question this raises: what does the customer see now if the email later fails? Design the answer (retry, dead-letter, a visible notification status) rather than pretending it can't happen.

**What you learned:** the fastest work is work you don't do in the request. Also the cost: async turns a synchronous failure into an invisible one, which is why you need dead-letter queues and monitoring.

---

# Tier 5 — Scaling Out
*Phases 13–15. This is where "it worked on one instance" stops being true.*

## Lab 18 — Run three instances and watch things break
**Goal:** discover hidden single-instance assumptions.
**Phase:** 13 · **Difficulty:** ★★★ · **The most eye-opening lab in Tier 5.**

Scale to 3 instances behind nginx. Change nothing else. Then hunt for what broke:

1. **Your `@Scheduled` reconciliation job now runs 3×** — simultaneously, on the same rows. Watch it double-process. *Fix:* `FOR UPDATE SKIP LOCKED`, or a distributed lock (ShedLock).
2. **Your in-memory rate limiter allows 3× the limit** — each instance counts separately. *Fix:* Redis-backed counter.
3. **Any in-memory cache is now inconsistent** — instance A has the old price, B has the new one, and the customer sees it flip on refresh. *Fix:* shared cache, or accept and bound the staleness.
4. **Any in-memory state** (idempotency map, session data) is broken.

**What you should see:** logs from all three instances processing order #1001 at the same moment.

**What you learned:** "stateless service" is a discipline, not a default. Every piece of in-memory state is a bug waiting for your second instance. This lab is why the architecture insists on DB-backed idempotency and locks.

---

## Lab 19 — Add a read replica and break read-your-writes
**Goal:** feel replication lag.
**Phase:** 14 · **Difficulty:** ★★★

Add a PostgreSQL read replica; route `GET` traffic to it. Then add artificial lag (or just load the primary heavily).

**What you should see:** a customer places an order, gets redirected to "my orders", and **their order isn't there.** They panic and order again. You have now created duplicate orders through a *performance optimization*.

**Fix:** route reads that must be fresh (anything right after a write by the same user) to the primary; only route genuinely tolerant reads (catalog browsing) to the replica.

**What you learned:** read replicas trade consistency for throughput, and the boundary must be decided **per query**, by what the user expects — not globally by a config switch.

---

## Lab 20 — Cause a cascading failure, then stop it
**Goal:** understand circuit breakers by needing one.
**Phase:** 15 · **Difficulty:** ★★★

**Break it:** make the payment gateway respond in 30 seconds (not fail — just be *slow*) using Toxiproxy or `tc netem`. Run normal traffic.

**What you should see:** threads pile up waiting, the thread pool fills, the connection pool fills, health checks start timing out, the load balancer marks instances unhealthy and removes them, remaining traffic concentrates on the survivors, and they fall over too. **One slow dependency took down the entire platform.**

**Fix, in layers:**
- **Timeouts** — bound every external call (this alone prevents most of it).
- **Circuit breaker** (Resilience4j) — after N failures, fail fast for 30s instead of queueing.
- **Bulkhead** — a separate, limited thread pool for gateway calls so they can't consume everything.
- **Graceful degradation** — accept the order in `PAYMENT_PENDING` and tell the customer to retry, rather than erroring out.

**What you learned:** slow is worse than down. Timeouts are the most valuable resilience tool and the most commonly forgotten one. Practice writing "what happens when this dependency is slow?" for every external call in the system.

---

## Lab 21 — Answer "why was checkout slow at 3pm?"
**Goal:** discover that logs alone can't answer real questions.
**Phase:** 15 · **Difficulty:** ★★☆

Create an intermittent slowdown (a background job hammering the DB every 5 minutes). Now, using only your current logs, try to determine which component caused it.

**What you should see:** you can't. You have a "checkout took 4s" log line and no idea which of the eight steps consumed it.

**Fix:** correlation IDs on every log line, per-step timing, OpenTelemetry traces. Then look at a flame graph or a trace waterfall and see the answer in five seconds.

Also learn to read percentiles properly: **p99 is not "the slow edge case"** — with 20 backend calls per page, most page loads touch at least one p99 response. And **never average percentiles across instances**; that number is mathematically meaningless.

**What you learned:** observability is a design requirement, not a dashboard you add at the end. The question "why was this request slow?" must be answerable *by construction*.

---

# Tier 6 — Production Operations

## Lab 22 — Deploy a schema change with zero downtime
**Goal:** learn expand/contract.
**Phase:** 13 · **Difficulty:** ★★★

**Break it:** add a `NOT NULL` column to `orders` and deploy while traffic is running with the old version still live.

**What you should see:** the old instances crash inserting rows without the new column, or the migration takes an `ACCESS EXCLUSIVE` lock and blocks every query on the table.

**Fix — expand/contract, in four deploys:**
1. Add the column as nullable with a default. (Expand.)
2. Deploy code that writes both old and new.
3. Backfill existing rows in batches.
4. Deploy code that reads only the new; then drop the old and add `NOT NULL`. (Contract.)

Also learn which PostgreSQL DDL takes which lock, and `CREATE INDEX CONCURRENTLY`.

**What you learned:** in production, a schema change is a sequence of *backwards-compatible* deploys, never a single migration. This is one of the clearest dividing lines between hobby projects and production systems.

---

## Lab 23 — Attack your own API
**Goal:** find your own security holes before someone else does.
**Phase:** 10 · **Difficulty:** ★★☆

Work down this list with `curl` and Burp Suite, and write a permanent test for each:

- **IDOR:** log in as customer A, request customer B's order by ID. Try every customer-scoped endpoint. *This is the single most common real-world API vulnerability.*
- **JWT `alg: none`:** craft a token with the algorithm set to `none` and see if your validator accepts it.
- **Mass assignment:** send `{"role": "ADMIN"}` to `PATCH /users/me` and to registration.
- **Price tampering:** send `{"price": 1}` in checkout.
- **Rate limit bypass:** does changing the `X-Forwarded-For` header reset your limiter?
- **Enumeration:** does a failed login distinguish "unknown email" from "wrong password"? Does the timing?
- **Negative/overflow values:** quantity `-5` (does it *credit* the customer?), quantity `2147483647`.
- **Log leakage:** grep your logs for passwords, tokens and full card numbers.

**What you learned:** authorization bugs are logic bugs, not framework bugs — no library prevents "I forgot to check ownership." Every one of these becomes a regression test.

---

## Lab 24 — Establish a performance budget
**Goal:** know when you're done optimizing.
**Phase:** 10 and ongoing · **Difficulty:** ★★☆

Set explicit targets and enforce them in CI:

| Endpoint | p95 | p99 | Throughput |
|---|---|---|---|
| `GET /products` | 100ms | 250ms | 2,000 req/s |
| `GET /products/{id}` | 50ms | 120ms | 5,000 req/s |
| `POST /orders` | 300ms | 800ms | 200 req/s |
| `POST /payments` | 500ms | 1,500ms | 200 req/s |

Then learn to load-test honestly:
- Run a **soak test** (2+ hours) — memory leaks and connection leaks only show up over time.
- Watch for **coordinated omission**: most load tools under-report latency by waiting for slow responses before sending the next request. Use k6's `constant-arrival-rate` executor, which sends at a fixed rate regardless.
- Apply **Little's Law**: `concurrency = throughput × latency`. If you want 1,000 req/s at 100ms, you need 100 concurrent requests in flight. This tells you your pool sizes aren't arbitrary.

**What you learned:** "fast" is meaningless; a budget is measurable. And a performance test in CI is the only thing that stops slow regressions from accumulating.

---

# The Order I'd Actually Do This In

You asked not to do everything at once. Here's the sequencing, and the reasoning behind it:

| Stage | Labs | Why now |
|---|---|---|
| **1. Correctness** | 1, 6, 3, 5 | A fast system that oversells is worthless. Lab 1 first, always. |
| **2. Visibility** | 7, 11, 21 (basic) | You cannot optimize what you cannot see. Query counting pays for itself immediately. |
| **3. Query performance** | 8, 9, 10 | 80% of your latency is here. Most projects skip straight to caching and never fix it. |
| **4. Caching** | 12, 13, 14, 15 | Only after 3. Caching a bad query hides a bad query. |
| **5. Async** | 17, 16 | Remove slow work from the request path. |
| **6. Scale out** | 18, 19 | Where single-instance assumptions die. |
| **7. Resilience** | 20, 15 | Survive slow and failing dependencies. |
| **8. Operations** | 22, 23, 24 | What makes it actually production-grade. |
| **9. Deep dives** | 2, 4 | Excellent once you have the intuition; confusing before. |

**A realistic caution about "very heavy traffic":** a single well-built Spring Boot instance on a decent machine handles a few thousand requests per second for cached reads, and your database will be the bottleneck long before your application code is. Almost every latency win you find will be in the database layer — query shape, indexes, N+1, connection handling — not in framework tuning. So if you're short on time, **Tier 2 is worth more than everything else combined.**

Also worth knowing: you will likely reach "good enough for realistic traffic" around Lab 12, and everything after that is about *failure* rather than *speed*. That's not a detour — handling failure is what "production-level" actually means. Fast systems are common; systems that stay correct while partially broken are rare.

---

# Keeping a Lab Journal

For each lab, add a row to `memory.md` §9 (Learnings and Design Changes):

```
| Date | Lab N: <name> | Before: <numbers> | After: <numbers> | What surprised me | Docs updated |
```

The "what surprised me" column is the most valuable one. Six months from now, the measurements will be stale but the surprises will still be teaching you something. And if a lab reveals that a design decision in `architecture.md` was wrong, **change the decision and log it** — that loop is exactly the "Design evolves during development" principle from your original document.

---

# Things Worth Reading Alongside

| Topic | Source |
|---|---|
| Distributed systems fundamentals | *Designing Data-Intensive Applications* — Kleppmann (the one book to read if you read one) |
| PostgreSQL performance | *PostgreSQL 14 Internals* (free PDF); `use-the-index-luke.com` |
| Resilience patterns | *Release It!* — Nygard (where "circuit breaker" and "bulkhead" come from) |
| Latency intuition | "Latency Numbers Every Programmer Should Know" |
| Real incident writing | AWS/Cloudflare/GitHub public post-mortems — read how professionals describe failure |
