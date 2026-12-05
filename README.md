# DAZÉ by Disha

The online store for Dazé, playful printed sets, tops, dresses and bottoms. It covers:
- shopping and checkout with Razorpay
- shipping and exchanges
- suggestions shaped by what shoppers browse
- an admin console for the founder

## What it's made of

| Part | Stack | Lives in | Hosted on |
|---|---|---|---|
| API | Java 25, Spring Boot 4.1, Postgres, Flyway | `backend/` | Render (Starter, 512 MB) |
| Storefront and console | Next.js 16, React, Tailwind | `frontend/` | Vercel |
| Database | Postgres 17 | — | Neon |

The storefront's server passes every `/api` call on to the API with a shared secret, so browsers only ever
talk to one site. Photos and videos live on Cloudinary. Email goes through Gmail until there's a domain.

## Running it locally

You need Java 25, Maven, Node 22 and Docker.

```bash
docker compose up -d
```

```bash
cd backend && mvn spring-boot:run -Dspring-boot.run.profiles=local
```

```bash
cd frontend && npm install && npm run dev
```

The storefront needs `frontend/.env.local`:

```
API_ORIGIN=http://localhost:8080
PROXY_SECRET=local-dev-proxy-secret-change-me-0123456789
```

Then open http://localhost:3000.
- **Postgres:** `docker compose` starts it on port 5432 (user, password and database are all `daze`). The
  API creates the tables on first start.
- **Admin console:** it's off until `ADMIN_PATH` and `ADMIN_TOTP_KEY` are set; see
  [docs/admin-setup.md](docs/admin-setup.md).
- **Email:** in local mode, emails stay in memory instead of being sent.

## Tests

| What | Command |
|---|---|
| API (unit and integration, uses Testcontainers) | `cd backend && mvn test` |
| Storefront components | `cd frontend && npm test` |
| Lint and types | `cd frontend && npm run lint && npx tsc --noEmit` |
| Browser tests (starts its own API and storefront) | `cd frontend && npx playwright test` |
| Memory inside Render's 512 MB | `bash scripts/memory-check.sh` |

GitHub Actions runs the first four, plus a dependency audit, on every push and pull request. Dependabot
proposes library updates every Monday.

## Deploying

Neon first, then Render (from [`render.yaml`](render.yaml)), then Vercel, then Razorpay's webhook. Every
step is in [docs/deploy.md](docs/deploy.md), and every variable is explained in
[`.env.example`](.env.example). After that, a push to `main` deploys both parts.

## Docs

- [deploy.md](docs/deploy.md): setting up hosting, email, payments and the first admin
- [launch-checklist.md](docs/launch-checklist.md): what must be true before customers arrive
- [runbook.md](docs/runbook.md): what to do when something breaks
- [admin-setup.md](docs/admin-setup.md): the console, refunds and shipments that didn't confirm, Cloudinary
- [delhivery-setup.md](docs/delhivery-setup.md): the courier
- [recommendations.md](docs/recommendations.md): how suggestions work and what's stored
- [pincodes.md](docs/pincodes.md): the pincode data behind address autofill
- [specs/](docs/specs): the store's design
- [superpowers/plans/](docs/superpowers/plans): the build plans and the decisions made along the way
