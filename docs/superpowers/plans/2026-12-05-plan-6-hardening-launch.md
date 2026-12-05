# Plan 6: Hardening & Launch Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the store safe and ready to deploy, and write down how to deploy it:
- CI that runs on GitHub, with dependency scanning
- strict security headers on the storefront and the API
- rate limits on checkout
- a production config guard
- a memory check inside the 512 MB budget
- deploy config, a README, a deploy guide, a runbook and a launch checklist

**Architecture:** No new services.
- **Storefront:** headers come from one tested module (`frontend/src/lib/security-headers.ts`) that `next.config.ts` applies.
- **API:** headers come from Spring Security's header writers.
- **Production guard:** a pure validator, run at startup only under the `prod` profile.
- **Memory check:** the real Docker image under `--memory=512m`.
- **Deploy config:** a Render blueprint (`render.yaml`). Vercel is set up from its dashboard and documented.

**Tech Stack:**
- Spring Boot 4.1.3 / Java 25
- Next.js 16 (cacheComponents and partial prefetching are on)
- GitHub Actions: Dependabot and OSV-Scanner
- Docker
- k6 (a script only; it runs against Render at deploy time)

**Spec:** `docs/specs/2026-11-27-daze-store-design.md`:
- §3 Constraints (Render Starter 512 MB, Neon, free tiers)
- §8 "Platform hardening (OWASP Top 10)"
- §11 "Testing and delivery" (k6 memory check, GitHub Actions with dependency scans, a README with deploy steps)
- §13 (Neon compute budget)

The roadmap row 6 lists: strict CSP, dependency scanning, k6 memory check, deploy, README/runbook, pre-launch security review.

## Global Constraints

- Secrets only in environment variables. Every variable the code reads is documented in `.env.example`.
- **CSP:** allows Razorpay (`checkout.razorpay.com` script; `api.razorpay.com` frames) and Cloudinary (`res.cloudinary.com` images and video; `api.cloudinary.com` uploads). It also sets `frame-ancestors 'none'`, plus HSTS, `X-Content-Type-Options`, `Referrer-Policy` and `Permissions-Policy`.
- **Rate limits** cover auth, search suggestions, events and checkout, per client IP, using the existing `RateLimitRule`s.
- One Render instance with 512 MB. The JVM flags in `backend/Dockerfile` are the budget.
- Payments stay prepaid only. Nothing in this plan changes money flows.
- **Commits:**
  - No attribution trailers of any kind.
  - Many small commits, one per step that leaves the tree green.
  - Push `main` to `origin` only at the end.
- Copy in docs is plain English for the founder. Code terms stay in code blocks.

## Review Focus

1. **A CSP that blocks the shop's own pages.** A violation on Razorpay checkout, Cloudinary photos, admin uploads or Next's inline flight scripts would break paying, browsing or the console. Test: Task 2's `e2e/security-headers.spec.ts` "no CSP violations" walk.
2. **A production deploy with a dev-only setting.** Examples: email provider `log`, insecure cookies, a localhost database, a short `PROXY_SECRET`, an `http://` storefront URL. The API should refuse to start and say which. Test: Task 4 `ProductionReadinessTest`.
3. **Checkout floods from one address.** Order creation, quotes and payment verification should 429, as login already does. Test: Task 3 `CheckoutRateLimitTest`.
4. **An environment variable the code reads but `.env.example` doesn't document,** so a deploy misses it. Test: Task 4 `EnvExampleTest` (backend) and `env-example.test.ts` (frontend).
5. **The API image going past 512 MB under a burst of browsing.** Test: Task 5 `scripts/memory-check.sh` against the built image.

---

### Task 1: CI that runs on GitHub, with dependency scanning

**Files:**
- Modify: `.github/workflows/ci.yml`
- Create: `.github/dependabot.yml`, `.github/workflows/dependency-scan.yml`

GitHub rejected the first run on `main` as "a workflow file issue". The frontend job has `if: hashFiles('frontend/package.json') != ''`, and `hashFiles` isn't available in a job-level `if`.

- [ ] **Step 1:** Remove that `if:` line. Expected: `python3 -c "import yaml,sys; yaml.safe_load(open('.github/workflows/ci.yml'))"` exits 0.
- [ ] **Step 2:** Add `npm audit --omit=dev --audit-level=high` to the frontend job, after `npm ci`. Expected: it exits 0 locally. If it doesn't, upgrade or rule on each advisory.
- [ ] **Step 3:** Add `.github/dependabot.yml`:
  - ecosystems: `maven` (`/backend`), `npm` (`/frontend`), `github-actions` (`/`)
  - weekly, Monday 09:00 Asia/Kolkata
  - at most 5 open PRs each
  - minor and patch updates grouped per ecosystem
- [ ] **Step 4:** Add `.github/workflows/dependency-scan.yml`:
  - triggers: push to main, pull requests, and weekly
  - job 1: the reusable `google/osv-scanner-action` workflow over `backend/pom.xml` and `frontend/package-lock.json`
  - job 2: `actions/dependency-review-action` on pull requests
  - `permissions: contents: read`, plus `security-events: write` for the SARIF upload
- [ ] **Step 5:** Commit each file on its own: `ci: fix the frontend job condition`, `ci: audit production npm packages`, `ci: dependabot for maven, npm and actions`, `ci: osv scan and dependency review`.

Ruling recorded here: OSV-Scanner replaces OWASP dependency-check, because dependency-check needs an NVD API key and downloads a database of about 1 GB on every run. OSV covers GHSA and NVD advisories. The cost if wrong is a different advisory database.

### Task 2: Storefront security headers and CSP

**Files:**
- Create: `frontend/src/lib/security-headers.ts`, `frontend/src/lib/security-headers.test.ts`, `frontend/e2e/security-headers.spec.ts`
- Modify: `frontend/next.config.ts`

**Interfaces:**
- Produces: `securityHeaders(opts: { dev: boolean }): { key: string; value: string }[]` and `contentSecurityPolicy(opts: { dev: boolean }): string`.

Ruling: no nonces. Nonces force every page to render dynamically, and Next's CSP guide calls them incompatible with partial prerendering, which this app uses (`cacheComponents`). Use the guide's "without nonces" policy with everything else locked down.

- [ ] **Step 1: Write the failing unit tests.** `security-headers.test.ts`:
  - `cspLocksDownEverythingButTheShopsOwnHosts`. Directives, parsed into a map:
    - `default-src 'self'`
    - `script-src 'self' 'unsafe-inline' https://checkout.razorpay.com`
    - `style-src 'self' 'unsafe-inline'`
    - `img-src 'self' data: blob: https://res.cloudinary.com`
    - `media-src 'self' https://res.cloudinary.com`
    - `connect-src 'self' https://api.cloudinary.com https://*.razorpay.com`
    - `frame-src https://api.razorpay.com https://checkout.razorpay.com`
    - `font-src 'self' data:`
    - `object-src 'none'`
    - `base-uri 'self'`
    - `form-action 'self'`
    - `frame-ancestors 'none'`
    - `upgrade-insecure-requests`
  - `devAllowsEvalForFastRefresh`: `script-src` gains `'unsafe-eval'` only when `dev`, and `upgrade-insecure-requests` is left out in dev.
  - `headersIncludeHsts`: `Strict-Transport-Security: max-age=63072000; includeSubDomains`. There's no `preload`, because there's no domain yet. Keep the existing `nosniff`, `Referrer-Policy`, `X-Frame-Options: DENY` and `Permissions-Policy`.
- [ ] **Step 2: Run them.** `npx vitest run src/lib/security-headers.test.ts`. Expected: FAIL, module not found.
- [ ] **Step 3: Implement the module.** Change `next.config.ts` to use `securityHeaders({ dev: process.env.NODE_ENV !== "production" })`.
- [ ] **Step 4: Run them again.** Expected: PASS. Commit `feat(security): storefront CSP and HSTS`.
- [ ] **Step 5: Write `e2e/security-headers.spec.ts`.**
  - `"pages carry the CSP"`: the response for `/` has `content-security-policy` containing `frame-ancestors 'none'`, and `strict-transport-security`.
  - `"no CSP violations on a shopping walk"`:
    - Collect `securitypolicyviolation` events via an init script into `window.__csp`.
    - Also collect console messages containing "Content Security Policy".
    - Walk: home → product → add to bag → bag → sign-up → checkout page (fake payments mode) → the admin login page (`/${ADMIN_PATH}`).
    - Expect both lists to be empty.
- [ ] **Step 6: Run** `npx playwright test e2e/security-headers.spec.ts`. Expected: PASS. If a violation shows, fix the policy (never the test) and add the host to the unit test. Commit `test(e2e): CSP holds on the shopping walk`.

### Task 3: API security headers and checkout rate limits

**Files:**
- Modify: `backend/src/main/java/com/daze/security/SecurityConfig.java`
- Test: `backend/src/test/java/com/daze/security/SecurityHeadersTest.java`, `backend/src/test/java/com/daze/checkout/CheckoutRateLimitTest.java`

- [ ] **Step 1: Write the failing test** `SecurityHeadersTest.apiResponsesCarryStrictHeaders`. Request `GET /api/health` and a 404 path through the test client. Each response must have:
  - `Content-Security-Policy: default-src 'none'; frame-ancestors 'none'`
  - `Strict-Transport-Security` containing `max-age=63072000`
  - `X-Content-Type-Options: nosniff`
  - `X-Frame-Options: DENY`
  - `Referrer-Policy: strict-origin-when-cross-origin`
  - `Permissions-Policy: camera=(), microphone=(), geolocation=()`
- [ ] **Step 2: Run it.** Expected: FAIL on CSP and HSTS.
- [ ] **Step 3: Add the header writers.** HSTS is written on every request (`requestMatcher` any request), because TLS ends at Render and Vercel. Run: PASS. Commit `feat(security): strict headers on API responses`.
- [ ] **Step 4: Write the failing tests** `CheckoutRateLimitTest`. Each one checks that, from one address with a signed-in client, the request after the limit returns 429 with `Retry-After`. It's fine for the earlier requests to fail validation.
  - `creatingOrdersIsLimited`: POST `/api/account/checkout`, 20 per 15 minutes.
  - `quotesAreLimited`: POST `/api/account/checkout/quote`, 30 per minute.
  - `verifyingPaymentsIsLimited`: POST `/api/account/checkout/*/verify`, 20 per 15 minutes.
- [ ] **Step 5: Run them.** Expected: FAIL (no 429).
- [ ] **Step 6: Add the three `RateLimitRule`s.** Run the tests, then the whole `mvn test`. Expected: PASS, with the e2e suite still green. Commit `feat(security): rate limit checkout`.

### Task 4: Production guard and env documentation

**Files:**
- Create: `backend/src/main/java/com/daze/config/ProductionReadiness.java`, `backend/src/test/java/com/daze/config/ProductionReadinessTest.java`, `backend/src/test/java/com/daze/config/EnvExampleTest.java`, `frontend/src/test/env-example.test.ts`
- Modify: `.env.example`, `backend/src/main/resources/application.yml` (only if a variable is missing a default)

**Interfaces:**
- Produces: `ProductionReadiness.problems(org.springframework.core.env.Environment env): List<String>`, which is pure. There's also a `@Profile("prod")` `ApplicationListener<ApplicationEnvironmentPreparedEvent>` or `@Component`. On startup it throws `IllegalStateException` listing every problem.

- [ ] **Step 1: Write the failing tests** `ProductionReadinessTest`. Use `MockEnvironment`, starting from a complete valid prod environment.
  - `validProdConfigHasNoProblems`: the valid environment gives an empty list.
  - Each of these gives a problem naming the variable:
    - `daze.email.provider=log` → `DAZE_EMAIL_PROVIDER`
    - `daze.cookies.secure=false` → `COOKIES_SECURE`
    - a `spring.datasource.url` containing `localhost` or `127.0.0.1` → `DATABASE_URL`
    - `daze.proxy.secret` shorter than 32 characters → `PROXY_SECRET`
    - a `daze.frontend-url` that doesn't start with `https://` → `FRONTEND_URL`
    - a blank Razorpay key id, secret or webhook secret → `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET` or `RAZORPAY_WEBHOOK_SECRET`
    - a set `daze.test-routes` flag → `ENABLE_TEST_ROUTES` (only if the API has such a flag; otherwise skip this case)
  - `testRazorpayKeysAreAllowedButFlagged`: `rzp_test_…` is not a problem. `ProductionReadiness.warnings(env)` names it instead, so a soft launch on test keys is possible.
  - Read the real property names from `application.yml` and `DazeProperties` before writing these.
- [ ] **Step 2: Run them.** Expected: FAIL, class not found.
- [ ] **Step 3: Implement it, plus the prod-profile startup hook.** The startup hook logs the warnings. Run: PASS. Commit `feat(config): refuse to start in prod with dev settings`.
- [ ] **Step 4: Write the failing test** `EnvExampleTest.everyVariableTheApiReadsIsDocumented`. Collect every `${NAME` or `${NAME:` in `application.yml`, and require each NAME as `NAME=` in `/.env.example` (repo root, read relative to the backend module).
- [ ] **Step 5: Write the failing test** `frontend/src/test/env-example.test.ts`. Do the same for every `process.env.X` in `frontend/src/**` and `frontend/*.ts`, except `NODE_ENV` and `CI`.
- [ ] **Step 6: Run both.** Expected: FAIL only if something is missing. If both pass immediately, ledger that as a finding (the docs were already complete) and keep the tests as guards.
- [ ] **Step 7: Fill `.env.example`.** Run: PASS. Add `SPRING_PROFILES_ACTIVE=prod` to the backend section with a comment. Commit `docs(env): every variable documented, guarded by tests`.

### Task 5: Memory check inside 512 MB

**Files:**
- Create: `scripts/memory-check.sh`, `scripts/k6/storefront.js`

- [ ] **Step 1: Write `scripts/k6/storefront.js`.**
  - `BASE_URL` comes from env and points at the storefront.
  - Stages: 30 s up to 20 virtual users, 2 min at 20, then 30 s down.
  - Each iteration:
    - GET `/`
    - GET `/api/products?sort=featured`
    - GET a random product page from the list
    - GET `/api/search/suggest?q=<random 3 letters>`
    - GET `/api/recommendations/for-you?recent=<slug>`
    - sleep 1–3 s
  - Thresholds: `http_req_failed < 1%`, `p(95) < 800ms`. A 429 counts as expected.
- [ ] **Step 2: Write `scripts/memory-check.sh`.**
  - Builds `backend/Dockerfile` as `daze-api:check`.
  - Runs it with `--memory=512m --cpus=0.5`, against the compose Postgres (`host.docker.internal:5432`), with the test-safe env and `SPRING_PROFILES_ACTIVE` unset.
  - Waits for `/api/health`.
  - Fires 3,000 requests at concurrency 20 over the same API routes, using `xargs -P 20 curl`, so no k6 install is needed locally.
  - Samples `docker stats --no-stream` every 2 s.
  - Prints the peak memory, exits non-zero if the container is OOM-killed or the peak is over 460 MB, then removes the container.
- [ ] **Step 3: Run** `bash scripts/memory-check.sh`. Expected: exit 0, with the peak printed. Record the peak in the ledger. Commit `chore(ops): memory check for the 512 MB API image and a k6 storefront run`.

### Task 6: Deploy config and docs

**Files:**
- Create: `render.yaml`, `README.md` (repo root), `docs/deploy.md`, `docs/runbook.md`, `docs/launch-checklist.md`
- Modify: `frontend/README.md` (replace the create-next-app boilerplate with a pointer to the root README), `docs/superpowers/plans/README.md` (row 6)

- [ ] **Step 1: `render.yaml`.** One `web` service:
  - `runtime: docker`, `dockerfilePath: ./backend/Dockerfile`, `dockerContext: ./backend`
  - `plan: starter`, `region: singapore`
  - `healthCheckPath: /api/health`
  - `envVars` lists every backend variable from `.env.example` with `sync: false`, and `SPRING_PROFILES_ACTIVE=prod`
  - Validate with `python3 -c "import yaml; yaml.safe_load(open('render.yaml'))"`.
  - Commit `chore(deploy): render blueprint`.
- [ ] **Step 2: `docs/deploy.md`.** Write it in order:
  1. Neon (project in Mumbai, the pooled JDBC URL, user and password)
  2. Render (blueprint, env vars, health check)
  3. Vercel (root directory `frontend`, env vars, `CLIENT_IP_HEADER=x-forwarded-for`)
  4. Cloudinary (link to admin-setup)
  5. Email (Gmail app password now, Brevo later)
  6. Razorpay (live keys, webhook URL `/api/webhooks/razorpay` and its events)
  7. Courier (Delhivery now, Blue Dart when Plan 4d lands; link the setup doc)
  8. The first admin (link)
  9. The k6 run against the live site and the memory reading in Render's metrics
  10. A custom domain later (what changes: `FRONTEND_URL`, email, Razorpay site URL)

  Commit `docs: deploy guide`.
- [ ] **Step 3: `docs/runbook.md`.** For each situation, say what you see, then what to do:
  - site down: Render events, roll back a deploy on Render or Vercel
  - database full or slow: Neon usage, the 180-day event purge
  - payment taken but no order: link the Razorpay section
  - a refund didn't confirm, a shipment didn't confirm: link admin-setup
  - a leaked secret: rotate each secret, and what each rotation breaks (`ADMIN_TOTP_KEY`: never)
  - restore from Neon history
  - a dependency alert from Dependabot

  Commit `docs: runbook`.
- [ ] **Step 4: `docs/launch-checklist.md`.** Tick boxes for what must be true before customers arrive:
  - live keys
  - webhook tested
  - legal name in the footer (spec §15)
  - pickup address
  - a test order end to end with a refund
  - email deliverability
  - admin enrolled with recovery codes stored
  - CI green
  - Dependabot on
  - k6 run passed
  - backups understood

  Commit `docs: launch checklist`.
- [ ] **Step 5: Root `README.md` and `frontend/README.md`.**
  - Root: what the store is, the stack, local setup (Docker Postgres, `mvn spring-boot:run -Dspring-boot.run.profiles=local`, `npm run dev`), tests (mvn, vitest, Playwright), a map of the docs, and deploy in one paragraph that links `docs/deploy.md`.
  - `frontend/README.md` points at the root README.
  - Update roadmap row 6.

  Commit `docs: project readme`.
- [ ] **Step 6: Run everything.** `mvn test`, `npx vitest run --maxWorkers=2`, lint, `tsc`, then the full Playwright suite. Expected: all green.

### Final: pre-launch security review

The final whole-branch review is the pre-launch security review. It reads the branch diff, and also the whole app's auth, admin, payment, webhook, upload and consent paths, against spec §8.
