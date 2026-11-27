# Plan 1: Foundation & Storefront Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A running Dazé store where a visitor can browse Collection 1, search, filter, sort, view products, add to a local cart, sign up, log in, verify their email, reset a forgotten password and manage their account. All of it is backed by a secured Spring Boot API.

**Architecture:** A monorepo with `backend/` (Java 25, Spring Boot 4.1, Postgres via Flyway, server-side sessions in Postgres) and `frontend/` (Next.js 16 App Router). The browser only talks to the Next.js origin. A Next.js route handler at `/api/[...path]` proxies to Spring Boot and adds a shared proxy secret and the real client IP. The backend rejects proxied routes that arrive without the secret. Catalogue pages are server-rendered with ISR. Cart state lives in `localStorage` in this plan.

**Tech Stack:**
- **Backend:** Java 25, Spring Boot 4.1.3 (webmvc, security, data-jpa, flyway, session-jdbc, validation, mail, thymeleaf, cache, actuator), PostgreSQL 17, Caffeine, Bucket4j 8.23.0, Testcontainers 2.0.5, JUnit 5.
- **Frontend:** Next.js 16.4.x, TypeScript, Tailwind CSS 4.3, Framer Motion 14, Lenis 1.3, Zustand, react-markdown, Vitest + Testing Library, Playwright.

**Spec:** `docs/specs/2026-11-27-daze-store-design.md`

**Deviation from spec §5 (recorded here and in the spec):** the spec says Vercel *rewrites* proxy `/api/*`. This plan uses a Next.js route handler instead. A rewrite can't attach a secret header, so with rewrites the Render URL would be directly callable and the client IP spoofable, and rate limits could be bypassed. The route handler fixes both and runs on Vercel and on Cloudflare (OpenNext).

## Global Constraints

- Java 25 toolchain; Spring Boot `4.1.3` (do not use 4.2.0, which is under two weeks old).
- Package root `com.daze`; package-by-feature (`auth`, `user`, `catalog`, `content`, `newsletter`, `common`, `security`, `email`, `config`).
- All primary keys are `uuid` defaulting to `gen_random_uuid()`; never expose sequential ids.
- Money is integer paise (`bigint`). Display as `₹1,274` (Indian grouping, no decimals).
- Sizes are exactly `XS, S, M, L`.
- Every request DTO uses Bean Validation; every error response is RFC 9457 `ProblemDetail` JSON.
- Session cookie `DAZE_SESSION`: `HttpOnly`, `SameSite=Lax`, `Secure` when `daze.cookies.secure=true` (prod). Customer session timeout `7d`.
- CSRF: `CookieCsrfTokenRepository.withHttpOnlyFalse()`, cookie `XSRF-TOKEN`, header `X-XSRF-TOKEN`.
- Password rules: 10–128 characters, rejected if found in Have I Been Pwned (k-anonymity range API, fail-open on timeout > 2 s).
- Logs never contain email, phone, address or tokens.
- Brand copy is lowercase in navigation and labels. Product names are stored in title case and lowercased by CSS.
- Palette: `--pink #E58BB0`, `--pink-deep #C2457E`, `--blush #FBE4EE`, `--cream #FFF8F3`, `--ink #1F1A1C`.
- Fonts: display `Fredoka` (600), body `DM Sans`, both via `next/font/google`.
- The logo shows a `™` mark above it. The footer shows `© 2026 {NEXT_PUBLIC_LEGAL_NAME}. Dazé is a registered company.`
- Contact: `hey.shopdaze@gmail.com`, `+91 92848 30809`, Instagram `https://www.instagram.com/shopdaze.in`.
- Docker Desktop must be running for backend tests (Testcontainers).

## Review Focus

1. **Emails typed with stray case or spaces** (`"  Disha@Gmail.COM "`) must hit the same account at signup, login and forgot-password. Test: Task 3 `emailIsNormalisedEverywhere`.
2. **Search text with operators, quotes, `%`, emoji or SQL-looking input** must return 200 (possibly empty), never 500. Test: Task 5 `hostileSearchInputNeverErrors`.
3. **Malformed filter params** (`minPrice=abc`, `sort=bogus`, `page=-1`, `pageSize=10000`) must give a 400 for invalid values and be clamped where sensible (`pageSize` max 48), never 500. Test: Task 5 `malformedFiltersAreRejectedOrClamped`.
4. **Unicode names** (`Dazé`, Devanagari, emoji) are stored and returned intact. Control characters are stripped and the 80-character limit is enforced. Test: Task 6 `unicodeNamesRoundTrip`.
5. **Oversized passwords** (10,000 chars) at signup, login and reset are rejected with 400 *before* hashing, so they can't be used to tie up the server's CPU. Test: Task 3 `hugePasswordRejectedBeforeHashing`.

---

## File structure

```
Daze/
├─ .github/workflows/ci.yml
├─ .gitignore
├─ docker-compose.yml                 # local Postgres 17
├─ .env.example                       # every env var, documented
├─ docs/
├─ scripts/assets/                    # image processing scripts (Task 8)
├─ backend/
│  ├─ pom.xml
│  ├─ Dockerfile
│  └─ src/
│     ├─ main/java/com/daze/
│     │  ├─ DazeApplication.java
│     │  ├─ common/       ApiExceptionHandler, NotFoundException, ConflictException, BadRequestException, TextSanitizer
│     │  ├─ security/     SecurityConfig, ProxySecretFilter, ClientIpResolver, RateLimiter, RateLimitFilter, JsonAuthEntryPoint, SessionInvalidator
│     │  ├─ user/         User, Role, UserStatus, UserRepository, Address, AddressRepository, AccountController, AddressController, AccountService
│     │  ├─ auth/         AuthController, AuthService, PasswordPolicy, PwnedPasswordChecker, HttpPwnedPasswordChecker, AuthToken, AuthTokenType, AuthTokenRepository, TokenService
│     │  ├─ email/        EmailSender, EmailMessage, SmtpEmailSender, LoggingEmailSender, EmailTemplates, TestEmailController (@Profile e2e)
│     │  ├─ catalog/      Category, Collection, Product, ProductImage, ProductVariant, *Repository, ProductQuery, ProductSearchRepository, CatalogService, CatalogController, SearchController, dto/*
│     │  ├─ content/      SiteContent, SiteContentRepository, ContentController
│     │  └─ newsletter/   NewsletterSubscriber, NewsletterRepository, NewsletterController
│     ├─ main/resources/
│     │  ├─ application.yml, application-local.yml, application-e2e.yml
│     │  ├─ db/migration/V1__extensions.sql … V8__seed_product_images.sql
│     │  └─ templates/email/*.html
│     └─ test/java/com/daze/ … (mirrors main) + TestcontainersConfiguration, ApiTestSupport
└─ frontend/
   ├─ package.json, next.config.ts, vitest.config.ts, playwright.config.ts
   ├─ public/brand/, public/products/<slug>/
   └─ src/
      ├─ app/  layout.tsx, page.tsx, shop/, shop/[category]/, categories/, collections/[slug]/, products/[slug]/, search/,
      │        about/, contact/, policies/[slug]/, login/, signup/, forgot-password/, reset-password/, verify-email/, account/,
      │        api/[...path]/route.ts
      ├─ components/ layout/, product/, cart/, search/, auth/, ui/
      ├─ lib/  api.ts (browser client), server-api.ts (server fetch), format.ts, cart-store.ts, consent.ts
      └─ styles/globals.css
```

---

### Task 1: Repository, backend skeleton, database, CI

**Files:**
- Create: `.gitignore`, `docker-compose.yml`, `.env.example`, `.github/workflows/ci.yml`
- Create: `backend/pom.xml`, `backend/Dockerfile`, `backend/src/main/java/com/daze/DazeApplication.java`
- Create: `backend/src/main/resources/application.yml`, `application-local.yml`, `db/migration/V1__extensions.sql`
- Test: `backend/src/test/java/com/daze/TestcontainersConfiguration.java`, `backend/src/test/java/com/daze/HealthEndpointTest.java`

**Interfaces:**
- Produces: `TestcontainersConfiguration` (`@TestConfiguration`, `@Bean @ServiceConnection PostgreSQLContainer` on image `postgres:17-alpine`). Every later integration test does `@Import(TestcontainersConfiguration.class)`.
- Produces: `GET /api/health` → `200 {"status":"UP"}` (actuator, base path `/api`, only `health` exposed).

- [ ] **Step 1:** `git init` in `Daze/`. Write `.gitignore` covering `target/`, `node_modules/`, `.next/`, `.env*` except `.env.example`, `*.HEIC`, `scripts/assets/raw/`, `.DS_Store`.
- [ ] **Step 2: Write the failing test** `HealthEndpointTest.healthIsUp()`: `@SpringBootTest(webEnvironment = RANDOM_PORT)`, GET `/api/health`, assert status 200 and JSON `status == "UP"`.
- [ ] **Step 3:** Run `cd backend && mvn -q test -Dtest=HealthEndpointTest`. Expected: FAIL (no project / context fails).
- [ ] **Step 4: Implement** `pom.xml` (parent `spring-boot-starter-parent:4.1.3`, `java.version` 25; starters listed in Tech Stack; `org.postgresql:postgresql`; `flyway-database-postgresql`; `com.github.ben-manes.caffeine:caffeine`; `com.bucket4j:bucket4j_jdk17-core:8.23.0`; `org.bouncycastle:bcprov-jdk18on:1.87`; test: `spring-boot-starter-test`, `spring-boot-testcontainers`, `org.testcontainers:testcontainers-postgresql` via BOM `2.0.5`, `spring-security-test`).
  - `application.yml`: `spring.jpa.open-in-view=false`, `ddl-auto=validate`, `hikari.maximum-pool-size=5`, `spring.session.timeout=7d`, `spring.threads.virtual.enabled=true`, `server.servlet.session.cookie.name=DAZE_SESSION`, and actuator exposure as above.
  - `V1__extensions.sql`: `create extension if not exists pg_trgm; create extension if not exists citext;`
  - `docker-compose.yml`: a `postgres:17-alpine` service on 5432 with db/user/password `daze`.
  - `application-local.yml` points at it.
  - `Dockerfile`: a multi-stage build (Maven build → `eclipse-temurin:25-jre-alpine`). It runs as a non-root user with
    `JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -Xss512k -XX:ReservedCodeCacheSize=64m -XX:MaxMetaspaceSize=128m"`.
- [ ] **Step 5:** Run the test again. Expected: PASS.
- [ ] **Step 6: CI.** `ci.yml` has two jobs on push and PR:
  - `backend`: Temurin 25, `mvn -B verify`.
  - `frontend`: Node 22, `npm ci && npm run lint && npm test && npm run build` in `frontend/`. Guard it with `if: hashFiles('frontend/package.json') != ''` until Task 7.
  - `.env.example` lists every variable introduced in this plan with a one-line comment each.
- [ ] **Step 7: Commit** `chore: scaffold monorepo, spring boot skeleton, CI`.

---

### Task 2: Security baseline: proxy secret, client IP, sessions, CSRF, headers, errors, rate limiting

**Files:**
- Create: `security/SecurityConfig.java`, `security/ProxySecretFilter.java`, `security/ClientIpResolver.java`, `security/RateLimiter.java`, `security/RateLimitFilter.java`, `security/JsonAuthEntryPoint.java`
- Create: `common/ApiExceptionHandler.java`, `common/NotFoundException.java`, `common/ConflictException.java`, `common/BadRequestException.java`
- Create: `db/migration/V2__spring_session.sql` (Spring Session JDBC Postgres schema)
- Test: `security/SecurityBaselineTest.java`, `security/RateLimiterTest.java`, `test/.../ApiTestSupport.java`

**Interfaces:**
- Produces: `ClientIpResolver.resolve(HttpServletRequest): String`. It returns the `X-Daze-Client-IP` header only when the request passed the proxy-secret check (attribute `daze.proxyVerified=true`), otherwise `request.getRemoteAddr()`.
- Produces: `RateLimiter.tryConsume(String bucketKey, RateLimitPolicy policy): boolean`, with `record RateLimitPolicy(String name, int capacity, Duration window)`. It uses an in-memory Caffeine map of Bucket4j buckets, expiring after 1 h idle.
- Produces: `RateLimitFilter`, configured with a list of `(HttpMethod, pathPattern, RateLimitPolicy, keyFn)`. Over the limit it returns `429` ProblemDetail with a `Retry-After` header. Later tasks register their routes in `SecurityConfig.rateLimitRules()`.
- Produces: `GET /api/csrf` → `204`, which sets the `XSRF-TOKEN` cookie.
- Produces: exception → status mapping: `NotFoundException` 404, `ConflictException` 409, `BadRequestException` 400, `MethodArgumentNotValidException` 400 with `errors: {field: message}`, anything else 500 with the generic detail "something went wrong" and no stack trace.
- Produces (test): `ApiTestSupport`, a base class with `MockMvc` helpers that add the proxy secret header, plus `csrf()`, `asUser(email)`, `json(...)`.

- [ ] **Step 1: Write failing tests** in `SecurityBaselineTest`:
  - `requestWithoutProxySecretIsRejected`: GET `/api/csrf` without `X-Daze-Proxy-Secret` → 403. Same with a wrong secret → 403.
  - `healthAndWebhooksBypassProxySecret`: GET `/api/health` without the secret → 200.
  - `unauthenticatedAccountAccessIs401Json`: GET `/api/account/me` → 401, `Content-Type: application/problem+json`.
  - `postWithoutCsrfIs403`: POST `/api/auth/login` with the secret but no CSRF token → 403.
  - `securityHeadersPresent`: any response has `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: strict-origin-when-cross-origin`, and `Cache-Control` containing `no-store` on `/api/account/**`.
  - `clientIpTrustedOnlyWithSecret`: a test controller under `@TestConfiguration` echoes the resolved IP. With the secret plus `X-Daze-Client-IP: 1.2.3.4` it returns `1.2.3.4`. Without the secret the request is rejected before reaching it.
- [ ] **Step 2:** `RateLimiterTest.sixthCallInWindowIsRefused`: a policy with capacity 5 and a 15-min window. Calls 1–5 return `true`, call 6 returns `false`, and a different key is still `true`.
- [ ] **Step 3:** Run `mvn -q test -Dtest='SecurityBaselineTest,RateLimiterTest'`. Expected: FAIL.
- [ ] **Step 4: Implement.**
  - `ProxySecretFilter` runs before Spring Security. It applies to `/api/**` except `/api/health` and `/api/webhooks/**`. It compares the header to `daze.proxy.secret` with `MessageDigest.isEqual`. Missing or wrong → 403 ProblemDetail.
  - `SecurityConfig`: stateful sessions; `sessionFixation().changeSessionId()`; CSRF as in Global Constraints, with the `CsrfTokenRequestAttributeHandler` (non-XOR, so the SPA can echo the raw cookie value); `formLogin`, `httpBasic` and `logout` disabled (handled in Task 3); `/api/account/**` authenticated; everything else `permitAll` for now; `JsonAuthEntryPoint` and access-denied handler write ProblemDetail; headers as tested.
  - `V2__spring_session.sql` is copied from Spring Session's `schema-postgresql.sql`, with `spring.session.jdbc.initialize-schema=never`.
- [ ] **Step 5:** Run the same tests. Expected: PASS.
- [ ] **Step 6: Commit** `feat(security): proxy secret, sessions, csrf, headers, rate limiter`.

---

### Task 3: Users, signup, login, logout, lockout

**Files:**
- Create: `db/migration/V3__users.sql` (`users`, `auth_tokens`, `addresses`)
- Create: `user/User.java`, `user/Role.java`, `user/UserStatus.java`, `user/UserRepository.java`, `user/AccountController.java` (only `GET /api/account/me` here)
- Create: `auth/AuthController.java`, `auth/AuthService.java`, `auth/PasswordPolicy.java`, `auth/PwnedPasswordChecker.java`, `auth/HttpPwnedPasswordChecker.java`, `auth/dto/*`
- Create: `common/TextSanitizer.java`, `security/SessionInvalidator.java`
- Test: `auth/AuthFlowTest.java`, `auth/PasswordPolicyTest.java`, `auth/HttpPwnedPasswordCheckerTest.java`

**Schema (V3):**
- `users(id uuid pk, email citext unique not null, password_hash text not null, full_name text not null, phone text, role text not null default 'CUSTOMER', status text not null default 'ACTIVE', email_verified_at timestamptz, failed_login_count int not null default 0, locked_until timestamptz, totp_secret_enc bytea, mfa_enabled boolean not null default false, created_at timestamptz not null default now(), deleted_at timestamptz)`.
- `auth_tokens(id uuid pk, user_id uuid fk, type text, token_hash char(64) unique, expires_at timestamptz, used_at timestamptz, created_at timestamptz)`.
- `addresses(id uuid pk, user_id uuid fk on delete cascade, name text, phone text, line1 text, line2 text, city text, state text, pincode char(6), is_default boolean, created_at timestamptz)`.

**Interfaces:**
- Produces: `PasswordPolicy.validate(String raw): void`. It throws `BadRequestException("password must be 10–128 characters")` or `BadRequestException("this password has appeared in a data breach — choose another")`.
- Produces: `PwnedPasswordChecker.isPwned(String raw): boolean`. `HttpPwnedPasswordChecker` calls `https://api.pwnedpasswords.com/range/{first5}` with the `Add-Padding: true` header and a 2 s timeout, and returns `false` on any error. Tests use a fake bean.
- Produces: `TextSanitizer.cleanName(String): String`. It applies NFC normalisation, strips control characters, trims and collapses whitespace. The 1–80 length check happens after cleaning.
- Produces: `SessionInvalidator.invalidateAll(String email)`. It uses `FindByIndexNameSessionRepository` to delete all sessions for that principal.
- Produces endpoints:
  - `POST /api/auth/signup {email, password, fullName}` → `201 MeResponse`. It logs the user in, sends a verification email (Task 4 wires the sender; here it calls `AuthService.onSignup` hook). Duplicate email → 409 "an account with this email already exists".
  - `POST /api/auth/login {email, password}` → `200 MeResponse`; failure → 401 "invalid email or password" (identical body for an unknown email). A locked account gets the same 401.
  - `POST /api/auth/logout` → `204` (invalidates the session, clears the cookie).
  - `GET /api/account/me` → `MeResponse(id, email, fullName, phone, emailVerified)`.
- Lockout: 5 consecutive failures → `locked_until = now + 15 min`; a successful login resets the counter.
- Rate limits (registered in `SecurityConfig.rateLimitRules()`): login 10 per 15 min per IP; signup 5 per hour per IP.
- Passwords are hashed with `Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8()`.
- Emails are normalised by trimming and lowercasing before any lookup or insert.
- On login the session id is rotated and a `SecurityContext` holding a `UsernamePasswordAuthenticationToken(email, null, [ROLE_CUSTOMER])` is stored via `HttpSessionSecurityContextRepository`.

- [ ] **Step 1: Write failing tests** in `AuthFlowTest`:
  - `signupCreatesArgon2UserAndLogsIn`: 201; `me` works on the same session; the DB `password_hash` starts with `$argon2id$`.
  - `duplicateSignupIs409`.
  - `loginWithWrongPasswordAndUnknownEmailLookIdentical`: both 401 with equal bodies.
  - `fiveFailuresLockAccount`: after 5 wrong attempts, the correct password → 401; with the clock advanced 16 min (inject `Clock` bean) → 200.
  - `loginRotatesSessionId`: the session cookie value differs before and after login.
  - `logoutInvalidatesSession`: `me` after logout → 401.
  - `meNeverLeaksSecrets`: the response JSON has no `passwordHash`, `totpSecretEnc` or `failedLoginCount` keys.
  - `emailIsNormalisedEverywhere` *(Review Focus 1)*: sign up with `"  Disha@Gmail.COM "`, log in with `"disha@gmail.com"` → 200; a second signup with `"DISHA@gmail.com"` → 409.
  - `hugePasswordRejectedBeforeHashing` *(Review Focus 5)*: a 10,000-char password at signup and login → 400, and a spy on `PasswordEncoder` records zero calls.
  - `loginIsRateLimited`: the 11th login attempt from the same IP in a window → 429.
- [ ] **Step 2:** `PasswordPolicyTest`: 9 chars → error, 129 chars → error, a pwned password (fake checker returns true) → error, a valid one → no error. `HttpPwnedPasswordCheckerTest` uses a `MockRestServiceServer` (or WireMock) response containing the suffix → `true`; a timeout → `false`.
- [ ] **Step 3:** Run `mvn -q test -Dtest='AuthFlowTest,PasswordPolicyTest,HttpPwnedPasswordCheckerTest'`. Expected: FAIL.
- [ ] **Step 4: Implement** per the Interfaces. Password length is validated in the DTO (`@Size(max=128)`) so oversized input never reaches the encoder.
- [ ] **Step 5:** Run the tests. Expected: PASS.
- [ ] **Step 6: Commit** `feat(auth): signup, login, logout, lockout, password policy`.

---

### Task 4: Email sending, email verification, forgot/reset password

**Files:**
- Create: `email/EmailSender.java`, `email/EmailMessage.java`, `email/SmtpEmailSender.java`, `email/LoggingEmailSender.java`, `email/EmailTemplates.java`, `email/TestEmailController.java`
- Create: `templates/email/verify-email.html`, `reset-password.html`, `password-changed.html` (Thymeleaf, inline-styled, pink header with the wordmark text "dazé", lowercase copy)
- Create: `auth/AuthToken.java`, `auth/AuthTokenType.java`, `auth/AuthTokenRepository.java`, `auth/TokenService.java`
- Create: `resources/application-e2e.yml`
- Modify: `auth/AuthController.java`, `auth/AuthService.java`
- Test: `auth/TokenServiceTest.java`, `auth/PasswordResetFlowTest.java`, `auth/EmailVerificationFlowTest.java`, `email/TestEmailControllerProfileTest.java`

**Interfaces:**
- Produces: `interface EmailSender { void send(EmailMessage m); }` with `record EmailMessage(String to, String subject, String html, String text)`.
  - `SmtpEmailSender` is active when `daze.email.provider=smtp`. It uses `JavaMailSender`; from is `"Dazé <${daze.email.from}>"`; it runs `@Async` on a virtual-thread executor so a slow SMTP server doesn't block requests.
  - `LoggingEmailSender` is the default otherwise. It logs subject and recipient domain only, and keeps the last 50 messages in memory (`List<EmailMessage> recent()`).
- Produces: `EmailTemplates.verifyEmail(String name, String link)`, `.resetPassword(String name, String link)`, `.passwordChanged(String name)`, each returning `EmailMessage`.
- Produces: `TokenService.issue(UUID userId, AuthTokenType type, Duration ttl): String`, which returns the raw token (32 bytes `SecureRandom`, base64url, no padding) and stores only its SHA-256 hex. `TokenService.consume(String raw, AuthTokenType type): UUID`, which returns the user id or throws `BadRequestException("this link is invalid or has expired")`; single use, enforced atomically with `update … set used_at = now() where token_hash = ? and used_at is null and expires_at > now() returning user_id`. Issuing a new token of the same type invalidates the user's earlier unused ones.
- TTLs: `VERIFY_EMAIL` 24 h, `RESET_PASSWORD` 30 min.
- Links: `${daze.frontend-url}/verify-email?token=…`, `${daze.frontend-url}/reset-password?token=…`.
- Produces endpoints:
  - `POST /api/auth/verify-email {token}` → 204, sets `email_verified_at`.
  - `POST /api/auth/resend-verification` (authenticated) → 202; 3 per hour per user.
  - `POST /api/auth/forgot-password {email}` → **always** 202 with body `{"message":"if an account exists for that email, we've sent a reset link"}`; 5 per hour per IP and 3 per hour per email.
  - `POST /api/auth/reset-password {token, password}` → 204. It applies `PasswordPolicy`, updates the hash, clears the lockout, calls `SessionInvalidator.invalidateAll(email)`, and sends the password-changed email.
- Produces (profile `e2e` only): `GET /api/test/emails/latest?to=` → the latest `EmailMessage` for that address from `LoggingEmailSender`.

- [ ] **Step 1: Write failing tests:**
  - `TokenServiceTest`:
    - `storesOnlyHash`: the DB `token_hash` equals sha256(raw) and never equals raw.
    - `consumeIsSingleUse`: the second consume throws.
    - `expiredTokenRejected`: with the clock advanced past the TTL, consume throws.
    - `newTokenInvalidatesOld`.
    - `wrongTypeRejected`: a VERIFY token used as RESET throws.
  - `PasswordResetFlowTest`:
    - `unknownEmailGets202AndNoEmail`.
    - `knownEmailGets202AndLink`: the recorded email contains `/reset-password?token=`.
    - `resetChangesPasswordAndKillsOtherSessions`: session A logged in → reset via token → A's `me` → 401; logging in with the new password → 200; the old password → 401; a password-changed email is recorded.
    - `resetTokenReuseIs400`.
    - `resetAppliesPasswordPolicy`: a 9-char password → 400 and the token is *not* consumed.
  - `EmailVerificationFlowTest`:
    - `signupSendsVerificationAndTokenVerifies`: `me.emailVerified` goes false → true.
  - `TestEmailControllerProfileTest`:
    - `notRegisteredOutsideE2eProfile`: the context has no `TestEmailController` bean under the default profile.
- [ ] **Step 2:** Run them. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces. For `resetAppliesPasswordPolicy`: validate the password *before* calling `consume`.
- [ ] **Step 4:** Run them. Expected: PASS. Also run the full suite `mvn -q test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(auth): email sender, verification and password reset`.

---

### Task 5: Catalogue schema, Collection 1 seed, catalogue and search API

**Files:**
- Create: `db/migration/V4__catalog.sql`, `db/migration/V5__seed_collection_1.sql`
- Create: `catalog/Category.java`, `Collection.java`, `Product.java`, `ProductImage.java`, `ProductVariant.java`, `ProductStatus.java`, their repositories
- Create: `catalog/ProductQuery.java`, `catalog/ProductSort.java`, `catalog/ProductSearchRepository.java`, `catalog/CatalogService.java`, `catalog/CatalogController.java`, `catalog/SearchController.java`, `catalog/dto/{ProductCard, ProductDetail, ProductPage, Facets, CategoryDto, CollectionDto, Suggestion}.java`
- Create: `config/CacheConfig.java` (Caffeine)
- Test: `catalog/CatalogApiTest.java`, `catalog/ProductSearchTest.java`

**Schema (V4):**
- `categories(id, slug unique, name, sort_order int, image_url text)`.
- `collections(id, slug unique, name, description, banner_url, sort_order)`.
- `products(id, slug unique, name, nickname, description, fabric_care, size_fit, colour_label, colour_families text[], pattern_tags text[], category_id fk, mrp_paise bigint, sale_price_paise bigint, status text default 'DRAFT', featured boolean default false, featured_rank int, sold_count int default 0, weight_grams int default 400, hsn_code text, created_at, updated_at)`.
  - The constraints are `check (sale_price_paise <= mrp_paise)` and `check (sale_price_paise > 0)`.
- `search_vector tsvector generated always as (setweight(to_tsvector('english', coalesce(name,'')), 'A') || setweight(to_tsvector('english', coalesce(nickname,'') || ' ' || coalesce(colour_label,'') || ' ' || array_to_string(pattern_tags,' ')), 'B') || setweight(to_tsvector('english', coalesce(description,'')), 'C')) stored`. It has a GIN index, plus a trigram GIN index on `lower(name || ' ' || coalesce(nickname,''))`.
- `product_collections(product_id, collection_id, pk both)`.
- `product_images(id, product_id fk, url text not null, cloudinary_public_id text, alt text, sort_order int)`.
- `product_variants(id, product_id fk, size text check in ('XS','S','M','L'), sku text unique, stock int not null check (stock >= 0), version bigint default 0, unique(product_id,size))`.

**Seed (V5):**
- Categories `sets`, `tops`, `dresses`, `bottoms` (sort 1–4).
- Collection `whats-on-the-menu`, named "what's on the menu?".
- All six products are `ACTIVE`, in that collection, `featured` in this order, with sizes XS–L at stock 10 each and SKU `DZ-{SLUGCODE}-{SIZE}`.
- `fabric_care` for all six: "Linen-cotton blend. Gentle hand wash or machine wash on a delicate cycle. Wash with similar colours. Do not bleach. Dry in shade and iron on low heat."
- Descriptions and `size_fit` are copied verbatim from spec source (brand doc, Collection 1). Sentence-case each first letter.

| slug | name | nickname | category | colour_label | colour_families | pattern_tags | mrp | sale |
|---|---|---|---|---|---|---|---|---|
| avocado-set | Avocado Set | green set | sets | Green / White | {green,white} | {stripe,print} | 169900 | 127400 |
| cherry-berry-top | Cherry Berry Top | red top | tops | Red / White | {red,white} | {check,print,tie-back} | 119900 | 89900 |
| vanilla-latte-mini-dress | Vanilla Latte Mini Dress | white dress | dresses | White | {white} | {solid} | 149900 | 112400 |
| lemonade-set | Lemonade Set | yellow set | sets | Yellow / White | {yellow,white} | {stripe} | 169900 | 127400 |
| pina-colada-pants | Pina Colada Pants | white pants | bottoms | White | {white} | {solid} | 129900 | 97400 |
| rosie-sip-mini-dress | Rosie Sip Mini Dress | peach striped dress | dresses | Multi-colour | {peach,pink,multi} | {stripe} | 149900 | 112400 |

**Interfaces:**
- Produces: `record ProductQuery(String q, String category, String collection, Set<String> sizes, Set<String> colours, Long minPrice, Long maxPrice, Boolean onSale, ProductSort sort, int page, int pageSize)`, where `ProductSort ∈ {FEATURED, NEWEST, PRICE_ASC, PRICE_DESC, BESTSELLING}` (query values `featured|newest|price_asc|price_desc|bestselling`).
  - `page` ≥ 0. `pageSize` defaults to 24 and is clamped to 1–48.
  - An unknown `sort` or non-numeric price → 400.
  - When `q` is present and no sort is given, results are ranked by relevance.
- Produces: `ProductSearchRepository.search(ProductQuery): ProductPage`, using dynamic SQL via `JdbcClient` with named parameters only. It returns `record ProductPage(List<ProductCard> items, long total, int page, int pageSize, Facets facets)`, where `Facets(List<String> sizes, List<String> colours, long minPrice, long maxPrice)` is computed over the filtered set ignoring its own facet.
- Produces: `record ProductCard(String slug, String name, String colourLabel, long mrp, long salePrice, int discountPercent, String image, String hoverImage, boolean soldOut)`.
  - `discountPercent` = `round(100 * (mrp - sale) / mrp)`.
  - `soldOut` = all variants have stock 0.
  - The size filter matches only variants with `stock > 0`.
- Produces: `record ProductDetail(... all card fields, nickname, description, fabricCare, sizeFit, category (slug,name), images List<ImageDto(url, alt)>, sizes List<SizeDto(size, inStock)>)`. Exact stock counts are never exposed.
- Search predicate when `q` present: `(search_vector @@ websearch_to_tsquery('english', :q) OR word_similarity(:q, lower(name || ' ' || coalesce(nickname,''))) > 0.35)`, ranked by `ts_rank(search_vector, websearch_to_tsquery('english', :q)) + word_similarity(...)` desc. `q` is trimmed and capped at 100 characters.
- Produces endpoints (public, cached with Caffeine for 5 min, cache names `categories`, `collections`, `productDetail`, `productSearch`):
  - `GET /api/categories` → `List<CategoryDto(slug, name, imageUrl, productCount)>`.
  - `GET /api/collections`, `GET /api/collections/{slug}` → `CollectionDto(slug, name, description, bannerUrl)`.
  - `GET /api/products?…` → `ProductPage`.
  - `GET /api/products/{slug}` → `ProductDetail`; 404 for an unknown or non-ACTIVE slug.
  - `GET /api/search/suggest?q=` → up to 6 `Suggestion(slug, name, image, salePrice)`; `q` shorter than 2 characters → `[]`; 30 per minute per IP.
- Produces: `CatalogService.evictAll()` (used by the admin in Plan 4).

- [ ] **Step 1: Write failing tests** in `CatalogApiTest`:
  - `listsSixActiveProducts`: total 6.
  - `filtersByCategory`: `category=sets` → slugs `{avocado-set, lemonade-set}`.
  - `sizeFilterIgnoresOutOfStock`: set cherry-berry-top `S` stock 0; `sizes=S` excludes it; `sizes=M` includes it.
  - `sortsByPriceAsc`: first item is `cherry-berry-top` (89900); last is one of the sets (127400).
  - `draftProductsHidden`: set lemonade-set to DRAFT → total 5, and its detail → 404.
  - `detailShowsDiscount`: avocado-set `mrp=169900`, `salePrice=127400`, `discountPercent=25`, sizes `XS,S,M,L` all `inStock=true`, and no `stock` field anywhere in the JSON.
  - `soldOutFlag`: all variants of pina-colada-pants at 0 → its card has `soldOut=true`.
  - `facetsReflectFilter`: `category=dresses` → colours include `white` and `peach` but not `yellow`.
  - `malformedFiltersAreRejectedOrClamped` *(Review Focus 3)*: `minPrice=abc` → 400; `sort=bogus` → 400; `page=-1` → 400; `pageSize=10000` → 200 with `pageSize == 48`.
- [ ] **Step 2: Write failing tests** in `ProductSearchTest`:
  - `typoStillFinds`: `q=lemonde` → first is `lemonade-set`.
  - `nicknameSearch`: `q=green set` → first is `avocado-set`.
  - `multiWordSearch`: `q=striped dress` → includes `rosie-sip-mini-dress`.
  - `suggestLimitsAndMinLength`: `q=a` → `[]`; `q=dr` → ≤ 6 results, all dresses first.
  - `hostileSearchInputNeverErrors` *(Review Focus 2)*: for each of `"'; drop table products; --"`, `"%"`, `"&|!:*"`, `"\"unterminated"`, `"🍒"`, and `"a".repeat(5000)`: `/api/products?q=` and `/api/search/suggest?q=` both return 200.
- [ ] **Step 3:** Run `mvn -q test -Dtest='CatalogApiTest,ProductSearchTest'`. Expected: FAIL.
- [ ] **Step 4: Implement** per the Schema and Interfaces. Map entities with JPA for writes and detail reads. Use `JdbcClient` for the search/list query.
- [ ] **Step 5:** Run them. Expected: PASS.
- [ ] **Step 6: Commit** `feat(catalog): schema, collection 1 seed, catalogue and search api`.

---

### Task 6: Account profile, addresses, account deletion, site content, newsletter

**Files:**
- Create: `user/Address.java`, `user/AddressRepository.java`, `user/AddressController.java`, `user/AccountService.java`, `user/IndianStates.java`; modify `user/AccountController.java`
- Create: `db/migration/V6__site_content.sql`, `db/migration/V7__newsletter.sql`
- Create: `content/SiteContent.java`, `content/SiteContentRepository.java`, `content/ContentController.java`
- Create: `newsletter/NewsletterSubscriber.java`, `newsletter/NewsletterRepository.java`, `newsletter/NewsletterController.java`
- Test: `user/AccountApiTest.java`, `user/AddressOwnershipTest.java`, `content/ContentApiTest.java`, `newsletter/NewsletterApiTest.java`

**Interfaces:**
- `PUT /api/account/profile {fullName, phone}` → `MeResponse`.
  - `phone` is optional; when present it must match `^[6-9]\d{9}$` after stripping spaces and a leading `+91`/`0`. It is stored as 10 digits.
  - `fullName` goes through `TextSanitizer.cleanName` and must be 1–80 characters.
- `GET /api/account/addresses` → list.
- `POST /api/account/addresses {name, phone, line1, line2?, city, state, pincode, isDefault}` → 201.
- `PUT /api/account/addresses/{id}` and `DELETE /api/account/addresses/{id}` → 200 / 204.
  - `pincode` must match `^[1-9]\d{5}$`.
  - `state` must be one of `IndianStates.ALL` (28 states + 8 union territories).
  - At most 10 addresses per user.
  - Setting `isDefault` unsets the user's other defaults.
  - **Another user's id → 404** (never 403).
- `DELETE /api/account {password}` → 204. It requires the correct password and anonymises the user:
  - `email = 'deleted-' || id || '@deleted.invalid'`, `full_name = 'Deleted user'`, `phone = null`
  - addresses deleted, `status = 'DISABLED'`, `deleted_at = now()`
  - all sessions invalidated

  Rate limit: 5 per hour per user.
- Site content: `site_content(key text pk, title text, body_markdown text, updated_at)`. V6 seeds the keys `about`, `privacy`, `returns-exchanges`, `shipping`, `terms` with the brand doc's text converted to Markdown, keeping its numbered headings. The About text ends with "With love,\nDisha." The privacy and terms "Last updated" lines read "27 November 2026", with the doc's "(GO THROUGH ONCE)" note removed.
  - `GET /api/content/{key}` → `{key, title, bodyMarkdown, updatedAt}`; unknown key → 404. Cached for 10 min.
- Newsletter: `newsletter_subscribers(id, email citext unique, consent_at, created_at)`.
  - `POST /api/newsletter {email}` → 202 whether new or existing (no enumeration).
  - 5 per hour per IP.

- [ ] **Step 1: Write failing tests:**
  - `AccountApiTest`:
    - `updatesProfile`.
    - `rejectsBadPhone`: `12345` → 400; `+91 98765 43210` → stored `9876543210`.
    - `deleteRequiresPassword`: wrong password → 401.
    - `deleteAnonymisesAndBlocksLogin`: after delete, logging in with the old email → 401, and the DB row has `status=DISABLED` and email ending in `@deleted.invalid`.
    - `unicodeNamesRoundTrip` *(Review Focus 4)*: `"Dazé दिशा 🌸"` round-trips intact; `"Disha\u0000\u0007"` → `"Disha"`; an 81-char name → 400.
  - `AddressOwnershipTest`:
    - `cannotReadUpdateOrDeleteOthersAddress`: user B's GET/PUT/DELETE on A's address id → 404, and A's address is unchanged.
    - `invalidPincode400`: `012345` and `12345` → 400.
    - `unknownState400`.
    - `defaultIsExclusive`.
    - `maxTenAddresses`.
  - `ContentApiTest`:
    - `returnsSeededPolicies`: `returns-exchanges` body contains "Exchange requests must be raised within 48 hours of delivery".
    - `unknownKey404`.
  - `NewsletterApiTest`:
    - `subscribeIsIdempotent202`.
    - `invalidEmail400`.
- [ ] **Step 2:** Run them. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run the full backend suite `mvn -q verify`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(account): profile, addresses, deletion, site content, newsletter`.

---

### Task 7: Frontend scaffold, design system, API proxy, layout shell

Invoke the `frontend-design` skill before writing UI in this task and in Tasks 9–11.

**Files:**
- Create: `frontend/` via `npx create-next-app@16.4.6 frontend --ts --eslint --app --src-dir --tailwind --import-alias "@/*" --use-npm`
- Create: `src/app/api/[...path]/route.ts`, `src/lib/api.ts`, `src/lib/server-api.ts`, `src/lib/format.ts`, `src/lib/consent.ts`
- Create: `src/styles/globals.css` (tokens), `src/app/layout.tsx`
- Create: `src/components/layout/{AnnouncementBar, Header, Footer, Logo, MobileMenu, SmoothScroll, CookieBanner}.tsx`, `src/components/ui/{Reveal, Button, Accordion, Modal, Drawer}.tsx`
- Create: `vitest.config.ts`, `src/test/setup.ts`
- Test: `src/lib/api.test.ts`, `src/lib/format.test.ts`, `src/app/api/[...path]/route.test.ts`, `src/components/layout/Header.test.tsx`, `src/components/layout/Footer.test.tsx`, `src/components/ui/Reveal.test.tsx`, `src/components/layout/CookieBanner.test.tsx`

**Interfaces:**
- Proxy route `src/app/api/[...path]/route.ts`:
  - It handles GET/POST/PUT/PATCH/DELETE and forwards to `${API_ORIGIN}/api/${path}${search}`.
  - It passes through the body, `Content-Type`, `Cookie` and `X-XSRF-TOKEN`, and adds `X-Daze-Proxy-Secret: ${PROXY_SECRET}` and `X-Daze-Client-IP` (the first value of `x-forwarded-for`, else `x-real-ip`).
  - It returns the status, body and all `Set-Cookie` headers unchanged.
  - It never forwards `/api/webhooks/**` (404) or `/api/test/**` unless `ENABLE_TEST_ROUTES=1`.
  - `runtime = 'nodejs'`, `dynamic = 'force-dynamic'`.
- `lib/api.ts`: `apiFetch<T>(path: string, init?: RequestInit & { json?: unknown }): Promise<T>`.
  - It sends credentials `same-origin`.
  - On non-GET requests it ensures the CSRF cookie exists (calling `GET /api/csrf` once if missing) and sets `X-XSRF-TOKEN` from the `XSRF-TOKEN` cookie.
  - It throws `ApiError { status: number; detail: string; errors?: Record<string,string> }`.
- `lib/server-api.ts`: `serverFetch<T>(path, { revalidate?: number, tags?: string[] })`. It is server-only (`import 'server-only'`), calls `API_ORIGIN` directly with the proxy secret, and defaults to `revalidate: 300`.
- `lib/format.ts`: `formatPaise(paise: number): string` → `"₹1,274"` via `Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR', maximumFractionDigits: 0 })`.
- `lib/consent.ts`: `getConsent(): 'essential' | 'all' | null` and `setConsent(v)`. These manage the cookie `daze_consent` (180 days, `SameSite=Lax`).
- Header nav (lowercase): `shop all → /shop`, `sets`, `tops`, `dresses`, `bottoms` → `/shop/{slug}`, `categories → /categories`, `about → /about`. Icons are search (opens overlay, Task 9), account (`/account` or `/login`) and cart (opens drawer, Task 10, with a count badge).
- `Logo`: `public/brand/logo.webp` with a superscript `™` positioned above the right edge; `alt="Dazé by Disha"`.
- `AnnouncementBar` text: `"25% off collection 1 · every order packed with your name on it"`.
- `Footer`:
  - links to `/policies/privacy`, `/policies/returns-exchanges`, `/policies/shipping`, `/policies/terms`, `/about`, `/contact`
  - contact email/phone with `mailto:` and `tel:+919284830809`
  - Instagram link (`rel="noopener noreferrer" target="_blank"`)
  - the newsletter form (Task 9 wires it)
  - the legal line from Global Constraints
- `Reveal`: fades and rises children (`y: 24 → 0`, `opacity 0 → 1`, 0.6 s, once, `viewport amount 0.2`). It renders children statically when `useReducedMotion()` is true.
- `CookieBanner`: shows when `getConsent() === null`. "accept all" sets `all`; "essential only" sets `essential`. Both options are equally prominent and both hide the banner.
- `next.config.ts`:
  - `images.remotePatterns` for `res.cloudinary.com`
  - headers `X-Content-Type-Options`, `Referrer-Policy`, `X-Frame-Options: DENY`, `Permissions-Policy: camera=(), microphone=(), geolocation=()` (the full CSP comes in Plan 6)
  - `poweredByHeader: false`

- [ ] **Step 1:** Scaffold. Add deps `framer-motion@14.14.0 lenis@1.3.29 zustand react-markdown server-only` and dev deps `vitest @vitejs/plugin-react jsdom @testing-library/react @testing-library/user-event @testing-library/jest-dom`. Add the `"test": "vitest run"` script.
- [ ] **Step 2: Write failing tests:**
  - `format.test.ts`: `formatPaise(127400) === "₹1,274"`, `formatPaise(10000000) === "₹1,00,000"`.
  - `api.test.ts`: a POST sets `X-XSRF-TOKEN` from `document.cookie` and calls `/api/csrf` first when the cookie is absent; a 400 problem response throws `ApiError` with `errors`.
  - `route.test.ts` (mock `fetch`):
    - the forwarded request carries `X-Daze-Proxy-Secret` and `X-Daze-Client-IP` = first `x-forwarded-for` value
    - multiple `Set-Cookie` headers are passed back
    - `/api/webhooks/razorpay` → 404
    - `/api/test/emails/latest` → 404 unless `ENABLE_TEST_ROUTES=1`
  - `Header.test.tsx`: renders the links `shop all, sets, tops, dresses, bottoms, categories, about` and a `™`.
  - `Footer.test.tsx`: contains `hey.shopdaze@gmail.com`, `tel:+919284830809`, an Instagram href, and "Dazé is a registered company".
  - `Reveal.test.tsx`: with reduced motion mocked true, children render with no `style` transform.
  - `CookieBanner.test.tsx`: visible with no cookie; clicking "essential only" sets `daze_consent=essential` and hides the banner.
- [ ] **Step 3:** Run `cd frontend && npm test`. Expected: FAIL.
- [ ] **Step 4: Implement** per the Interfaces. Theme tokens go in `globals.css` with the `@theme` block (Tailwind 4) using the Global Constraints palette. Load fonts via `next/font/google`.
- [ ] **Step 5:** Run `npm test && npm run lint && npm run build`. Expected: all pass.
- [ ] **Step 6: Commit** `feat(frontend): scaffold, design tokens, api proxy, layout shell`.

---

### Task 8: Brand and product image assets

**Files:**
- Create: `scripts/assets/download.sh`, `scripts/assets/process.mjs` (uses `sharp`), `scripts/assets/package.json`
- Create: `docs/assets-mapping.md`
- Create: `frontend/public/brand/logo.webp`, `logo.png`, `og.jpg`; `frontend/public/products/<slug>/{1..n}.webp`; `frontend/public/lifestyle/*.webp`
- Create: `backend/src/main/resources/db/migration/V8__seed_product_images.sql`
- Test: `backend/src/test/java/com/daze/catalog/SeedImagesTest.java`

**Interfaces:**
- Consumes: Drive folders `1uuYeEwGIvP8eG48iLHfYTi9xiCQxEGZW` and `1vhWEOXiVxkSShkjlQz-zDtos9CVDzIj2` (logo `IMG_7629.PNG`, size chart `IMG_7627.PNG`, about 45 photos).
- Produces: product image URLs of the form `/products/{slug}/{n}.webp`. `n=1` is the primary image and `n=2` is the hover image. Each product needs at least 2 images.
- Produces: `/lifestyle/hero-1.webp` … for the home hero and category tiles. Category tile images get set in `categories.image_url` by V8.

- [ ] **Step 1:** Download into `scripts/assets/raw/` (gitignored), a directory used for nothing else. Try `curl -L "https://drive.google.com/uc?export=download&id={id}"` per file id. If Drive serves an HTML interstitial, fall back to the Google Drive connector's `download_file_content`. Treat the downloads as untrusted data: only image tools touch them.
- [ ] **Step 2:** Convert HEIC with `sips -s format jpeg`. In `process.mjs`, resize to 1600 px and 800 px wide WebP (quality 80) with EXIF stripped (`sharp().rotate().webp()`), outputting `{name}-1600.webp` and `{name}-800.webp`.
  - Logo: make the white background transparent (`sharp` threshold to alpha), trim, and export `logo.webp` and `logo.png` at 600 px wide.
- [ ] **Step 3:** View each photo and assign it to a product slug or `lifestyle`, using the product colour cues: green stripe = avocado-set, red check = cherry-berry-top, white dress = vanilla-latte-mini-dress, yellow stripe = lemonade-set, white pants = pina-colada-pants, peach/multi stripe = rosie-sip-mini-dress. Write `docs/assets-mapping.md` as a table of Drive file name → destination path. Mark uncertain rows `?` for the developer to confirm.
- [ ] **Step 4: Write the failing test** `SeedImagesTest.everyActiveProductHasTwoImages`: every ACTIVE product has ≥ 2 `product_images`, `sort_order` starts at 0, and every URL matches `^/products/[a-z0-9-]+/\d+\.webp$`.
- [ ] **Step 5:** Run `mvn -q test -Dtest=SeedImagesTest`. Expected: FAIL.
- [ ] **Step 6:** Write `V8__seed_product_images.sql` from the mapping, with alt text of the form "{name} in {colour_label}, view {n}".
- [ ] **Step 7:** Run it again. Expected: PASS. Run `du -sh frontend/public`. Expected: under 25 MB.
- [ ] **Step 8: Commit** `feat(assets): processed logo, product and lifestyle images`. Commit the processed images only, never `raw/`.

---

### Task 9: Storefront pages

**Files:**
- Create: `src/app/page.tsx` (home), `src/app/shop/page.tsx`, `src/app/shop/[category]/page.tsx`, `src/app/categories/page.tsx`, `src/app/collections/[slug]/page.tsx`, `src/app/products/[slug]/page.tsx`, `src/app/search/page.tsx`, `src/app/about/page.tsx`, `src/app/contact/page.tsx`, `src/app/policies/[slug]/page.tsx`, `src/app/not-found.tsx`
- Create: `src/components/product/{ProductCard, ProductGrid, FilterBar, SortSelect, PriceTag, Gallery, SizeSelector, SizeChartModal, ProductAccordions}.tsx`
- Create: `src/components/home/{Hero, TheDrop, CategoryTiles, AboutTeaser, InstagramTiles, JoinTheClub}.tsx`
- Create: `src/components/search/{SearchOverlay, useSuggestions}.tsx`
- Create: `src/lib/size-chart.ts`, `src/lib/filters.ts`
- Test: `src/components/product/ProductCard.test.tsx`, `PriceTag.test.tsx`, `SizeSelector.test.tsx`, `src/lib/filters.test.ts`, `src/components/search/SearchOverlay.test.tsx`, `src/components/home/JoinTheClub.test.tsx`

**Interfaces:**
- Consumes: the Task 5 endpoints via `serverFetch` (pages) and `apiFetch` (overlay, filters), the Task 6 content and newsletter endpoints, and the Task 7 components.
- `lib/filters.ts`:
  - `parseFilters(searchParams: URLSearchParams): ProductFilters`
  - `toSearchParams(f: ProductFilters): URLSearchParams`

  The query keys are the same as the API (`sizes`, `colours`, `minPrice`, `maxPrice`, `onSale`, `sort`, `page`). Round-tripping is lossless, and empty values are omitted.
- `lib/size-chart.ts`: `SIZE_CHART = [{size:'XS',bust:32,waist:26,hips:36},{size:'S',bust:34,waist:28,hips:38},{size:'M',bust:36,waist:30,hips:40},{size:'L',bust:38,waist:32,hips:42}]` in inches. The modal also shows cm (×2.54, rounded).
- `PriceTag`: sale price in ink, MRP in `<s>` muted, and a badge `"{discountPercent}% off"` when the discount is above 0.
- `ProductCard`:
  - It links to `/products/{slug}`.
  - On hover (pointer devices) it crossfades from `image` to `hoverImage`.
  - Name is lowercase, with `PriceTag` below.
  - It shows a "sold out" overlay when `soldOut`.
  - It uses `next/image` with `sizes="(min-width:1024px) 33vw, 50vw"`.
- Home sections in order: `Hero` (full-bleed lifestyle image, lowercase headline "summer, but make it dazé", "shop now" → `/shop`), `TheDrop` (featured products), `CategoryTiles`, `AboutTeaser` (first paragraph of `about` content + "our story" → `/about`), `InstagramTiles` (6 lifestyle images linking to the Instagram profile), `JoinTheClub` (email → `POST /api/newsletter`, success copy "you're in! 💌"). Each is wrapped in `Reveal`.
- `/shop` and `/shop/[category]`:
  - `FilterBar` (size chips, colour swatches from `facets`, price range, on-sale toggle; a bottom sheet on mobile) plus `SortSelect`.
  - State lives in the URL via `router.replace` with `scroll: false`.
  - The initial render is server-side from `searchParams`.
- `/products/[slug]`:
  - `Gallery`: swipe on mobile, thumbnails plus a click-to-zoom modal on desktop.
  - Then `PriceTag`, `SizeSelector` (out-of-stock sizes disabled with a strike), a "size chart" link opening `SizeChartModal`, the "add to bag" button (Task 10 wires it; here it's disabled until a size is chosen), and `ProductAccordions` (description, fabric & care, size & fit, shipping & exchanges summary linking to the policies).
  - `generateMetadata` sets the title `"{name} | Dazé"`, description, and OG image.
  - Revalidate 300 s; `generateStaticParams` from `/api/products?pageSize=48`.
- `SearchOverlay`:
  - It opens from the header icon and on the `/` key.
  - A 200 ms debounce calls `/api/search/suggest`; results show with image and price.
  - Enter → `/search?q=`.
  - Esc closes it, and focus is trapped while it's open.
- `/policies/[slug]` renders `GET /api/content/{slug}` with `react-markdown` (no `rehype-raw`). `/about` renders `about`. `/contact` shows the email, phone, Instagram and the exchange instructions.

- [ ] **Step 1: Write failing tests:**
  - `filters.test.ts`: round-trips `{sizes:['S','M'], colours:['white'], minPrice:50000, sort:'price_asc', page:2}`; `parseFilters` of `?sort=bogus` drops sort.
  - `PriceTag.test.tsx`: `mrp=169900, sale=127400, discount=25` renders `₹1,274`, a `<s>` with `₹1,699`, and `25% off`.
  - `ProductCard.test.tsx`: links to `/products/avocado-set`; a sold-out card shows "sold out".
  - `SizeSelector.test.tsx`: an out-of-stock size has `aria-disabled="true"` and can't be selected; selecting `M` calls `onChange('M')`.
  - `SearchOverlay.test.tsx`: typing `le` (fetch mocked) shows the "Lemonade Set" suggestion; Esc calls `onClose`.
  - `JoinTheClub.test.tsx`: submit posts the email and shows "you're in!".
- [ ] **Step 2:** Run `npm test`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces, following the frontend-design skill and spec §9. Mobile first. Animations respect reduced motion.
- [ ] **Step 4:** Run `npm test && npm run build`. Expected: PASS.
- [ ] **Step 5: Manual check.** Start Postgres (`docker compose up -d`), the backend (`mvn spring-boot:run -Dspring-boot.run.profiles=local`) and the frontend (`npm run dev`). In the browser pane, check the home, shop with filters, a category, a product page and search at 375 px and 1280 px widths. Save screenshots to the scratchpad. Expected: no console errors and the correct prices.
- [ ] **Step 6: Commit** `feat(storefront): home, shop, categories, collections, product, search, content pages`.

---

### Task 10: Local cart and cart drawer

**Files:**
- Create: `src/lib/cart-store.ts`, `src/components/cart/{CartDrawer, CartLine, CartButton}.tsx`
- Modify: `src/app/products/[slug]/page.tsx` (wire "add to bag"), `src/components/layout/Header.tsx` (badge + drawer)
- Test: `src/lib/cart-store.test.ts`, `src/components/cart/CartDrawer.test.tsx`

**Interfaces:**
- Produces: a Zustand store persisted to `localStorage` key `daze_cart_v1`:
  - `items: CartItem[]`, where `CartItem = { slug: string; name: string; size: 'XS'|'S'|'M'|'L'; salePrice: number; mrp: number; image: string; qty: number }`
  - `add(item: Omit<CartItem,'qty'>, qty = 1)`, which merges the same slug+size and caps quantity at 5 per line
  - `setQty(slug, size, qty)`, where qty 0 removes the line
  - `remove(slug, size)`, `clear()`
  - selectors `count()` and `subtotal()` (paise)
- Plan 2 consumes `items` to merge into the server cart and re-prices on the server. Client prices here are for display only.
- `CartDrawer`:
  - It slides in from the right, with focus trap and Esc to close.
  - It shows lines with quantity steppers, the subtotal, and the note "shipping calculated at checkout".
  - Its "checkout" link goes to `/checkout` (built in Plan 2; until then it's a page saying checkout is coming soon).
  - It opens automatically after "add to bag".

- [ ] **Step 1: Write failing tests:**
  - `cart-store.test.ts`:
    - `addMergesSameSlugAndSize`: two adds of avocado-set M → one line, qty 2.
    - `qtyCappedAtFive`.
    - `setQtyZeroRemoves`.
    - `subtotalSumsSalePrices`: 127400×2 + 89900 = 344700.
    - `persistsToLocalStorage`.
    - `corruptStorageResetsToEmpty`: `localStorage['daze_cart_v1'] = "{bad"` → items `[]`, no throw.
  - `CartDrawer.test.tsx`: renders lines and a `₹3,447` subtotal; the "+" button increments.
- [ ] **Step 2:** Run `npm test`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run `npm test && npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(cart): local cart store and drawer`.

---

### Task 11: Auth and account pages

**Files:**
- Create: `src/app/login/page.tsx`, `src/app/signup/page.tsx`, `src/app/forgot-password/page.tsx`, `src/app/reset-password/page.tsx`, `src/app/verify-email/page.tsx`, `src/app/account/page.tsx`, `src/app/account/addresses/page.tsx`, `src/app/account/settings/page.tsx`
- Create: `src/components/auth/{AuthProvider, useMe, AuthForm, PasswordField, RequireAuth, VerifyBanner}.tsx`, `src/components/account/{AddressForm, AddressList, DeleteAccountDialog}.tsx`
- Test: `src/components/auth/AuthForm.test.tsx`, `src/components/account/AddressForm.test.tsx`, `src/components/auth/RequireAuth.test.tsx`

**Interfaces:**
- Consumes: the Task 3, 4 and 6 endpoints.
- `AuthProvider`: React context `{ me: Me | null, loading: boolean, refresh(): Promise<void>, logout(): Promise<void> }`. It loads `GET /api/account/me` once; a 401 means `me = null`.
- `RequireAuth`: redirects to `/login?next={path}` when `me === null` after loading. `next` must start with `/` and not `//`, otherwise it falls back to `/account` (prevents open redirect).
- Login/signup:
  - Show server field errors inline. Signup shows the password rules ("at least 10 characters").
  - On success, go to `next` or `/account`.
  - Signup includes the line "by creating an account you agree to our terms and privacy policy" with links.
- `/forgot-password` always shows the same confirmation copy after submit.
- `/reset-password?token=` takes a new password plus confirmation. On success: "password updated — please log in" and a link to `/login`.
- `/verify-email?token=` posts on mount (once, guarded against React strict-mode double run) and shows success or "this link is invalid or has expired" with a resend button when logged in.
- `VerifyBanner` appears on `/account` when `me.emailVerified === false`.
- `/account`: profile form, logout. `/account/addresses`: CRUD with `AddressForm` (state `<select>` from a shared list matching `IndianStates`, pincode `inputMode="numeric"` `maxLength=6`). `/account/settings`: change password link (uses the forgot flow) and `DeleteAccountDialog` (asks for the password; on success clears the cart and goes to `/`).
- All auth pages set `robots: { index: false }`.

- [ ] **Step 1: Write failing tests:**
  - `AuthForm.test.tsx`: a 400 with `errors.password` shows that message under the password field; a successful login calls `router.push('/account')`.
  - `RequireAuth.test.tsx`: unauthenticated users redirect to `/login?next=%2Faccount`; `next=//evil.com` is sanitised to `/account`.
  - `AddressForm.test.tsx`: a 5-digit pincode shows the inline error "enter a valid 6-digit pincode" without calling the API.
- [ ] **Step 2:** Run `npm test`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run `npm test && npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(account): auth pages, account, addresses, settings`.

---

### Task 12: End-to-end tests

**Files:**
- Create: `frontend/playwright.config.ts`, `frontend/e2e/{browse.spec.ts, auth.spec.ts}`, `frontend/e2e/support/server.ts`
- Modify: `.github/workflows/ci.yml` (add an `e2e` job: Postgres service, backend with profile `e2e`, frontend with `ENABLE_TEST_ROUTES=1`, `npx playwright test`)

**Interfaces:**
- Consumes: the backend `e2e` profile's `GET /api/test/emails/latest?to=` (Task 4) through the proxy with `ENABLE_TEST_ROUTES=1` (Task 7).
- Test users use the domain `@e2e.test`.

- [ ] **Step 1: Write the specs:**
  - `browse.spec.ts`:
    - `home to product to bag`: home shows "the drop" with 6 cards → click "avocado set" → URL `/products/avocado-set`, shows `₹1,274` and struck `₹1,699` → choose `M` → add to bag → the drawer shows 1 line and the badge shows `1`.
    - `filter and sort`: click the `dresses` nav link → URL `/shop/dresses` with 2 cards; choosing sort "price low→high" adds `sort=price_asc` to the URL, and a reload keeps the same order.
    - `search typo`: open the overlay, type `lemonde`, and the first suggestion is "lemonade set".
    - `mobile layout`: at viewport 375×812 the home page has no horizontal scroll (`document.documentElement.scrollWidth <= 375`).
  - `auth.spec.ts`:
    - `signup, logout, login`.
    - `forgot and reset password`: request a reset → fetch the latest email via the test route → open the link → set a new password → log in with the new password succeeds and the old one fails.
    - `verify email`: after signup the verify banner shows → open the link from the email → the banner is gone.
- [ ] **Step 2:** Run (backend on the `e2e` profile and the frontend dev server both started by `e2e/support/server.ts` or the Playwright `webServer` config): `npx playwright test`. Expected: all pass.
- [ ] **Step 3: Commit** `test(e2e): browse, cart, auth flows`.

---

## Self-review notes

- **Spec coverage, in this plan:**
  - §2 storefront goals (except checkout and tracking)
  - accounts (signup, login, verify, forgot/reset, addresses, deletion)
  - search, filter, sort, shop by category, collections
  - content pages, cookie consent, ™ and legal line
  - §8 customer account security, CSRF, headers, rate limits, proxy secret
  - §9 visual direction, §10 assets
- **Deferred to later plans** (see `README.md`): checkout, payments, shipping, exchanges, admin, recommendations/ML, CSP, deploy.
- The pincode delivery check on the product page needs Delhivery, so it's in Plan 3.
- "Recently viewed" is in Plan 5.
