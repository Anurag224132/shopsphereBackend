# ShopSphere — START HERE

**How to use the 9 documents to build the project and learn from it.**

If you read only one file before starting, read this one.

--

## 1. The Big Picture

You have nine files. They do three different jobs, and mixing them up is the main source of confusion.

| Job | Files | Question they answer |
|---|---|---|
| **SPEC** — what and why | `prd.md` · `architecture.md` · `design.md` · `rules.md` | *What are we building? What are the rules?* |
| **GUIDE** — how, step by step | `build-guide.md` · `load-testing.md` · `learning.md` | *What do I type next? How do I break it? How do I fix it?* |
| **TRACKER** — where we are | `tasks.md` · `memory.md` | *What's done? What did we decide? What's next?* |

Think of it like building a house:

```
SPEC     = the blueprints        (you consult them, rarely change them)
GUIDE    = the construction manual (you follow it in order)
TRACKER  = the site diary        (you update it every day)
```

### One-line summary of each file

| File | Use it when… |
|---|---|
| `build-guide.md` | You need to **write code**. Follow it top to bottom. |
| `learning.md` | You've got something working and want to **break it and fix it**. 24 labs. |
| `load-testing.md` | You want to **put traffic on it** and interpret the numbers. |
| `design.md` | You need exact **table columns, API paths, state transitions, SQL**. |
| `architecture.md` | You need to know **why** something is designed a certain way. |
| `prd.md` | You're unsure **whether a feature is in scope** or what a rule is. |
| `rules.md` | You're about to write code and want to **check you're not violating an invariant**. |
| `tasks.md` | You're choosing **what to work on next**. Tick boxes here. |
| `memory.md` | Start and end of every session. **Decisions, open questions, results.** |

---

## 2. Where the Guides and the Spec Disagree

You'll notice `tasks.md` and `design.md` describe the *correct* final design (atomic inventory updates, idempotency, and so on), while `build-guide.md` tells you to write the *naive* version first.

**This is intentional.** The correct design is the destination; the naive version is the first step of the route.

> **Precedence rule:** when `build-guide.md` / `learning.md` and `tasks.md` / `architecture.md` differ about *whether to build the naive or the correct version right now*, **the guides win**. The spec tells you where you're going; the guides tell you the order you get there.

So the workflow for anything concurrency-related is:

```
1. build-guide.md    → write the naive version (it works, but has a bug)
2. load-testing.md   → run the test that exposes the bug
3. learning.md       → understand it, apply the fix
4. design.md /       → check the fix matches the spec (or update the spec
   architecture.md      if you discovered something better)
5. tasks.md          → tick the box
6. memory.md         → log what surprised you
```

---

## 3. One-Time Setup (do this today, ~1 hour)

### 3.1 Answer the questions that block you

Open `memory.md` §4. You don't need all 19 answered. **Answer these five before writing code**, because they shape the schema and the state machine:

| # | Question | Suggested answer (accept or change) |
|---|---|---|
| OQ-02 | Is `FAILED` an order state, or only a payment state? | Payment state only. Order stays `PAYMENT_PENDING` for retries |
| OQ-01 | How long is stock reserved? | 15 min, then auto-cancel |
| OQ-03 | Does `quantity_available` already exclude reserved? | Yes |
| OQ-04 | How does logout work with JWT? | Short access token + refresh token, revoke on logout |
| OQ-07 | Where are refunds recorded? | A `refund` table |

The rest can wait until their phase. Write your answers into `memory.md` and change the status of the matching decisions from `PROPOSED` to `DECIDED`.

### 3.2 Confirm the stack

`memory.md` D-002 says Java 21 + Spring Boot 3 + PostgreSQL + Flyway + Maven. That was an assumption. If you prefer Node/NestJS, Python/FastAPI, Go, or .NET, **say so now** and swap the code samples — the concepts, SQL, load tests and labs are identical in any language. Everything in `design.md`, `learning.md` and `load-testing.md` is language-independent.

### 3.3 Create the repository

```bash
mkdir shopsphere && cd shopsphere
git init
mkdir -p docs load-tests/{scenarios,lib,data,results} scripts src

# copy all 9 markdown files + this one into docs/
cp ~/Downloads/{START-HERE,prd,architecture,design,rules,tasks,memory,learning,build-guide,load-testing}.md docs/

# .gitignore essentials
printf ".env\ntarget/\n*.log\n.idea/\n.vscode/\nload-tests/results/*.json\nscripts/seed-snapshot.sql\n" > .gitignore

git add . && git commit -m "docs: initial project documentation"
```

Resulting layout:

```
shopsphere/
├── docs/                    ← all 10 markdown files live here
│   ├── START-HERE.md
│   ├── prd.md  architecture.md  design.md  rules.md
│   ├── tasks.md  memory.md
│   └── build-guide.md  load-testing.md  learning.md
├── src/                     ← the Spring Boot project
├── load-tests/
│   ├── scenarios/           ← k6 scripts
│   ├── lib/  data/
│   └── results/             ← one write-up per run (see §6)
├── scripts/                 ← smoke-test.sh, seed-large.sql, prometheus.yml
├── docker-compose.yml
├── CLAUDE.md                ← (if you use an AI assistant — see §5)
└── README.md                ← two paragraphs pointing to docs/START-HERE.md
```

**Commit the docs.** They're a living specification; version history of your decisions is valuable.

---

## 4. The Working Loop

This is the ritual. It's short on purpose, so you'll actually do it.

### Start of every session (5 min)

```
1. Open memory.md  → read §1 Snapshot and the last 3 rows of §10 Session Log
2. Open tasks.md   → find the first unticked box in the current phase
3. Check memory.md §4 → is there an open question blocking today's task?
4. Run ./scripts/smoke-test.sh → is yesterday's work still alive?
```

### During the session

For **each task**:

```
                    ┌─ Is it a 🧪 task? ─┐
                    │                    │
                   YES                   NO
                    │                    │
        1. Read the lab in         1. Read the relevant section
           learning.md                of design.md
        2. Build the NAIVE version 2. Check rules.md invariants
        3. PREDICT what will happen 3. Write a failing test first
           (write it down!)            (if the rule is testable)
        4. Run the breaking test   4. Implement
        5. Compare to prediction   5. Test passes
        6. Apply the fix                │
        7. Re-run, record numbers       │
                    └────────┬──────────┘
                             ▼
                  Run mvn verify + smoke-test.sh
                             │
                  Commit (small, one concern)
```

### End of every session (5 min)

```
1. Tick finished boxes in tasks.md
2. Add a row to memory.md §10 (date, what you did, what's next)
3. Log any decision (D-xxx) or new question (OQ-xx)
4. If code and docs now disagree → fix whichever is wrong, and say which in the commit
5. If it was a lab → fill in memory.md §9 (before/after numbers + "what surprised me")
```

Skipping the end-of-session step is how docs rot. Five minutes now saves an hour of confusion next week.

---

## 5. Using an AI Assistant (Claude, Copilot, Cursor…) Without Wrecking Your Learning

An AI assistant is great for this project and also the fastest way to learn nothing. Both are true. The difference is *how* you use it.

### 5.1 Give it the context once, in a file

Most AI coding tools read a project-instructions file automatically (`CLAUDE.md` for Claude Code, `.cursorrules` for Cursor, `.github/copilot-instructions.md` for Copilot). Create one:

```markdown
# ShopSphere — Instructions for AI Assistants

This is a LEARNING project. Read these before doing anything:
1. docs/memory.md    — current state, decisions, open questions
2. docs/rules.md     — binding rules and invariants (INV-1..14)
3. docs/tasks.md     — current phase

Reference (read the relevant section only):
- docs/design.md       — schema, state machines, API contracts
- docs/architecture.md — why things are designed this way
- docs/prd.md          — requirements and business rules
- docs/build-guide.md, learning.md, load-testing.md — the learning path

## Learning-mode rules (IMPORTANT)
- Do NOT jump to the correct/optimized solution. In Stage A the code is
  deliberately naive. Follow docs/build-guide.md, and if a task is marked 🧪,
  build the naive version FIRST and let me see it fail.
- Explain WHY, not just WHAT. When you change code, say which rule or
  invariant it relates to.
- Do not add Redis, Kafka, or any new dependency unless docs/tasks.md says
  we're in that phase. Ask first.
- If something is ambiguous or missing from the docs, ADD IT to
  docs/memory.md §4 Open Questions and ask me. Do not guess silently.
- After completing a task, remind me to update tasks.md and memory.md.

## Project conventions
Java 21, Spring Boot 3, PostgreSQL, Flyway (never edit applied migrations),
UUID keys, NUMERIC(12,2) for money, snake_case SQL, `orders` not `order`.
```

### 5.2 The "explain-first" habit

Before asking an AI to write something, write **one sentence** of what you expect it to do and why. Then compare. If you can't predict what the code will look like, you don't yet understand the task — spend time there first.

### 5.3 Prompt templates that keep you learning

**Implement a task (spec-driven)**
```
I'm working on tasks.md Phase 3: "Admin product create/update/deactivate".
Read design.md §3.2 and §10.2 and rules.md sections 3, 4 and 5.
Before writing code, list which invariants and rules apply and what tests
I should write first. Then wait for me to confirm.
```

**Do a lab properly**
```
I'm doing learning.md Lab 1 (oversell). First, show me ONLY the naive
implementation with the race condition — do not fix it. Then give me the
k6 script and the SQL to verify the damage. Tell me what I should PREDICT
before I run it. I'll come back with my results before we discuss the fix.
```

**Review my code against the spec**
```
Review src/.../CheckoutService.java against rules.md §2 (invariants),
§4 (database) and §7 (concurrency). List every violation with the rule ID.
Don't rewrite it — I want to fix it myself.
```

**Interpret a load test**
```
Here's my k6 output and my Grafana observations: [paste].
Using load-testing.md §4.1, what is the most likely bottleneck?
What ONE measurement would confirm it before I change anything?
```

**Generate test cases**
```
Read design.md §7.1 (order state machine). Generate a parameterized JUnit
test covering all 36 status pairs. Mark which are allowed and which forbidden.
```

**Update the docs after a change**
```
I just changed how inventory reservation works (now atomic UPDATE).
Which docs need updating? Draft the memory.md decision entry (D-xxx),
the design.md edits, and the tasks.md ticks.
```

**Quiz me** (this is where AI is most underused)
```
Quiz me on learning.md Lab 1 and Lab 6. Ask one question at a time,
wait for my answer, then tell me what I got wrong. Don't give hints first.
```

### 5.4 Things not to hand over completely

| Don't delegate | Why |
|---|---|
| Writing the naive version *and* predicting the failure | The prediction is the learning |
| The concurrency fix on your first attempt | Struggle with the race condition yourself once |
| Reading `EXPLAIN ANALYZE` output | Learning to read a query plan is a core skill |
| Deciding your performance targets | They should come from your own measurements |
| The lab journal "what surprised me" column | It's by definition yours |

Do delegate freely: boilerplate DTOs, migration syntax, test scaffolding, k6 script structure, Grafana queries, explaining an error message you don't understand.

---

## 6. The Learning Method

Reading about concurrency doesn't teach concurrency. This project works because it makes you *cause* the failures. Four habits make that stick.

### Habit 1 — Predict before you run

Before every test, write in your notes:
```
PREDICTION: 200 concurrent buyers, stock = 1.
I expect: ___ orders succeed, final stock = ___
```
Then run it. The gap between prediction and result is where the learning is. If you were right, you understood it; if you were wrong, that's the most valuable moment in the lab.

### Habit 2 — Measure, don't feel

Every optimization needs a before and after number. No number, no claim. If a change didn't move the number, **revert it** and write down that it didn't help — that is also a result.

### Habit 3 — The lab journal

`memory.md` §9 is your journal. Use this format:

```
| Date | Lab / problem | Before | After | What surprised me | Docs updated |
| 09-28 | Lab 1: oversell | stock -37, 38 orders | stock 0, 1 order | @Transactional didn't help at all | design.md §9 |
```

Load test runs get their own file in `load-tests/results/YYYY-MM-DD-name.md` (template in `load-testing.md` §6.1).

### Habit 4 — Explain it back

After each lab, without looking at the docs, explain it in three sentences as if to a junior developer:

> *"Reading stock, checking it, and writing it back are three separate steps. Between my read and my write, other requests did the same read. Making the check and the write a single UPDATE lets the row lock serialize them."*

If you can't, you haven't learned it yet — go back and reread. This is the closest thing to interview practice you'll get, and every lab is a real interview question.

### Interview questions this project makes you able to answer

| Question | Lab |
|---|---|
| "How do you prevent overselling?" | 1, 2 |
| "What's the difference between optimistic and pessimistic locking?" | 2 |
| "How do you make an API idempotent?" | 6 |
| "What is a deadlock and how do you prevent one?" | 3 |
| "Payment succeeded but your server crashed — what now?" | 5 |
| "Why is your API slow?" (N+1, indexes, pool) | 7, 8, 10 |
| "When would you *not* use a cache?" | 12, 13 |
| "What is a cache stampede?" | 14 |
| "Explain the outbox pattern." | 16 |
| "What breaks when you go from 1 to 3 instances?" | 18 |
| "How do you deploy a schema change with no downtime?" | 22 |
| "How do you know your system is fast enough?" | 24 |

---

## 7. The Roadmap: Which File When

The four stages, with the documents you'll have open in each.

| Stage | Goal | Main docs | Rough time |
|---|---|---|---|
| **Setup** | Environment, repo, walking skeleton | `build-guide` Parts 0–1 | 2 days |
| **A — Make it work** | Register → browse → cart → checkout → pay. **Naive and buggy on purpose.** | `build-guide` Part 2 · `design.md` · `rules.md` · `tasks.md` Phases 1–7 | 3–4 weeks |
| **Safety net** | Automated tests, 1M-row seed, dashboards | `build-guide` Parts 3–5 | 1–2 weeks |
| **B — Make it correct** | Reproduce oversell, duplicates, crashes; fix them | `load-testing` Part 5 · `learning` Tier 1 | 2–3 weeks |
| **C — Make it fast** | N+1, indexes, pagination, pool, then cache | `load-testing` Parts 2–4 · `learning` Tiers 2–3 | 3–4 weeks |
| **D — Make it resilient** | Kafka/outbox, scale-out, chaos, observability, ops | `learning` Tiers 4–6 · `tasks.md` Phases 12–17 | 4+ weeks |
| **Finish** | Returns/refunds, notifications, audit, final analysis | `tasks.md` Phases 8, 9, 17 | 2 weeks |

**Mapping between `tasks.md` phases and the stages:**

```
tasks.md Phase 0-1   → Setup
tasks.md Phase 2-7   → Stage A (naive versions) — build-guide Part 2
tasks.md Phase 10    → Stage B — this is where you PROVE the core problems
tasks.md Phase 11    → Stage C (Redis) — after query optimization, not before
tasks.md Phase 12-15 → Stage D
tasks.md Phase 8, 9  → Finish (returns/refunds, notifications, audit)
```

Notice **Phase 10 in `tasks.md` (hardening) is really where the naive Stage A gets fixed.** The doc ordering reflects the target architecture; your build order reflects the learning path.

### A realistic pace

If you have ~10 hours a week, the whole thing is roughly 5–6 months. If you have evenings only, plan for 8–9. **That's fine.** Depth matters more than speed here; someone who genuinely did Stages A–C has learned more than most engineers with years of CRUD experience.

**Don't try to finish everything.** A defensible stopping point is the end of Stage C. Everything past it is bonus — valuable, but you'll already have the parts that matter most.

---

## 8. Your First Seven Days

Concrete, so you're not staring at nine files wondering where to begin.

| Day | Do this | Done when |
|---|---|---|
| **1** | Read this file, `prd.md` §1–§4, and `architecture.md` §1–§3. Answer the five questions in §3.1 above. | `memory.md` updated |
| **2** | `build-guide` Part 0: install tools, Docker Postgres, generate Spring Boot project | `/actuator/health` returns UP |
| **3** | `build-guide` Part 1: first migration, `users` table, `/ping` endpoint | `/ping` returns a DB count |
| **4** | Write migrations for `products`, `category`, `inventory`, `product_category` (from `design.md` §3). **Then try to violate every constraint by hand in psql.** | Every bad insert is rejected |
| **5** | Register + login endpoints. Do the manual test table in `build-guide` §2.2. | You hold a working JWT |
| **6** | Admin product CRUD + public product list | `curl` lists products |
| **7** | Add `smoke-test.sh` (partial). Write your first 5 tests. Update `memory.md`. Commit. | `mvn verify` is green |

At the end of week one you have a real, authenticated, database-backed API and a habit of updating your notes. Everything after that is the same loop, repeated.

---

## 9. Keeping the Docs Alive

Docs rot in about two weeks unless you maintain them. Rules:

1. **Docs change in the same commit as the code that changes them.** (`rules.md` G4)
2. **If the code contradicts the docs, one is wrong.** Decide which, fix it, and say so in the commit message.
3. **Decisions go in `memory.md` as `D-xxx`.** Include the date and *why*. Future you won't remember.
4. **Change `PROPOSED` → `DECIDED`** when you've confirmed a choice. Anything still `PROPOSED` is a suggestion, not law.
5. **Ticking `tasks.md` is part of "done".** The Definition of Done at the top of that file is your checklist.
6. **Never delete an old decision.** Mark it `SUPERSEDED` and add the new one. The history *is* the learning.

Version numbers on each doc (`Draft v0.2`) are a soft signal: bump when you make a substantive change.

---

## 10. Which Doc Do I Open?

| Situation | Open |
|---|---|
| "What do I do first today?" | `memory.md` → `tasks.md` |
| "How do I write this feature?" | `build-guide.md` |
| "What columns does this table have?" | `design.md` §3 |
| "What does this endpoint accept/return?" | `design.md` §10 |
| "Can an order be cancelled from SHIPPED?" | `design.md` §7 / `prd.md` §6 |
| "Why is inventory split into 3 counters?" | `architecture.md` §8 |
| "Am I allowed to do this in a controller?" | `rules.md` §3 |
| "Is this a bug or a feature?" | `prd.md` §7 (business rules) |
| "How do I make this break on purpose?" | `learning.md` |
| "How do I generate 2,000 users?" | `load-testing.md` Part 3 |
| "My p99 is bad, why?" | `load-testing.md` §4.1 |
| "I have a new idea / want to add Redis" | `rules.md` §13 checklist → `memory.md` |
| "The docs say X but I want Y" | Change the doc, log a decision |
| "I'm lost" | This file, §7 |

---

## 11. Common Ways This Goes Wrong

| Pitfall | Why it happens | Do this instead |
|---|---|---|
| Writing the correct version first | You've read the "right" answer and it's tempting | Naive first. The failure is the lesson |
| Spending weeks on the perfect schema | Feels productive | Schema is in `design.md`. Copy it, move on |
| Adding Redis/Kafka early | They're on the résumé list | `rules.md` §13: no problem → no technology |
| Load testing on 20 rows | It's easier | Seed 1M rows first (`build-guide` Part 4) |
| Not writing things down | "I'll remember" | You won't. `memory.md` §9 |
| Letting the AI write everything | It's fast | Predict first; delegate boilerplate only |
| Doing labs out of order | Excitement | Tier 1 → 2 → 3. Caching bad queries hides them |
| Skipping tests "for now" | Manual curl works | Manual doesn't scale past ~20 scenarios |
| Trying to finish all 17 phases | Completionism | Stage C is a great stopping point |
| Changing 3 things then measuring | Impatience | One variable per run |
| Never reverting a failed optimization | Sunk cost | Revert. Record that it didn't help |

---

## 12. When You Finish a Stage

At the end of each stage, take an hour to:

1. **Re-read `architecture.md`** and mark what turned out different from the plan. Update it. (That's the "design evolves" principle from your original requirements.)
2. **Write a short retrospective** in `memory.md` §9: what was harder than expected, what was easier, what you'd do differently.
3. **Run the whole flow again** with `smoke-test.sh` and the realistic k6 scenario, and record the numbers as a checkpoint. Watching them improve stage by stage is genuinely motivating.
4. **Pick one thing to explain out loud** — to a friend, in a blog post, or to a rubber duck. Teaching exposes the gaps that reading hides.

By the end you'll have three things worth showing: a working system, a set of real measurements ("p95 780ms → 140ms by adding a composite index"), and a journal of failures you caused, understood and fixed. The second and third are what make this stand out from every other e-commerce clone on GitHub.
