# Pocketwise

> **Your money. Your household. Your plans.**

Pocketwise is a personal and household budgeting app for individuals and couples, starting with Canada
(CAD, `America/Halifax` by default). It helps answer three questions: *How much money do I have? What
needs to be paid next? How much can I safely spend?*

**Status:** all seven planned phases are built and tested, from accounts and bills to households, bank
connections (sandbox only), reminders, reports and Google/Apple sign-in. Phase 8 adds money tools on the web:
statement import (CSV/OFX/QFX), category rules, bill suggestions, a balance forecast with “Can I afford this?”
and household settle-up. It is **not deployed or in public use
yet**: the beta still needs a staging environment, an independent security test and a legal privacy review.
See [PROJECT_STATUS.md](PROJECT_STATUS.md) for exactly what is done and what isn't.

**Product tour:** https://unnotedme.github.io/pocketwise/

## Screenshots

Captured from the running web app in local development. The person ("Jordan") and every amount are **sample
data**.

<table>
  <tr>
    <td width="50%"><img src="docs/showcase/screens/dashboard.jpg" alt="Dashboard: $1,306.98 available to spend until the next payday, the account balance, and this month's spending by category."><br><b>Dashboard:</b> what you can safely spend until payday, with the working shown.</td>
    <td width="50%"><img src="docs/showcase/screens/reports.jpg" alt="Reports: income against spending for six months, with a tooltip on one month."><br><b>Reports:</b> income vs spending, by category and over time, each with a table view.</td>
  </tr>
  <tr>
    <td><img src="docs/showcase/screens/bills.jpg" alt="Bills: water past due, power due today, a phone plan on autopay, each with Mark paid and Skip."><br><b>Bills:</b> what's due, past due or on autopay, and one click to mark paid.</td>
    <td><img src="docs/showcase/screens/calendar.jpg" alt="Calendar for December 2026 with daily spending and dots for paydays and bills."><br><b>Calendar:</b> paydays, bills and daily spending for the month.</td>
  </tr>
  <tr>
    <td><img src="docs/showcase/screens/budgets.jpg" alt="Budgets: groceries 88% used and getting close, dining out and transportation on track."><br><b>Budgets:</b> monthly limits that say where they stand in words.</td>
    <td><img src="docs/showcase/screens/savings.jpg" alt="Savings goals: an emergency fund and a summer trip, each with progress and a suggested monthly amount."><br><b>Savings goals:</b> progress and the monthly amount that gets you there on time.</td>
  </tr>
  <tr>
    <td><img src="docs/showcase/screens/reports-categories.jpg" alt="Spending by category for December and personal versus shared spending."><br><b>Personal and shared:</b> what you spent alone versus for your household.</td>
    <td><img src="docs/showcase/screens/notifications.jpg" alt="Notifications: calm reminders about bills due and an expected payday."><br><b>Reminders:</b> bills, paydays and budgets, in calm wording.</td>
  </tr>
</table>

On a phone-sized screen:

<p>
  <img src="docs/showcase/screens/phone-dashboard.jpg" width="31%" alt="The dashboard on a phone-width screen.">
  <img src="docs/showcase/screens/phone-quick-add.jpg" width="31%" alt="Quick add on a phone: amount and what for, then Add expense.">
  <img src="docs/showcase/screens/phone-reports.jpg" width="31%" alt="Reports on a phone-width screen.">
</p>

These are the web app at phone width, not the native Expo app. To regenerate the images, see
[docs/showcase/README.md](docs/showcase/README.md).

## Tech stack

| Part | Stack |
| --- | --- |
| API (`apps/api`) | Java 21, Spring Boot 4.2, Spring Security (JWT resource server), Spring Data JPA/Hibernate, Flyway, PostgreSQL 17, springdoc OpenAPI |
| Web (`apps/web`) | Next.js 16, React 19, TypeScript (strict), Tailwind CSS v4, shadcn/ui-style components (Radix + CVA), TanStack Query, React Hook Form + Zod |
| Mobile (`apps/mobile`) | Expo SDK 58, Expo Router, React Native, TanStack Query, React Hook Form + Zod, expo-secure-store |
| Shared (`packages/*`) | `types`, `validation` (Zod), `design-tokens`, `api-client` |
| Tooling | pnpm workspaces, Docker Compose, GitHub Actions, JUnit 5 / Testcontainers, Vitest / RTL, Playwright, jest-expo |

Architecture and decisions: [docs/architecture/SYSTEM_ARCHITECTURE.md](docs/architecture/SYSTEM_ARCHITECTURE.md),
[docs/architecture/TECH_STACK.md](docs/architecture/TECH_STACK.md).

```
pocketwise/
├── apps/
│   ├── api/            Spring Boot API (domain modules: auth, user, audit, notification, …)
│   ├── web/            Next.js web app
│   └── mobile/         Expo app
├── packages/
│   ├── types/          API wire types + money helpers (integer cents)
│   ├── validation/     Shared Zod schemas
│   ├── design-tokens/  Brand tokens (TS + Tailwind v4 CSS), contrast-tested
│   └── api-client/     Typed fetch client with token refresh
├── infrastructure/     Dockerfiles, database notes, deployment plan
├── docs/               PRD, architecture, database, API, roadmap, contributing, privacy
└── .github/workflows/  CI
```

## Prerequisites

- **Node.js** ≥ 22 and **pnpm** 10 (`corepack enable`)
- **JDK** 21 or newer (21 and 25 tested). Maven comes with the wrapper (`./mvnw`).
- **Docker** (Docker Desktop on macOS) for PostgreSQL, Mailpit and Testcontainers
- Optional: Xcode / Android Studio or the Expo Go app for mobile

## Getting started

```bash
cp .env.example .env            # local defaults work out of the box
pnpm install
docker compose up -d postgres mailpit
```

Start the API (runs Flyway migrations on startup):

```bash
cd apps/api && ./mvnw spring-boot:run
```

Start the web app (in another terminal):

```bash
pnpm dev:web
```

Open http://localhost:3000. Verification and password-reset emails appear in Mailpit at http://localhost:8025.

Start the mobile app:

```bash
pnpm dev:mobile
```

On a physical device, set `EXPO_PUBLIC_API_URL` to your computer's LAN address (e.g. `http://192.168.1.20:8080`).

### Ports

| Service | Port | Notes |
| --- | --- | --- |
| Web | 3000 | Proxies `/api/v1/*` to the API (`POCKETWISE_API_URL`) |
| API | 8080 | `PORT=8088 ./mvnw spring-boot:run` if 8080 is busy; then start web with `POCKETWISE_API_URL=http://localhost:8088` |
| PostgreSQL | 5433 | Host port 5433 avoids clashing with a local Postgres on 5432 |
| Mailpit | 8025 (UI), 1025 (SMTP) | Dev inbox |
| Swagger UI | 8080/swagger-ui.html | dev profile only |

## Environment variables

All variables are documented in [.env.example](.env.example). Required outside local dev:
`POCKETWISE_JWT_SECRET` (base64, ≥ 32 bytes: `openssl rand -base64 48`), `POCKETWISE_DB_URL`,
`POCKETWISE_DB_USERNAME`, `POCKETWISE_DB_PASSWORD`, `POCKETWISE_AUDIT_IP_SALT`, `POCKETWISE_WEB_BASE_URL`, and
`POCKETWISE_COOKIE_SECURE=true`. The `dev` profile has local-only defaults; the `prod` profile has none and
refuses to start without them. **Never commit a real `.env`.**

## Docker

```bash
docker compose up -d postgres mailpit           # infrastructure only (typical dev setup)
docker compose --profile full up --build        # API + web in containers too
docker compose down -v                          # stop and delete local data
```

## Database migrations

Flyway migrations live in `apps/api/src/main/resources/db/migration` (`V{n}__description.sql`) and run
automatically when the API starts. Hibernate only validates the schema (`ddl-auto=validate`). Never edit an
applied migration; add a new one instead. See [docs/database/DATABASE_DESIGN.md](docs/database/DATABASE_DESIGN.md).

## Running tests

```bash
cd apps/api && ./mvnw verify                    # API: unit + Testcontainers integration (needs Docker)
pnpm test                                       # all TypeScript packages, web (Vitest) and mobile (jest-expo)
pnpm lint && pnpm typecheck
pnpm --filter @pocketwise/web test:e2e          # Playwright; needs API + web running (see playwright.config.ts)
```

## Development commands

| Command | What it does |
| --- | --- |
| `pnpm dev:infra` | Start Postgres + Mailpit |
| `pnpm dev:web` | Next.js dev server |
| `pnpm dev:mobile` | Expo dev server |
| `pnpm build` | Build everything that has a build script |
| `pnpm --filter @pocketwise/mobile export:check` | Bundle the iOS app (CI sanity check) |
| `pnpm format` | Prettier |

## Documentation

- Product: [PRD](docs/product/PRD.md) · [Privacy & compliance notes](docs/product/PRIVACY_AND_COMPLIANCE.md)
- Architecture: [System](docs/architecture/SYSTEM_ARCHITECTURE.md) · [Tech stack & decisions](docs/architecture/TECH_STACK.md)
- [Database](docs/database/DATABASE_DESIGN.md) · [API](docs/api/API_SPECIFICATION.md)
- [Roadmap](docs/development/ROADMAP.md) · [Contributing](docs/development/CONTRIBUTING.md)
- [Showcase site](https://unnotedme.github.io/pocketwise/) (source in [docs/showcase](docs/showcase/))
