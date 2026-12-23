# ShopSphere — Load Testing Guide (Simulating Real Traffic)

| | |
|---|---|
| **Status** | v0.1 — living document |
| **Purpose** | Put realistic and then brutal traffic on your system, see where it breaks, and measure whether your fixes worked |
| **Prerequisite** | `build-guide.md` complete: working MVP, 1M seeded rows, Grafana showing metrics |
| **Pairs with** | `learning.md` (the labs that use these tests) |

---

# Part 1 — Understand the Numbers First

Most people run a load test, see "avg: 45ms", conclude everything is fine, and go to production with a system that falls over. Twenty minutes here prevents that.

## 1.1 The four numbers that matter

| Metric | What it means | What to watch |
|---|---|---|
| **Throughput (RPS)** | Requests completed per second | Rises with load, then **plateaus**. The plateau is your capacity |
| **Latency p50/p95/p99** | Percentiles, not averages | p99 = the slowest 1% |
| **Error rate** | % non-2xx | Should be ~0 until saturation, then it spikes |
| **Saturation** | CPU, memory, DB pool, connections | Tells you *which* resource ran out |

## 1.2 Why averages lie

100 requests: 99 take 10ms, one takes 5,000ms.

- Average: 60ms → "excellent!"
- p99: 5,000ms → one in a hundred customers waited five seconds.

Worse: a typical page makes ~20 backend calls. The chance that *at least one* of them hits your p99 is `1 - 0.99²⁰ ≈ 18%`. So **your p99 is roughly one in five page loads**, not a rare edge case. Optimize p95/p99; ignore the average.

Also: **never average percentiles across instances or time buckets.** The mean of two p99s is not a p99. It's not any number at all. Aggregate the histogram, not the percentile — which is why Prometheus uses `histogram_quantile` over buckets.

## 1.3 Little's Law

```
concurrency = throughput × latency
```
Want 1,000 RPS at 100ms latency? You need 100 requests in flight simultaneously. That's not a hypothetical — it tells you your thread pool and connection pool sizes directly, and it explains why halving latency doubles capacity with the same pool.

## 1.4 Coordinated omission — the trap in almost every load test

Most tools work as: send request → **wait for response** → send next. So when your server stalls for 3 seconds, the tool politely stops sending load during the exact window when things are worst. The outage is missing from your results.

**Fix:** use an open model — send at a fixed *rate* regardless of whether responses come back. In k6 that's the `constant-arrival-rate` executor. This alone distinguishes a serious load test from a toy one.

```javascript
// ❌ closed model — hides your worst moments
export const options = { vus: 100, duration: '5m' };

// ✅ open model — sends 500/s no matter what
export const options = {
  scenarios: { load: {
    executor: 'constant-arrival-rate',
    rate: 500, timeUnit: '1s', duration: '5m',
    preAllocatedVUs: 200, maxVUs: 2000,
  }}
};
```
If k6 warns *"Insufficient VUs, reached maxVUs"*, that is itself a finding: your server is slow enough that the tool can't keep up. Don't just raise `maxVUs` and move on.

## 1.5 Types of test — each answers a different question

| Type | Shape | Question it answers |
|---|---|---|
| **Smoke** | 1 VU, 1 min | Does the script even work? |
| **Load** | Expected traffic, 10–30 min | Does it meet the budget under normal conditions? |
| **Stress** | Ramp until it breaks | Where is the ceiling, and *what* breaks first? |
| **Spike** | 10 → 2,000 → 10 instantly | Does it survive a flash sale, and does it **recover**? |
| **Soak** | Moderate load, 2–8 hours | Memory leaks, connection leaks, disk fill |
| **Breakpoint** | Slow ramp, no cap | Exact capacity number |

The one people skip is **soak**, and it's the one that finds the bugs that page you at 3am. A connection leak of one per thousand requests is invisible in a 10-minute test and fatal after six hours.

---

# Part 2 — Your First Load Test

## 2.1 Setup

```bash
mkdir -p load-tests/{scenarios,lib,results}
```

`load-tests/lib/config.js`:
```javascript
export const BASE = __ENV.BASE_URL || 'http://localhost:8080/api/v1';
export const HEADERS = { 'Content-Type': 'application/json' };

export function authHeaders(token) {
  return { ...HEADERS, Authorization: `Bearer ${token}` };
}

export function login(http, email, password = 'Password123') {
  const r = http.post(`${BASE}/auth/login`,
    JSON.stringify({ email, password }), { headers: HEADERS });
  if (r.status !== 200) return null;
  return r.json('accessToken');
}
```

## 2.2 Smoke test — always run this first

`load-tests/scenarios/00-smoke.js`:
```javascript
import http from 'k6/http';
import { check } from 'k6';
import { BASE } from '../lib/config.js';

export const options = { vus: 1, iterations: 5 };

export default function () {
  const r = http.get(`${BASE}/products?size=20`);
  check(r, {
    'status 200': (res) => res.status === 200,
    'has content': (res) => res.json('content').length > 0,
  });
}
```
```bash
k6 run load-tests/scenarios/00-smoke.js
```
A broken script that "passes" with 100% 401s is the most common wasted afternoon in load testing. Always check the status code.

## 2.3 Baseline — the number everything else is compared to

`load-tests/scenarios/01-baseline-read.js`:
```javascript
import http from 'k6/http';
import { check } from 'k6';
import { BASE } from '../lib/config.js';

export const options = {
  scenarios: { reads: {
    executor: 'ramping-arrival-rate',
    startRate: 10, timeUnit: '1s',
    preAllocatedVUs: 100, maxVUs: 2000,
    stages: [
      { target: 100,  duration: '1m' },   // warm up
      { target: 500,  duration: '2m' },
      { target: 1000, duration: '3m' },   // hold — this is where you read the numbers
      { target: 0,    duration: '30s' },
    ],
  }},
  thresholds: {
    http_req_duration: ['p(95)<100', 'p(99)<250'],
    http_req_failed: ['rate<0.01'],
  },
};

export default function () {
  const r = http.get(`${BASE}/products?size=20&page=${Math.floor(Math.random() * 50)}`);
  check(r, { 'ok': (res) => res.status === 200 });
}
```

**Warm-up matters.** The JVM interprets bytecode before JIT compilation kicks in, and connection pools start empty. The first 30–60 seconds of any run are garbage — exclude them or your "before" number will be wrong in your favor.

Record the results in `memory.md`:
```
Baseline 2026-09-21, GET /products, 1M rows, no cache, 1 instance:
  throughput: 340 req/s (plateau)
  p50: 89ms   p95: 780ms   p99: 2,100ms
  errors: 0.2%
  DB CPU: 94%   pool active: 10/10   pool pending: 47
  → bottleneck: database, pool saturated
```
That last line is the important part. **A load test result without a named bottleneck is incomplete.**

---

# Part 3 — Simulating Real Users

A load test that hammers one endpoint tells you about that endpoint. It tells you nothing about your system. Real traffic looks completely different.

## 3.1 What real traffic actually looks like

| Property | Naive test | Reality |
|---|---|---|
| Endpoint mix | 100% one endpoint | ~70% browse, 20% search, 8% cart, 2% checkout |
| Think time | none | 2–10s between actions |
| Data access | uniform random | **Zipf**: 1% of products get 50% of views |
| Sessions | stateless loop | login → browse → cart → checkout → leave |
| Abandonment | none | ~70% of carts never check out |
| Arrival | constant | bursty, with daily peaks |

If you skip the Zipf distribution, your cache hit ratio will be near zero and you'll wrongly conclude caching doesn't work. If you skip think time, you'll simulate 100 VUs as 100 *simultaneous* requests when real 100 users produce maybe 10 concurrent requests — a 10× overestimate of your own load.

## 3.2 Zipf distribution

`load-tests/lib/zipf.js`:
```javascript
// Power-law product selection: a few products get most of the traffic
export function zipfIndex(n, skew = 1.2) {
  const u = Math.random();
  return Math.min(n - 1, Math.floor(Math.pow(u, skew) * n));
}
export function pickProduct(products) {
  return products[zipfIndex(products.length)];
}
```

## 3.3 A realistic user journey

`load-tests/scenarios/02-realistic.js`:
```javascript
import http from 'k6/http';
import { check, sleep, group } from 'k6';
import { SharedArray } from 'k6/data';
import { BASE, HEADERS, authHeaders, login } from '../lib/config.js';
import { pickProduct } from '../lib/zipf.js';

// loaded once, shared across all VUs (not once per VU — that would eat your RAM)
const users = new SharedArray('users', () => JSON.parse(open('../data/users.json')));
const productIds = new SharedArray('products', () => JSON.parse(open('../data/products.json')));

export const options = {
  scenarios: {
    browsers: {                       // the majority: window shoppers
      executor: 'ramping-vus',
      stages: [{ target: 200, duration: '2m' }, { target: 200, duration: '10m' }, { target: 0, duration: '1m' }],
      exec: 'browseOnly',
    },
    buyers: {                         // the minority that actually buys
      executor: 'ramping-vus',
      stages: [{ target: 30, duration: '2m' }, { target: 30, duration: '10m' }, { target: 0, duration: '1m' }],
      exec: 'fullPurchase',
    },
  },
  thresholds: {
    'http_req_duration{name:list}':     ['p(95)<150'],
    'http_req_duration{name:detail}':   ['p(95)<100'],
    'http_req_duration{name:checkout}': ['p(95)<800'],
    'http_req_failed': ['rate<0.01'],
    'checks': ['rate>0.99'],
  },
};

export function browseOnly() {
  group('browse', () => {
    const list = http.get(`${BASE}/products?size=20&page=${Math.floor(Math.random()*20)}`,
                          { tags: { name: 'list' } });
    check(list, { 'list ok': r => r.status === 200 });
    sleep(Math.random() * 4 + 2);                    // reading the page

    for (let i = 0; i < Math.floor(Math.random() * 4) + 1; i++) {
      const pid = pickProduct(productIds);           // Zipf: hot products get hit repeatedly
      const d = http.get(`${BASE}/products/${pid}`, { tags: { name: 'detail' } });
      check(d, { 'detail ok': r => r.status === 200 });
      sleep(Math.random() * 6 + 3);
    }
  });
}

export function fullPurchase() {
  const user = users[Math.floor(Math.random() * users.length)];
  const token = login(http, user.email);
  if (!token) return;
  const auth = authHeaders(token);

  browseOnly();

  let added = 0;
  group('cart', () => {
    for (let i = 0; i < Math.floor(Math.random() * 3) + 1; i++) {
      const r = http.post(`${BASE}/cart/items`,
        JSON.stringify({ productId: pickProduct(productIds), quantity: Math.floor(Math.random()*3)+1 }),
        { headers: auth, tags: { name: 'addToCart' } });
      if (r.status === 201 || r.status === 200) added++;
      sleep(1 + Math.random() * 2);
    }
  });
  if (added === 0) return;

  sleep(Math.random() * 10 + 5);           // hesitating at the cart
  if (Math.random() < 0.7) {               // 70% abandon — realistic, and it leaves stock reserved
    http.del(`${BASE}/cart`, null, { headers: auth, tags: { name: 'abandon' } });
    return;
  }

  group('checkout', () => {
    const order = http.post(`${BASE}/orders`, JSON.stringify({ addressId: user.addressId }), {
      headers: { ...auth, 'Idempotency-Key': `${__VU}-${__ITER}-${Date.now()}` },
      tags: { name: 'checkout' },
    });
    if (!check(order, { 'checkout ok': r => r.status === 201 })) return;

    sleep(2 + Math.random() * 3);
    const pay = http.post(`${BASE}/payments`,
      JSON.stringify({ orderId: order.json('orderId'), paymentMethod: 'UPI' }),
      { headers: { ...auth, 'Idempotency-Key': `pay-${__VU}-${__ITER}` }, tags: { name: 'payment' } });
    check(pay, { 'paid': r => r.status === 200 });
  });
}
```

**Generate the data files first** (`load-tests/data/users.json`, `products.json`) with a small script that queries your seeded DB and writes JSON. Pull ~5,000 users and the ~10,000 product IDs you want in rotation.

Notice `tags: { name: 'checkout' }` — without tags, k6 lumps all endpoints into one latency number and you can't tell that checkout is slow because product listing is fast.

## 3.4 Spike test — the flash sale

```javascript
export const options = {
  scenarios: { spike: {
    executor: 'ramping-arrival-rate',
    startRate: 10, timeUnit: '1s', preAllocatedVUs: 500, maxVUs: 5000,
    stages: [
      { target: 10,   duration: '1m' },   // calm
      { target: 3000, duration: '10s' },  // 🔥 sale goes live
      { target: 3000, duration: '2m' },
      { target: 10,   duration: '10s' },  // over
      { target: 10,   duration: '3m' },   // ← does it RECOVER? watch this part
    ],
  }},
};
```

The recovery tail is the point. Plenty of systems survive the spike and then stay broken: pools stay exhausted, queues never drain, the circuit breaker never closes. If latency doesn't return to baseline within a minute of load dropping, you have a queueing problem worth investigating.

## 3.5 Stress test — find the ceiling

Ramp arrival rate 100 → 5,000 over 20 minutes with no threshold aborts, and record what happens at each step. Your goal is a table:

| Rate | Throughput | p95 | Errors | CPU | Pool pending | What broke |
|---|---|---|---|---|---|---|
| 100/s | 100/s | 45ms | 0% | 20% | 0 | — |
| 500/s | 500/s | 95ms | 0% | 55% | 0 | — |
| 1000/s | 940/s | 780ms | 0.1% | 88% | 12 | pool saturating |
| 2000/s | 950/s | 8,200ms | 34% | 99% | 190 | **DB is the bottleneck** |
| 3000/s | 610/s | timeout | 91% | 99% | 500 | collapse |

Three things to read from a table like this:
1. **Throughput plateaus** (~950/s here) — that's your capacity.
2. **Past the plateau, throughput goes *down*.** That's congestion collapse: the system spends its effort on queueing and timeouts rather than work. It's why admission control and load shedding exist.
3. The bottleneck column tells you what to fix. Everything else is noise.

---

# Part 4 — Watching While It Runs

A load test where you only read the k6 summary at the end wastes most of the information. Set up three windows:

**Window 1 — k6** (live RPS, latency, errors)

**Window 2 — Grafana**, watching in this order:
1. p95 latency — when does it start climbing?
2. `hikaricp_connections_pending` — **the earliest warning.** Anything above 0 sustained means requests are queueing for the database.
3. DB CPU
4. Error rate
5. JVM heap and GC pause time

**Window 3 — the database live:**
```sql
-- what's running right now
SELECT pid, state, wait_event_type, wait_event, now()-query_start AS dur, left(query,80)
FROM pg_stat_activity WHERE state <> 'idle' ORDER BY dur DESC LIMIT 20;

-- lock waits (run this the moment latency spikes)
SELECT blocked.pid AS blocked_pid, blocking.pid AS blocking_pid,
       left(blocked.query,60) AS blocked_query
FROM pg_stat_activity blocked
JOIN pg_stat_activity blocking ON blocking.pid = ANY(pg_blocking_pids(blocked.pid))
WHERE blocked.wait_event_type = 'Lock';

-- after the run: what cost the most TOTAL time
SELECT calls, round(mean_exec_time::numeric,2) AS mean_ms,
       round(total_exec_time::numeric,2) AS total_ms, left(query,80)
FROM pg_stat_statements ORDER BY total_exec_time DESC LIMIT 15;
```

That last query usually produces the surprise: the top cost is a 4ms query called 200,000 times, not the 2-second one you were worried about. **Optimize by `calls × mean`, not by `mean`.**

## 4.1 Reading the symptom table

| Symptom | Likely cause | Where to look next |
|---|---|---|
| p99 climbs, p50 flat | Queueing / GC pauses / lock contention | pool pending, GC logs, `pg_blocking_pids` |
| Latency grows linearly with load from the start | Missing index, N+1 | `EXPLAIN ANALYZE`, query counter |
| Throughput plateaus, CPU low | Blocked on something: pool, locks, external call | pool pending, `pg_stat_activity.wait_event` |
| Throughput plateaus, app CPU 100% | Real CPU work | async-profiler flame graph |
| Sudden cliff at a specific rate | A pool or queue filled up | pool metrics, thread dump |
| Errors only on writes | Lock contention, deadlocks | Postgres log for `deadlock detected` |
| Fine for 20 min, degrades after 2 hrs | **Leak** | heap trend, `pg_stat_activity` connection count |
| Memory grows and never drops | Leak or unbounded cache | heap dump, compare two dumps |
| Works at 100 VUs, breaks at 101 | You hit a hard limit exactly | `maximum-pool-size`, thread pool max, ulimit |

---

# Part 5 — Load Tests That Break Things On Purpose

These are the scripts behind the `learning.md` labs.

## 5.1 The oversell test (Lab 1)

```javascript
// load-tests/scenarios/break-01-oversell.js
import http from 'k6/http';
import { SharedArray } from 'k6/data';
import { BASE, authHeaders, login } from '../lib/config.js';

const users = new SharedArray('u', () => JSON.parse(open('../data/users.json')));

export const options = {
  scenarios: { thundering_herd: {
    executor: 'per-vu-iterations',
    vus: 200, iterations: 1, maxDuration: '1m',
  }},
};

export function setup() {
  // admin sets the hot product's stock to exactly 1
  const admin = login(http, 'admin@shopsphere.local', __ENV.ADMIN_PASSWORD);
  const pid = __ENV.PRODUCT_ID;
  http.patch(`${BASE}/inventory/${pid}/stock`,
    JSON.stringify({ absolute: 1, reason: 'load test' }), { headers: authHeaders(admin) });
  return { pid };
}

export default function (data) {
  const user = users[__VU % users.length];
  const token = login(http, user.email);
  const auth = authHeaders(token);
  http.post(`${BASE}/cart/items`, JSON.stringify({ productId: data.pid, quantity: 1 }), { headers: auth });
  http.post(`${BASE}/orders`, JSON.stringify({ addressId: user.addressId }), { headers: auth });
}
```

**Then check the damage — this is the moment:**
```sql
SELECT quantity_available, quantity_reserved FROM inventory WHERE product_id = '<pid>';
--  quantity_available | quantity_reserved
-- --------------------+-------------------
--                 -37 |                38       ← 38 customers bought 1 unit

SELECT count(*) FROM orders WHERE status = 'PAYMENT_PENDING' AND created_at > now() - interval '2 min';
```

`per-vu-iterations` with `vus: 200, iterations: 1` is deliberate: all 200 VUs start at once and each fires exactly one request. That's a thundering herd, which is what reproduces the race.

## 5.2 Duplicate submission (Lab 6)

```javascript
export const options = { scenarios: { dupes: { executor: 'per-vu-iterations', vus: 50, iterations: 1 }}};

export default function () {
  const key = `dup-key-${__VU}`;            // SAME key, two simultaneous requests
  const body = JSON.stringify({ addressId: ADDR });
  const reqs = [
    ['POST', `${BASE}/orders`, body, { headers: { ...auth, 'Idempotency-Key': key } }],
    ['POST', `${BASE}/orders`, body, { headers: { ...auth, 'Idempotency-Key': key } }],
  ];
  http.batch(reqs);                          // fired truly in parallel
}
```
Then: `SELECT count(*) FROM orders WHERE user_id = ...` — should be 1, will be 2.

## 5.3 Connection pool exhaustion (Lab 10)

```bash
# make the gateway slow, then send modest load
MOCK_GATEWAY_MODE=slow MOCK_GATEWAY_DELAY_MS=3000 mvn spring-boot:run
k6 run --vus 50 --duration 2m load-tests/scenarios/checkout-and-pay.js
```
Watch `hikaricp_connections_pending` climb, then watch `GET /products` — an endpoint that has nothing to do with payments — start failing too. That cross-contamination is the lesson.

## 5.4 Chaos during load

Run the realistic scenario and, mid-test, do violence:

```bash
docker pause shopsphere-redis     # dependency hangs (worse than dying)
docker unpause shopsphere-redis

docker stop shopsphere-kafka      # dependency dies
kill -9 $(pgrep -f shopsphere)    # instance dies mid-transaction

# inject 500ms network latency on the DB (Linux)
sudo tc qdisc add dev lo root netem delay 500ms
sudo tc qdisc del dev lo root
```

After each, the questions are always the same three:
1. Did requests **fail fast** or hang forever? (Hanging is worse.)
2. Did the failure stay contained, or take down unrelated endpoints?
3. Did it **recover automatically** when the dependency came back, or did it need a restart?

---

# Part 6 — Making Results Trustworthy

Common mistakes that produce confident, wrong conclusions:

| Mistake | Why it ruins the result | Fix |
|---|---|---|
| Load generator on the same machine | k6 and the JVM fight for CPU; you measure your laptop | Separate machine, or at minimum watch total CPU |
| No warm-up | JIT + cold pools + cold cache | Discard the first 60s |
| Testing with 100 rows | Every query is fast; indexes look useless | 1M rows, then `ANALYZE` |
| `logging.level.org.hibernate.SQL: DEBUG` left on | Logging becomes the bottleneck | Turn it off for load runs |
| Running in an IDE debugger | Massive slowdown | `java -jar` on the packaged build |
| Closed-model executor | Hides the worst latency (§1.4) | `constant-arrival-rate` |
| Same product ID every request | Everything is cached; unrealistically fast | Zipf over thousands of IDs |
| Comparing runs with two changes | You learn nothing about either | One variable per run |
| No recorded bottleneck | Result isn't actionable | Always name what ran out |

## 6.1 Record every run

`load-tests/results/YYYY-MM-DD-description.md`:
```markdown
# 2026-09-21 — Baseline before Redis
Commit: a3f91c2
Setup: 1 instance, 1M products, Zipf(1.2), 10-min hold, warm-up excluded
Scenario: 02-realistic.js (200 browsers + 30 buyers)

## Results
throughput 340/s | p50 89ms | p95 780ms | p99 2100ms | errors 0.2%
DB CPU 94% | pool active 10/10 | pool pending 47 | heap stable 1.2GB

## Bottleneck
Database. Pool fully saturated with 47 waiting.
pg_stat_statements top: product listing query, 4.1ms mean × 180k calls = 12 min total.

## Hypothesis for next run
Missing composite index on (status, price). Expect p95 < 200ms.

## Next run result
p95 → 140ms (5.5×). Pool pending → 2. New bottleneck: JSON serialization (flame graph).
```

Then copy the one-line summary into `memory.md` §9. Six months from now, "p95 780ms → 140ms by adding (status,price)" is worth more than any tutorial you'll read.

---

# Part 7 — Your Performance Budget

Set targets, then enforce them so regressions can't sneak in.

| Endpoint | p95 | p99 | Target throughput |
|---|---|---|---|
| `GET /products` | 100ms | 250ms | 2,000/s |
| `GET /products/{id}` | 50ms | 120ms | 5,000/s |
| `POST /cart/items` | 100ms | 200ms | 500/s |
| `POST /orders` | 300ms | 800ms | 200/s |
| `POST /payments` | 500ms | 1,500ms | 200/s |
| Error rate (all) | < 0.1% | | |

Writes are allowed to be slower than reads because they do more real work — durability, locks, multiple tables. A checkout is not supposed to be as fast as a product page.

In CI, run a short version and fail the build on breach:
```yaml
- name: Performance regression check
  run: k6 run --quiet load-tests/scenarios/ci-check.js
  # thresholds in the script exit non-zero when breached
```
Keep the CI version to ~2 minutes at moderate load. It won't find capacity limits, but it catches the commit that made checkout 3× slower — which is the point.

---

# Part 8 — Order of Attack

When the numbers are bad, fix in this order. It's roughly by payoff per hour spent.

1. **Query count** — N+1 elimination. Usually the single biggest win and it costs nothing.
2. **Indexes** — `EXPLAIN ANALYZE` the top queries by total time.
3. **Payload size** — don't return 60 fields when the list needs 6. Serialization and network aren't free.
4. **Connection handling** — no network calls inside transactions; right-size the pool (Little's Law).
5. **Caching** — only now, and only for genuinely hot, read-mostly data.
6. **Async** — move non-critical work out of the request path.
7. **Horizontal scale** — more instances (see Lab 18 for what breaks).
8. **Read replicas** — only when reads genuinely dominate and you've accepted the lag (Lab 19).

Steps 1–4 are usually worth more than 5–8 combined, and they *reduce* complexity rather than adding it. Anyone who jumps straight to step 5 ends up with a cached mess that's still slow when the cache misses.

## A closing reality check

A single well-built Spring Boot instance on a modest machine handles roughly:
- **2,000–5,000 req/s** for cached or trivial reads
- **300–800 req/s** for simple DB reads
- **100–300 req/s** for transactional writes like checkout

If you're getting 50 req/s on checkout, the problem is your code, not your hardware — and it's almost certainly in the database layer. Adding instances before fixing that just multiplies the inefficiency.

**Amdahl's law applies to your effort too:** optimizing something that accounts for 5% of your latency, by 50%, buys you 2.5%. Always find the bottleneck before optimizing anything. The `pg_stat_statements` query in §4 is how you find it.
