# ShopSphere Backend

A production-oriented e-commerce and order-management backend built with **Java 21**, **Spring Boot**, and **PostgreSQL**.

ShopSphere starts as a **modular monolith** focused on correctness, security, and reliability under concurrency and failure — adding infrastructure (Redis, Kafka, Docker, cloud, observability) only when a real engineering need justifies it.

> **Status:** Early setup / skeleton stage. Core architecture, schema, API contracts, and later-stage auth/media decisions are documented under [`docs/`](docs/START-HERE.md) and are being implemented incrementally.

---

## Repository Structure

```text
shopsphereBackend/
├── docs/                  # Project specs, guides, and tracker (single source of truth)
│   ├── START-HERE.md      # Read this first
│   ├── 1.Spec/            # prd.md, architecture.md, design.md, rules.md
│   ├── 2.Guide/           # build-guide.md, learning.md, load-testing.md
│   └── 3.Tracker/         # tasks.md, memory.md
├── shopsphere/            # Spring Boot Maven project
│   ├── pom.xml
│   ├── mvnw / mvnw.cmd    # Maven Wrapper (3.9.16)
│   └── src/
└── README.md
```

---

## Tech Stack

### Currently configured (`shopsphere/pom.xml`)
- **Language:** Java 21 (LTS)
- **Framework:** Spring Boot `4.2.1` (Web MVC, Data JPA, Security, Validation)
- **Database:** PostgreSQL (`18.6` local)
- **Migrations:** Flyway (`spring-boot-starter-flyway` + `flyway-database-postgresql`)
- **Utilities:** Lombok, Spring Boot DevTools, `dotenv-java` (`3.0.0`)
- **Build:** Maven Wrapper `3.9.16`

### Planned (per `docs/`)
- **Email delivery:** Brevo Transactional Email API (link-based email verification)
- **Auth sessions:** JWT access tokens + hashed, rotated, revocable refresh tokens
- **Media storage:** Cloudinary (profile pictures — URL & public ID stored in DB)
- **Later phases:** Testcontainers, OpenAPI, Redis, Kafka (outbox pattern), Docker, CI/CD, observability (Micrometer / Prometheus / Grafana / OpenTelemetry)

---

## Planned Key Decisions

Highlighted later-stage decisions are documented in [`docs/`](docs/START-HERE.md) and marked with `2026-12-23`:

- **Link-based email verification** (not OTP) via **Brevo**; single-use hashed tokens submitted via `POST` from the frontend (never consumed on `GET` prefetch).
- **Login gate:** unverified customers cannot log in and receive no JWTs.
- **JWT access + refresh-token sessions:** separate short-lived access token and longer-lived hashed, rotated, revocable refresh token (`logout` and `logout-all`; prefer `Secure`, `HttpOnly`, `SameSite` cookie for browser clients).
- **Profile pictures in Cloudinary:** database stores `profile_picture_url` and `profile_picture_public_id` only — never image bytes.
- **Modular monolith first:** no separate auth microservice or Redis/Kafka introduced solely for these features.

---

## Getting Started

### Prerequisites
- **JDK 21**
- **PostgreSQL** (running locally or via Docker)
- **IntelliJ IDEA** (or any Java IDE)

> **IntelliJ tip:** Open `shopsphere/pom.xml` directly (**File → Open → Open as Project**) so the IDE uses the Maven project root. The wrapper is pinned to **Maven `3.9.16`** for IntelliJ compatibility.

### 1. Create the database
```sql
CREATE DATABASE shopsphere;
```

### 2. Configure environment variables
Create `shopsphere/.env` (never commit this file — it is ignored by `shopsphere/.gitignore`):

```env
DB_URL=jdbc:postgresql://localhost:5432/shopsphere
DB_USERNAME=postgres
DB_PASSWORD=your_password
```

*(Future phases will also use environment variables for Brevo, Cloudinary, and JWT signing secrets.)*

### 3. Build and run

**Windows (PowerShell):**
```powershell
cd shopsphere
.\mvnw.cmd spring-boot:run
```

**macOS / Linux:**
```bash
cd shopsphere
./mvnw spring-boot:run
```

The application loads variables from `.env` automatically via `dotenv-java` (looking in `.` or `./shopsphere` if run from the repo root) and binds them for `application.yml`.

> **Note:** Spring Security is enabled by default, so endpoints will require authentication with the generated password logged at startup until the custom security configuration is implemented.

---

## Documentation

Start with [`docs/START-HERE.md`](docs/START-HERE.md):

| Area | Files |
|---|---|
| **Spec** | [`prd.md`](docs/1.Spec/prd.md) · [`architecture.md`](docs/1.Spec/architecture.md) · [`design.md`](docs/1.Spec/design.md) · [`rules.md`](docs/1.Spec/rules.md) |
| **Guide** | [`build-guide.md`](docs/2.Guide/build-guide.md) · [`learning.md`](docs/2.Guide/learning.md) · [`load-testing.md`](docs/2.Guide/load-testing.md) |
| **Tracker** | [`tasks.md`](docs/3.Tracker/tasks.md) · [`memory.md`](docs/3.Tracker/memory.md) |

---

## Security Notes
- Never commit `.env`, API keys, database passwords, JWT signing keys, or raw tokens.
- Keep secrets in environment variables or a secret manager.
- Use Flyway migrations (`shopsphere/src/main/resources/db/migration/`) for all schema changes (`spring.jpa.hibernate.ddl-auto` is already set to `validate`).
