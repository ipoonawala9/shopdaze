# Plan 4: Admin Dashboard Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Disha runs the shop from a private admin console. She signs in with a password and an authenticator code, adds products with photos, sizes and stock, works through paid orders to a printed Delhivery label, refunds through Razorpay, handles the exchange queue and customers, edits the announcement bar, hero, policy pages and settings, and invites other admins. Every admin write is in an append-only audit log.

**Architecture:**
- **One API surface, one gate.** Every admin endpoint lives under `/api/admin/**`. Spring Security lets a request through only with `ROLE_ADMIN` **and** `MFA_VERIFIED`. The only exception is `/api/admin/auth/**` (sign-in, invite acceptance and 2FA enrolment), which is rate-limited.
- **Admin sign-in is its own flow:**
  - password → a *pending* session that can do nothing except submit a code
  - TOTP or recovery code → the session id rotates and the session becomes MFA-verified, with a 30-minute idle timeout and an 8-hour absolute limit
  - sensitive actions also need a step-up (password or code) from the last 5 minutes
- **Admin services call the services that already exist:** `CatalogService.evictAll`, `SettingsService.evict`, `ShipmentService`, `ExchangeAdminService`, `InventoryService` and `RazorpayClient`. New code under `com.daze.admin.*` is the HTTP surface, validation, audit and the few admin-only writes (products, refunds, content, admins).
- **Audit in the same transaction.** `AuditService.record` requires the caller's transaction, so a write and its audit row commit or roll back together. A database trigger makes `audit_log` append-only.
- **Images go straight from the browser to Cloudinary.** The API signs upload parameters, then accepts an upload only if Cloudinary's response signature proves it came from our account and our folder. Nothing touches the Render disk.
- **The console sits in the Next.js app under a secret path.** `src/proxy.ts` rewrites `/{ADMIN_PATH}/…` to an internal `app/admin-console/…` tree and answers the internal path directly with the normal 404. Storefront chrome moves into an `app/(shop)` route group so the console has its own layout.
- **Edits show on the storefront at once.** After a catalogue, content or settings commit, the API calls a secret-protected `/internal/revalidate` route on the storefront, which revalidates the `catalog` cache tag.

**Tech Stack:** Plans 1–3's stack. New: `qrcode@1.5.4` and `@types/qrcode@1.5.5` (storefront, renders the enrolment QR in the browser). TOTP (RFC 6238) and Cloudinary request signing are written by hand on the JDK. No Cloudinary SDK and no OTP library.

**Spec:** `docs/specs/2026-11-27-daze-store-design.md` (§7 admin dashboard; §8 admin protection, customer data, hardening; §6 `audit_log`; §3 GST setting; §11 security tests and admin e2e; §13 exchange fulfilment, Neon compute)

## Global Constraints

- Everything in Plans 1–3's Global Constraints still applies:
  - Java 25, Spring Boot `4.1.3`, uuid keys, integer paise, ProblemDetail errors
  - no outbound calls (Razorpay, Delhivery, Cloudinary, email, storefront revalidation) inside a database transaction; emails after commit
  - lowercase UI copy, the palette and fonts
  - Next.js 16 rules: read `node_modules/next/dist/docs/` before using a Next API (`proxy.ts`, `revalidateTag`, route groups), params inside `<Suspense>`, no segment config, `:visible` in e2e
- **Admin path** (spec §8): `ADMIN_PATH`, 16–64 characters matching `^[A-Za-z0-9_-]{16,64}$`, set on both the API and the storefront. Unset or invalid turns the console off: every admin URL is the normal 404. It's defence in depth, not the control.
- **Admin sign-in** (spec §8):
  - a separate admin login endpoint
  - rate limit **5 attempts / 15 min per IP and per account**
  - exponential lockout: 15 min, doubling each time, capped at 24 h
  - one generic error message: `"invalid email or password"`
- **Mandatory TOTP** for every admin:
  - RFC 6238: SHA-1, 6 digits, 30 s step, ±1 step accepted
  - a code is never accepted twice
  - 10 one-time recovery codes, stored as SHA-256 hashes
  - the TOTP secret is encrypted at rest with **AES-GCM**, key `ADMIN_TOTP_KEY` (base64 of 32 bytes) from env only
- **Admin sessions** (spec §8):
  - **30-min idle timeout, 8-hour absolute**
  - session id rotated at login and after 2FA
  - every `/api/admin/**` request needs `ROLE_ADMIN` + `MFA_VERIFIED`
- **Step-up** (password or TOTP, valid 5 minutes) for:
  - refunds and settling a pending refund
  - inviting, revoking or resetting 2FA for admins; regenerating recovery codes
  - changing shipping settings or business/GST settings (they affect what customers pay)
- **IP allowlist** `ADMIN_IP_ALLOWLIST` (comma-separated IPs/CIDRs, v4 and v6), off when blank.
- **Alerts:** a new-device admin sign-in, and any recovery-code use, email that admin.
- **Not indexable:** every admin response has `X-Robots-Tag: noindex, nofollow` and `Cache-Control: no-store`. The console pages also send `Referrer-Policy: no-referrer`.
- **Audit:** every admin write, every admin sign-in, every view of a customer record and every order-detail view adds an `audit_log` row. The log can't be updated or deleted, and has no write endpoint.
- **Personal data:** customer names, emails, phones and addresses appear only in admin responses and the customer's own views, never in logs. Audit `before`/`after` never contain passwords, secrets, tokens, TOTP or hashes.
- **GST stays off.** The receipt renderer refuses to render with GST on (Plan 2), so saving `gstEnabled = true` is refused. The GSTIN can be stored.
- **Mobile:** the founder may sign in from her phone on mobile data (spec §8), so every console screen works at 375 px. Tables become stacked cards below 640 px.
- **Pagination:** admin lists return `PageResult<T>(List<T> items, int page, int size, long total)`. Pages are zero-based, 25 per page (audit: 50).
- **Search input:** `q` is trimmed and at most 100 characters. `%`, `_` and `\` are escaped before any `ilike`.

## Deviations and scope calls (recorded so the developer can check them)

1. **The conversion funnel waits for Plan 5.** The spec's overview funnel reads the `events` table, which Plan 5 creates. The overview ships without it and Plan 5 adds the card.
2. **Manual "complete the look" pairings wait for Plan 5.** They only matter to the recommender, which Plan 5 builds along with its admin control.
3. **No free-form order status changes.** An order's status moves only through actions that do the real work: a full refund makes it `REFUNDED`, shipments and exchanges move it as in Plan 3. Unpaid orders still expire on their own after 15 minutes. A "set status" dropdown could mark an order paid without a payment, which is an anti-goal.
4. **`robots.txt` doesn't list the admin path.** Listing it would publish it. `noindex` headers and a robots meta tag cover it instead.
5. **Every product always has all four size variants (XS–L).** A size that isn't offered has stock 0. SKUs follow the seed pattern and never change. A product's link (slug) is fixed once it has been published.
6. **Admin writes use `JdbcClient`, like Plans 1–3,** not JPA entities. Plan 1 left room for entities here, but one data-access style is easier to review.
7. **Admin accounts are separate from customer accounts.** An email can't be both. The customer login refuses admin accounts and the admin login refuses customer accounts, both with the generic message.
8. **Partial refunds are allowed.** Manual refunds can be several per payment, up to the captured amount. Plan 2's one-refund-per-payment rule stays for automatic refunds only.
9. **Exchange photos from Plan 3 land here,** on the same Cloudinary signing as product images. Up to 3 per request.
10. **Order-detail views are audit-logged too,** not just customer records, because they show an address and phone.
11. **Admin Markdown isn't run through an HTML sanitizer.** The storefront never renders raw HTML (`react-markdown` with `skipHtml`, safe link URLs). A test pins that.
12. **A non-allowlisted IP gets 404, not 403,** so the allowlist doesn't reveal that the admin exists.
13. **The lockout can be triggered by anyone who knows an admin's email** (the spec's rule). It lifts on its own. Another admin can't unlock it early, by design.

## Review Focus

1. **Admin endpoints reached without a full sign-in.** Anonymous, customer, password-only (pending), idle-expired, past-8-hours and no-proxy-secret requests to any `/api/admin/**` route other than `/api/admin/auth/**` never succeed. Test: Task 3 `AdminAccessRulesTest`.
2. **Guessing or replaying codes.** A TOTP code works once. The 5th wrong code ends the pending session and counts as a failed login. Lockouts double. Attempts from many IPs against one account still stop at 5. Test: Task 3 `totpCodeCannotBeReused`, `fifthWrongCodeEndsPendingSession`, `lockoutDoublesEachTime`, `perAccountLimitAcrossIps`.
3. **Two tabs or two admins editing the same thing, or a sale landing while stock is edited.** The second save is a 409 that names what changed, never a silent overwrite. Test: Task 5 `staleProductEditIs409`, `stockEditAfterSaleIs409`; Task 9 `staleContentEditIs409`.
4. **Refund double-clicked, refund above what was paid, or Razorpay timing out mid-refund.** No more than the captured amount is ever refunded. A second refund while one is pending is refused. A timeout leaves a visible pending refund to settle after checking Razorpay. Test: Task 7 `refundAboveRefundableIs400`, `secondRefundWhilePendingIs409`, `razorpayTimeoutLeavesPending503`.
5. **Forged or foreign images and links.** An upload whose Cloudinary signature doesn't verify or is in another folder is refused. A hero link that isn't a same-site path (`javascript:`, `//evil.example`) or an image from another host is refused. Nothing is stored. Test: Task 6 `forgedSignatureIs400`, `otherFolderIs400`; Task 9 `unsafeHeroLinksAre400`.

---

## File structure (new or changed)

```
backend/src/main/java/com/daze/
├─ admin/            AdminProperties
│  ├─ auth/          Totp, SecretBox, RecoveryCodes, AdminAuthService, AdminAuthController, AdminSession,
│  │                 AdminSessionFilter, AdminIpAllowlistFilter, AdminDeviceService, AdminTokenService,
│  │                 EnrolmentService, StepUp, StepUpRequiredException, AdminBootstrap, AdminEmails,
│  │                 TestAdminController (@Profile e2e), dto/*
│  ├─ users/         AdminUsersService, AdminUsersController, dto/*
│  ├─ catalog/       ProductAdminService, ProductAdminController, ProductImageService, CollectionAdminController,
│  │                 Slugs, dto/*
│  ├─ orders/        AdminOrderQuery, AdminOrdersController, RefundService, ShipmentAdminController, dto/*
│  ├─ customers/     AdminCustomersService, AdminCustomersController, dto/*
│  ├─ exchanges/     AdminExchangesController, dto/*
│  ├─ content/       ContentAdminService, ContentAdminController, dto/*
│  └─ overview/      OverviewQuery, OverviewController, dto/*
├─ audit/            AuditService, AuditQuery, AuditController, dto/*
├─ media/            CloudinaryProperties, CloudinarySigner, MediaService, CloudinaryClient, UploadTicket,
│                    UploadedImage, CustomerUploadController, E2eCloudinaryController (@Profile e2e)
├─ storefront/       StorefrontRevalidator, HttpStorefrontRevalidator
├─ site/             SiteController, HomeSettings, dto/SiteChrome
├─ common/           PageResult, LikeEscape
└─ (changed) security/SecurityConfig, auth/AuthService, payment/{PaymentService, HttpRazorpayClient,
   RazorpayRejectedException}, shipment/ShipmentService (markCancelled), exchange/{ExchangeService, ExchangeView},
   order/{OrderQueryService, OrderEmails}, settings/{BusinessSettings, SettingsService}, content/ContentController
backend/src/main/resources/db/migration/
   V16__admin_security.sql, V17__audit_log.sql, V18__product_admin.sql, V19__exchange_photos.sql,
   V24__admin_orders.sql, V25__home_content.sql
backend/src/main/resources/templates/email/
   admin-invite.html, admin-enrol.html, admin-security-alert.html, order-partial-refund.html
frontend/src/
├─ proxy.ts                         secret-path rewrite (logic in lib/admin/route.ts)
├─ app/(shop)/…                     every storefront route, moved unchanged; (shop)/layout.tsx holds the chrome
├─ app/internal/revalidate/route.ts
├─ app/admin-console/…              console pages
├─ components/layout/ShopFrame.tsx  chrome shared by (shop)/layout and not-found
├─ components/admin/…               console components
└─ lib/admin/                       route.ts, api.ts, types.ts, base.tsx
frontend/e2e/admin.spec.ts, frontend/e2e/support/totp.ts
docs/admin-setup.md
```

---

### Task 1: Admin secrets — TOTP, encryption, recovery codes

**Files:**
- Create: `db/migration/V16__admin_security.sql`
- Create: `admin/AdminProperties.java`, `admin/auth/Totp.java`, `admin/auth/SecretBox.java`, `admin/auth/RecoveryCodes.java`
- Modify: `application.yml` (`daze.admin.*` from env), test `config/application.yml`, `.env.example`
- Test: `admin/auth/TotpTest.java`, `admin/auth/SecretBoxTest.java`, `admin/auth/RecoveryCodesTest.java`

**Schema (V16):**
- `alter table users add column lock_level int not null default 0, add column totp_last_step bigint`
- `admin_recovery_codes(id uuid pk default gen_random_uuid(), user_id uuid not null references users(id) on delete cascade, code_hash text not null check (length(code_hash) = 64), used_at timestamptz, created_at timestamptz not null default now())`, indexed on `user_id`
- `admin_tokens(id uuid pk default gen_random_uuid(), type text not null check (type in ('INVITE','ENROL')), email text not null check (email = lower(email)), user_id uuid references users(id) on delete cascade, invited_by uuid references users(id), token_hash text not null unique check (length(token_hash) = 64), expires_at timestamptz not null, used_at timestamptz, revoked_at timestamptz, created_at timestamptz not null default now())`
- `admin_devices(id uuid pk default gen_random_uuid(), user_id uuid not null references users(id) on delete cascade, device_hash text not null, user_agent text, first_seen_at timestamptz not null default now(), last_seen_at timestamptz not null default now(), unique (user_id, device_hash))`

**Interfaces:**
- Produces: `@ConfigurationProperties("daze.admin") record AdminProperties(@DefaultValue("") String path, @DefaultValue("") String totpKey, @DefaultValue("") String ipAllowlist, @DefaultValue("") String bootstrapEmail)`.
  - `boolean configured()`: the path matches the Global Constraints regex **and** `totpKey` decodes to exactly 32 bytes.
  - A non-blank key that isn't 32 bytes of base64 fails startup with a message naming `ADMIN_TOTP_KEY`.
  - Env: `ADMIN_PATH`, `ADMIN_TOTP_KEY`, `ADMIN_IP_ALLOWLIST`, `ADMIN_BOOTSTRAP_EMAIL`.
  - The test config sets the path to `test-admin-path-0123456789` and a fixed test key.
- Produces: `final class Totp` (pure, no Spring):
  - `static String newSecret()`: 20 random bytes, Base32 without padding.
  - `static String code(String base32Secret, long step)`: 6 digits, zero-padded.
  - `static long step(Instant now)`: `epochSecond / 30`.
  - `static OptionalLong verify(String base32Secret, String code, Instant now, Long lastUsedStep)`: checks steps `now-1`, `now`, `now+1`. It returns the matching step only when it's greater than `lastUsedStep`. Comparison is constant-time. Anything that isn't 6 digits → empty.
  - `static String otpauthUri(String email, String secret)`: `otpauth://totp/Daz%C3%A9:{urlencoded email}?secret={secret}&issuer=Daz%C3%A9&algorithm=SHA1&digits=6&period=30`.
- Produces: `@Component SecretBox`:
  - `byte[] seal(byte[] plain, UUID aad)` and `byte[] open(byte[] sealed, UUID aad)`.
  - AES-256-GCM, 12-byte random nonce, 128-bit tag. Format `[0x01][nonce][ciphertext+tag]`. The AAD is the user id's string bytes.
  - `open` throws `IllegalStateException` on tamper, a wrong AAD or an unknown version.
- Produces: `final class RecoveryCodes`:
  - `static List<String> generate()`: 10 codes, each 10 characters from `abcdefghjkmnpqrstuvwxyz23456789` shown as `xxxxx-xxxxx`, from `SecureRandom`.
  - `static String hash(String code)`: lowercases, removes `-` and spaces, then SHA-256 hex.

- [ ] **Step 1: Write failing tests.**
  - `TotpTest`, using RFC 6238's SHA-1 seed (ASCII `12345678901234567890`, Base32-encoded in the test) and the last 6 digits of its vectors:
    - `rfcVectors`: T=59 → `287082`; T=1111111109 → `081804`; T=1111111111 → `050471`; T=1234567890 → `005924`; T=2000000000 → `279037`.
    - `acceptsOneStepEitherSide`, `rejectsTwoStepsAway`
    - `rejectsReusedStep`: `verify` with `lastUsedStep` = the matching step is empty.
    - `rejectsNonDigits`: `"12345a"` and `"1234567"` → empty.
    - `otpauthUriIsEncoded`
  - `SecretBoxTest`: `roundTrip`, `tamperedByteFails`, `wrongUserFails`, `twoSealsDiffer` (random nonce).
  - `RecoveryCodesTest`: `tenUniqueFormattedCodes`, `hashIgnoresCaseDashAndSpaces`.
- [ ] **Step 2:** Run `mvn -q test -Dtest='TotpTest,SecretBoxTest,RecoveryCodesTest'`. Expected: FAIL (classes missing).
- [ ] **Step 3: Implement** per the Interfaces, plus V16 and the config.
- [ ] **Step 4:** Run the same command, then the full `mvn -q test`. Expected: PASS, with nothing else changed.
- [ ] **Step 5: Commit** `feat(admin): TOTP, AES-GCM secret box and recovery codes`.

---

### Task 2: Audit log

**Files:**
- Create: `db/migration/V17__audit_log.sql`, `audit/AuditService.java`, `audit/AuditQuery.java`, `audit/dto/AuditEntry.java`, `audit/dto/AuditFilter.java`, `common/PageResult.java`, `common/LikeEscape.java`
- Test: `audit/AuditServiceTest.java`, `common/LikeEscapeTest.java`

**Schema (V17):**
- `audit_log(id bigint generated always as identity primary key, admin_user_id uuid references users(id), action text not null, entity text not null, entity_id text, before jsonb, after jsonb, ip text, user_agent text, created_at timestamptz not null default now())`
- Indexes on `(created_at desc)`, `(admin_user_id, created_at desc)` and `(entity, entity_id)`.
- Function `audit_log_append_only()` raises `'audit_log is append-only'`. It fires from a `before update or delete ... for each row` trigger and a `before truncate ... for each statement` trigger.

**Interfaces:**
- Produces: `record PageResult<T>(List<T> items, int page, int size, long total)`.
- Produces: `LikeEscape.contains(String q): String`. It trims, cuts to 100 characters, escapes `\`, `%` and `_` with `\`, and wraps the result in `%…%`. Callers write `ilike :q escape '\'`.
- Produces: `AuditService`:
  - `@Transactional(propagation = MANDATORY) void record(UUID actorId, String action, String entity, String entityId, Object before, Object after)`
  - `@Transactional(propagation = REQUIRES_NEW) void recordNow(...)`, with the same parameters, for sign-in events that have no surrounding write.
  - `before` and `after` go through `JsonMapper`. Map keys whose lower-case form contains `password`, `secret`, `token`, `totp`, `hash` or `code` are dropped at any depth.
  - IP comes from `ClientIpResolver` and the user agent (cut to 300 characters) from the current request via `RequestContextHolder`. Both are null outside a request.
- Produces: action names as `public static final String`s on `AuditService.Actions`: `ADMIN_SIGNED_IN`, `ADMIN_SIGNED_IN_RECOVERY`, `ADMIN_LOCKED`, `ADMIN_INVITED`, `ADMIN_INVITE_REVOKED`, `ADMIN_INVITE_ACCEPTED`, `ADMIN_2FA_ENROLLED`, `ADMIN_2FA_RESET`, `ADMIN_REVOKED`, `RECOVERY_CODES_REGENERATED`, `PRODUCT_CREATED`, `PRODUCT_UPDATED`, `PRODUCT_STATUS_CHANGED`, `STOCK_CHANGED`, `IMAGE_ADDED`, `IMAGE_UPDATED`, `IMAGES_REORDERED`, `IMAGE_REMOVED`, `COLLECTION_SAVED`, `COLLECTION_DELETED`, `ORDER_VIEWED`, `ORDER_NOTE_ADDED`, `REFUND_REQUESTED`, `REFUND_SETTLED`, `SHIPMENT_CREATED`, `SHIPMENT_RECORDED`, `SHIPMENT_CANCELLED`, `PICKUP_SCHEDULED`, `EXCHANGE_APPROVED`, `EXCHANGE_REJECTED`, `EXCHANGE_RECEIVED`, `EXCHANGE_CANCELLED`, `CUSTOMER_VIEWED`, `CUSTOMER_DISABLED`, `CUSTOMER_ENABLED`, `CONTENT_UPDATED`, `HOME_UPDATED`, `CATEGORY_UPDATED`, `SETTINGS_UPDATED`.
- Produces: `AuditQuery.search(AuditFilter f, int page): PageResult<AuditEntry>`.
  - `record AuditFilter(UUID actorId, String action, String entity, String entityId, Instant from, Instant to)`; any field may be null.
  - `record AuditEntry(long id, Instant at, UUID actorId, String actorEmail, String action, String entity, String entityId, JsonNode before, JsonNode after, String ip)`
  - Newest first, 50 per page.

- [ ] **Step 1: Write failing tests** in `AuditServiceTest`:
  - `recordsInsideCallerTransaction`
  - `rollsBackWithCaller`: the caller throws after `record`, so no row.
  - `outsideTransactionThrows`: `IllegalTransactionStateException`.
  - `redactsSecretKeysAtAnyDepth`: `{"name":"x","passwordHash":"y","nested":{"totpSecret":"z"}}` stores only `name` and an empty `nested`.
  - `appendOnly`: `update audit_log set action='x'` and `delete from audit_log` both throw `DataAccessException` whose message contains `append-only`.
  - `searchFiltersAndPages`

  In `LikeEscapeTest`: `escapesWildcards` (`"50%_off"` → `"%50\%\_off%"`), `trimsAndCuts`.
- [ ] **Step 2:** Run `mvn -q test -Dtest='AuditServiceTest,LikeEscapeTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run the same command. Expected: PASS.
- [ ] **Step 5: Commit** `feat(audit): append-only audit log recorded in the caller's transaction`.

---

### Task 3: Admin sign-in, sessions and the `/api/admin/**` gate

**Files:**
- Create: `admin/auth/AdminAuthService.java`, `admin/auth/AdminAuthController.java`, `admin/auth/AdminSession.java`, `admin/auth/AdminSessionFilter.java`, `admin/auth/AdminIpAllowlistFilter.java`, `admin/auth/AdminDeviceService.java`, `admin/auth/AdminEmails.java`, `admin/auth/dto/{AdminLoginRequest, CodeRequest, AdminMe, LoginStep}.java`, `templates/email/admin-security-alert.html`
- Modify: `security/SecurityConfig.java`, `auth/AuthService.java` (refuse admins), `email/EmailTemplates.java`
- Test: `admin/auth/AdminAuthApiTest.java`, `admin/auth/AdminAccessRulesTest.java`, `admin/auth/AdminIpAllowlistFilterTest.java`, `support/AdminTestSupport.java`

**Interfaces:**
- Session state in `AdminSession` (static helpers over `HttpSession`):
  - attributes `daze.admin.pendingUser`, `daze.admin.verifyFailures`, `daze.admin.authAt`, `daze.admin.stepUpAt`, `daze.admin.enrol`
  - a pending session has the single authority `ADMIN_PENDING_MFA` and `maxInactiveInterval` 300 s
  - a verified session has `ROLE_ADMIN` + `MFA_VERIFIED` and `maxInactiveInterval` 1800 s
- `POST /api/admin/auth/login {email, password}` → `200 LoginStep(next = "VERIFY")`:
  1. 503 `"admin sign-in isn't set up"` when `!props.configured()`.
  2. The per-account limit: `RateLimiter.consume("admin-login:" + email, new RateLimitPolicy("admin-login-account", 5, 15 min))`, consumed before any hashing. Exhausted → 429.
  3. The password is checked with the same dummy-hash timing as `AuthService.login`. Unknown email, wrong password, role `CUSTOMER`, `DISABLED`, deleted or locked all give 401 `"invalid email or password"`.
  4. A wrong password on an admin increments `failed_login_count`. At 5: `locked_until = now + 15 min × 2^lock_level` (capped at 24 h), `lock_level + 1`, count back to 0, and `recordNow(null, ADMIN_LOCKED, "user", id, null, {until})`.
  5. Correct password but `mfa_enabled = false` → 403 with property `code = "ENROL_REQUIRED"`, detail `"finish setting up 2-step verification from the link in your email"`.
  6. Success: rotate the session id and store the pending principal.
- `POST /api/admin/auth/verify {code}` → `200 AdminMe`, for pending sessions only (others → 401):
  - A 6-digit code goes through `Totp.verify` with the user's decrypted secret and `totp_last_step`. The step is claimed with `update users set totp_last_step = :s where id = :id and (totp_last_step is null or totp_last_step < :s)`, and exactly one row must change.
  - Anything else is treated as a recovery code: `update admin_recovery_codes set used_at = now() where user_id = :id and code_hash = :h and used_at is null`, one row.
  - Wrong → 401 `"that code didn't work"`. On the 5th wrong code the session is invalidated and the account gets one failed-login increment, same rule as above.
  - Success:
    - rotate the session id; verified authorities; `authAt = now`; `failed_login_count = 0`, `lock_level = 0`, `locked_until = null`
    - `recordNow(id, ADMIN_SIGNED_IN | ADMIN_SIGNED_IN_RECOVERY, "user", id, null, null)`
    - the device check runs; a recovery-code sign-in also sends the security alert (reason `"a recovery code was used to sign in"`)
- `GET /api/admin/me` → `AdminMe(UUID id, String email, String fullName, int recoveryCodesLeft)`. This is the first protected route.
- `POST /api/admin/auth/logout` → 204; invalidates the session.
- `AdminDeviceService.check(UUID userId, HttpServletRequest, HttpServletResponse, boolean alert)`:
  - cookie `DAZE_ADMIN_DEVICE`: 32 random bytes base64url, `HttpOnly`, `Secure` per `daze.cookies.secure`, `SameSite=Strict`, `Path=/api/admin`, max-age 400 days
  - stored as SHA-256 in `admin_devices`
  - an unknown device with `alert = true` → after commit, `admin-security-alert` to that admin (reason `"new sign-in from {browser summary}"`, where the summary is the first 60 characters of the user agent)
  - a known device updates `last_seen_at`
- `SecurityConfig`:
  - `/api/admin/auth/**` → `permitAll`
  - `/api/admin/**` → `allOf(hasRole("ADMIN"), hasAuthority("MFA_VERIFIED"))` (check the Spring Security 7 API)
  - `/api/account/**` (bag, checkout, orders, addresses, exchanges all live there), `/api/auth/me` and `/api/auth/resend-verification` refuse any authentication carrying `ROLE_ADMIN` or `ADMIN_PENDING_MFA` with 403; everyone else gets today's rule
  - rate-limit rules: `admin-login` POST `/api/admin/auth/login` 5/15 min; `admin-verify` POST `/api/admin/auth/verify` 10/15 min
- `AdminSessionFilter` (on `/api/admin/**`, after the security context):
  - a verified session older than 8 h from `authAt` → invalidate and 401 `"your admin session has ended — sign in again"`
  - always sets `X-Robots-Tag: noindex, nofollow` and `Cache-Control: no-store`
- `AdminIpAllowlistFilter` (on `/api/admin/*`, ordered right after the proxy-secret filter): when `ipAllowlist` is non-blank, a resolved client IP outside every entry → 404 `"not found"`. Entries are single IPs or CIDRs, v4 or v6.
- `AuthService.login`: role `ADMIN` → the generic 401, with no failure counted.
- Test support `AdminTestSupport`:
  - `createAdmin(email, password): String` inserts an MFA-enabled admin and returns its Base32 secret
  - `signInAdmin(email, password, secret): TestClient` does login + verify at the next unused step
  - `stepUp(client, password)`

- [ ] **Step 1: Write failing tests.**
  - `AdminAccessRulesTest`, one per rule, each against `GET /api/admin/me`:
    - `anonymousIs401`, `customerSessionIs403`, `pendingSessionIs403`
    - `fullSignInIs200`
    - `withoutProxySecretIs403`
    - `withoutCsrfIs403`: POST `/api/admin/auth/logout` with no token.
    - `absoluteLifetimeIs8Hours`: MutableClock +8 h 1 min → 401.
    - `idleTimeoutIs30Minutes`: the session's `maxInactiveInterval == 1800`, and 300 while pending.
    - `responsesAreNoindexNoStore`
    - `adminSessionCannotUseCustomerRoutes`: GET `/api/account/addresses` → 403.
  - `AdminAuthApiTest`:
    - `wrongPasswordAndUnknownEmailSameMessage`
    - `customerCredentialsOnAdminLoginAre401`, `adminCredentialsOnCustomerLoginAre401`
    - `sessionIdRotatesAtLoginAndAtVerify`
    - `totpCodeCannotBeReused`: sign in, log out, log in again, the same code → 401.
    - `fifthWrongCodeEndsPendingSession`: then verify → 401; `failed_login_count = 1`.
    - `lockoutDoublesEachTime`: 5 wrong passwords → locked about 15 min; +16 min; 5 more → about 30 min. Use fresh IPs so the per-IP rule doesn't interfere.
    - `perAccountLimitAcrossIps`: the 6th attempt from a new IP → 429.
    - `recoveryCodeWorksOnceAndAlerts`: one alert email; the code fails a second time.
    - `newDeviceAlertsKnownDeviceDoesNot`
    - `enrolRequiredAfterCorrectPassword`
    - `signInIsAudited`
    - `unconfiguredIs503`: a nested `@TestPropertySource` with a blank key.
  - `AdminIpAllowlistFilterTest` (unit): `blankAllowsAll`, `ipv4Cidr`, `ipv6Cidr`, `singleIp`, `outsideIs404`.
- [ ] **Step 2:** Run `mvn -q test -Dtest='AdminAccessRulesTest,AdminAuthApiTest,AdminIpAllowlistFilterTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run the same command, then the full `mvn -q test`. Expected: PASS. Every Plan 1–3 customer test is unchanged.
- [ ] **Step 5: Commit** `feat(admin): admin sign-in with mandatory TOTP, lockout, session limits and the admin gate`.

---

### Task 4: Invites, 2FA enrolment, step-up, managing admins, bootstrap

**Files:**
- Create: `admin/auth/AdminTokenService.java`, `admin/auth/EnrolmentService.java`, `admin/auth/StepUp.java`, `admin/auth/StepUpRequiredException.java`, `admin/auth/AdminBootstrap.java`, `admin/users/AdminUsersService.java`, `admin/users/AdminUsersController.java`, DTOs, `templates/email/admin-invite.html`, `templates/email/admin-enrol.html`
- Modify: `admin/auth/AdminAuthController.java`, `security/SecurityConfig.java` (limits `admin-token` 10/15 min on `/api/admin/auth/tokens/*` and `/api/admin/auth/enrol/*`; `admin-step-up` 10/15 min)
- Test: `admin/auth/EnrolmentApiTest.java`, `admin/auth/StepUpTest.java`, `admin/users/AdminUsersApiTest.java`, `admin/auth/AdminBootstrapTest.java`

**Interfaces:**
- `AdminTokenService`:
  - `String issue(String type, String email, UUID userId, UUID invitedBy)`: 32 random bytes base64url, SHA-256 stored, expires in 72 h. Issuing revokes any live token of the same type and email.
  - `TokenInfo inspect(String raw)`: unknown → 404; used, revoked or expired → 410 `"this link has expired — ask for a new one"`.
- Token routes (no session needed):
  - `GET /api/admin/auth/tokens/{token}` → `TokenInfo(String type, String email)`.
  - `POST /api/admin/auth/enrol/start {token, fullName?, password}` → `EnrolStart(String secret, String otpauthUri)`:
    - `INVITE`: `fullName` goes through `AuthService.cleanName`; the password passes `PasswordPolicy` (10+ characters, breach check); an email that already has a `users` row → 409 `"this email already has a Dazé account — invite a different address"`.
    - `ENROL`: the password must match the account's current hash (else 401 `"invalid email or password"`).
    - The new secret and validated inputs (the hash, never the raw password) are kept in the session under `daze.admin.enrol`, not the database.
  - `POST /api/admin/auth/enrol/finish {token, code}` → `EnrolFinish(List<String> recoveryCodes)`:
    - The code is checked against the session's secret.
    - One transaction: the token is claimed `where used_at is null and revoked_at is null` (zero rows → 410).
      - `INVITE` inserts the admin user (role `ADMIN`, `email_verified_at = now`, `mfa_enabled = true`, the sealed secret, `totp_last_step`).
      - `ENROL` updates those fields and deletes old recovery codes.
      - Both insert 10 recovery-code hashes and audit `ADMIN_INVITE_ACCEPTED` or `ADMIN_2FA_ENROLLED`.
    - Then the session is signed in as verified (rotated) and the device is registered with no alert.
    - A wrong code → 401, and the token stays usable.
- Step-up:
  - `POST /api/admin/auth/step-up {password?, code?}` (exactly one; verified session only) → 204, sets `stepUpAt`.
    - A code follows Task 3's replay rule. Wrong → 401. Five wrong in one session → the session is invalidated.
  - `StepUp.require(HttpSession)` throws `StepUpRequiredException`: 403, property `code = "STEP_UP_REQUIRED"`, detail `"confirm it's you to continue"`, when `stepUpAt` is missing or older than 5 minutes.
- `/api/admin/admins`:
  - `GET` → `AdminList(List<AdminAccount> admins, List<PendingInvite> invites)`
    - `AdminAccount(UUID id, String email, String fullName, String status, boolean mfaEnabled, Instant lastSeenAt, Instant createdAt)`, where `lastSeenAt` = max `admin_devices.last_seen_at`
    - `PendingInvite(UUID id, String email, Instant createdAt, Instant expiresAt)`
  - `POST /invites {email}` (step-up) → 201. The email is normalised and must not have a `users` row (409). Sends `admin-invite` with `{frontendUrl}/{path}/invite/{token}`. Audited.
  - `DELETE /invites/{id}` (step-up) → 204. Audited.
  - `POST /{id}/revoke` (step-up):
    - self → 409 `"you can't remove yourself"`
    - the last active MFA-enabled admin → 409 `"there must always be at least one admin"`
    - sets `DISABLED` and `SessionInvalidator.invalidateAll(id)`; audited
  - `POST /{id}/reset-2fa` (step-up):
    - self → 409 `"ask another admin to reset your 2-step verification"`
    - clears the sealed secret, `mfa_enabled`, `totp_last_step` and recovery codes; invalidates their sessions
    - issues an `ENROL` token and emails `admin-enrol` with `{frontendUrl}/{path}/setup/{token}`; audited
  - `POST /api/admin/me/recovery-codes` (step-up) → `EnrolFinish`: 10 new codes, the old ones deleted. Audited.
- `AdminBootstrap implements ApplicationRunner`: when `bootstrapEmail` is set, the console is configured, no active MFA-enabled admin exists and no live `INVITE` exists for that email, it issues an invite (`invitedBy` null) and emails it. It logs `"bootstrap admin invite sent"`, without the address.

- [ ] **Step 1: Write failing tests.**
  - `EnrolmentApiTest`:
    - `inviteAcceptEnrolSignsIn`: tokens → start → finish with `Totp.code` → `/api/admin/me` 200; 10 codes returned.
    - `recoveryCodesStoredHashed`: 10 rows of length 64, none equal to a returned code.
    - `inviteTokenSingleUse`: a second finish → 410.
    - `expiredInviteIs410`: MutableClock +73 h.
    - `weakPasswordRefused`
    - `inviteForExistingEmailIs409`
    - `wrongCodeKeepsTokenUsable`
    - `enrolTokenNeedsCurrentPassword`
  - `StepUpTest`: `missingStepUpIs403WithCode`, `passwordStepUpWorks`, `codeStepUpWorks`, `stepUpExpiresAfter5Minutes`.
  - `AdminUsersApiTest`:
    - `inviteSendsLinkWithAdminPath`: the logged email contains `/test-admin-path-0123456789/invite/`.
    - `cannotRevokeSelf`, `cannotRevokeLastAdmin`
    - `revokeEndsTheirSessions`
    - `reset2faBlocksSignInUntilReenrolled`: login → 403 `ENROL_REQUIRED`; the setup link + password + code works.
    - `regenerateRecoveryCodesReplacesOld`
    - `everyWriteAudited`
  - `AdminBootstrapTest`: `sendsOneInviteWhenNoAdmins` (running twice → one live token), `doesNothingWhenAdminExists`.
- [ ] **Step 2:** Run `mvn -q test -Dtest='EnrolmentApiTest,StepUpTest,AdminUsersApiTest,AdminBootstrapTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run the same command. Expected: PASS.
- [ ] **Step 5: Commit** `feat(admin): invites, 2FA enrolment, step-up and admin management`.

---

### Task 5: Products, stock and collections

**Files:**
- Create: `db/migration/V18__product_admin.sql`, `admin/catalog/ProductAdminService.java`, `admin/catalog/ProductAdminController.java`, `admin/catalog/CollectionAdminController.java`, `admin/catalog/Slugs.java`, `admin/catalog/dto/{ProductForm, AdminProductView, AdminProductRow, VariantView, ImageView, StatusChange, StockChange, CollectionForm, CatalogOptions}.java`
- Create: `storefront/StorefrontRevalidator.java`, `storefront/HttpStorefrontRevalidator.java`; frontend `src/app/internal/revalidate/route.ts`
- Modify: `support/TestBeans.java` (`RecordingRevalidator`, `@Primary`)
- Test: `admin/catalog/ProductAdminApiTest.java`, `admin/catalog/SlugsTest.java`, `admin/catalog/CollectionAdminApiTest.java`; frontend `src/app/internal/revalidate/route.test.ts`

**Schema (V18):** `alter table products add column first_published_at timestamptz; update products set first_published_at = created_at where status = 'ACTIVE';`

**Interfaces:**
- `Slugs.from(String name): String`:
  - NFD-normalise and strip combining marks, lowercase
  - runs of anything other than `[a-z0-9]` become `-`, trimmed of `-`, cut to 60 characters
  - empty → 400 `"add a name with some letters or numbers"`
- `ProductForm(String name, String slug, String nickname, String description, String fabricCare, String sizeFit, String colourLabel, List<String> colourFamilies, List<String> patternTags, UUID categoryId, List<UUID> collectionIds, long mrpPaise, long salePricePaise, int weightGrams, String hsnCode, boolean featured, Integer featuredRank, Instant expectedUpdatedAt)`. Validation, all 400 with field errors:
  - text fields via `TextSanitizer`: name 2–80; nickname ≤ 40; description ≤ 4000; fabricCare and sizeFit ≤ 2000; colourLabel ≤ 40
  - colourFamilies and patternTags: ≤ 5 each, each `^[a-z-]{2,20}$`
  - the category and collections must exist
  - `100 ≤ mrpPaise ≤ 10_000_000`, `0 < salePricePaise ≤ mrpPaise`
  - `50 ≤ weightGrams ≤ 5000`; hsnCode null or `^\d{4,8}$`; featuredRank null or 1–99
- `ProductAdminService`:
  - `create(UUID actor, ProductForm)`:
    - status `DRAFT`; slug = the given one or `Slugs.from(name)`; a taken slug → 409 `"another product already uses this link"`
    - inserts four variants (XS, S, M, L) at stock 0 with SKU `'DZ-' || upper(replace(slug,'-','')) || '-' || size`
  - `update(UUID actor, UUID id, ProductForm)`:
    - `updated_at` must equal `expectedUpdatedAt`, else 409 `"this product changed since you opened it — reload to see the latest"`
    - a slug change when `first_published_at` is set → 409 `"the link can't change once a product has been published"`
  - `setStatus(UUID actor, UUID id, String status)`:
    - `ACTIVE` needs at least one image → else 409 `"add at least one photo before publishing"`; the first publish sets `first_published_at`
    - `DRAFT` and `ARCHIVED` are always allowed
  - `setStock(UUID actor, UUID variantId, int expected, int stock)`:
    - `0 ≤ stock ≤ 9999`
    - `update product_variants set stock = :new, version = version + 1 where id = :id and stock = :expected`
    - zero rows → 409 `"stock changed to {current} since you opened this — check and try again"` with property `current`
  - Every write: audit with field maps for before/after. After commit, `CatalogService.evictAll()` and `revalidator.revalidate("catalog")`.
- Routes under `/api/admin`:
  - `GET products?q=&status=&page=` → `PageResult<AdminProductRow(UUID id, String slug, String name, String status, long salePricePaise, long mrpPaise, int stockTotal, String imageUrl, Instant updatedAt)>`
  - `GET products/{id}` → `AdminProductView`: every form field, plus `status`, `firstPublishedAt`, `updatedAt`, `variants: List<VariantView(UUID id, String size, String sku, int stock, int held)>` (held = open unexpired reservations) and `images: List<ImageView(UUID id, String url, String alt, int sortOrder)>`
  - `POST products` → 201; `PUT products/{id}`; `POST products/{id}/status {status}`; `PUT variants/{id}/stock {expected, stock}`
  - `GET catalog/options` → `CatalogOptions(categories, collections)` as `(id, slug, name)`
  - `GET/POST collections`, `PUT/DELETE collections/{id}`:
    - `CollectionForm(String name, String slug, String description, String bannerUrl, int sortOrder)` with the same slug rules; `bannerUrl` follows Task 9's image-URL rule
    - delete with products → 409 `"move this collection's products out first"`
- `StorefrontRevalidator.revalidate(String tag)`. The HTTP version POSTs `{frontendUrl}/internal/revalidate` with header `X-Daze-Proxy-Secret` and body `{"tag": tag}` on a virtual thread, with a 2 s connect/read timeout. Failure logs WARN; the storefront cache expires within minutes anyway.
- Frontend `internal/revalidate` (POST):
  - compare the header to `PROXY_SECRET` with `crypto.timingSafeEqual` on equal-length buffers
  - the tag must be `"catalog"`
  - call `revalidateTag` with the Next 16 signature from the docs
  - anything wrong → 404 JSON like the API proxy
  - `proxy.ts` (Task 10) and the `/api` proxy don't touch `/internal`

- [ ] **Step 1: Write failing tests.**
  - `SlugsTest`: `"Vanilla Latté Top"` → `"vanilla-latte-top"`; `"  Piña--Colada!! "` → `"pina-colada"`; `"!!!"` → 400.
  - `ProductAdminApiTest`:
    - `createDraftWithFourVariants`: SKUs match the pattern.
    - `duplicateSlugIs409`, `salePriceAboveMrpIs400`
    - `publishWithoutImageIs409`
    - `publishShowsOnStorefrontAtOnce`: insert an image row, publish, `GET /api/products/{slug}` 200 on the same test; `RecordingRevalidator` saw `"catalog"`.
    - `staleProductEditIs409`
    - `slugLockedAfterPublish`
    - `stockEditAfterSaleIs409`: read the stock, place and pay an order for that size, then set stock with the old expected value → 409 with `current`.
    - `archivedHiddenButOrderHistoryKeepsIt`
    - `everyWriteAudited`
    - `customerCannotReach`: one 403 check.
  - `CollectionAdminApiTest`: `createAndRename`, `deleteWithProductsIs409`.
  - `route.test.ts`: `wrongSecretIs404`, `unknownTagIs404`, `goodRequestRevalidates` (mocks `next/cache`).
- [ ] **Step 2:** Run `mvn -q test -Dtest='SlugsTest,ProductAdminApiTest,CollectionAdminApiTest'` and `npx vitest run src/app/internal`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run the same commands. Expected: PASS.
- [ ] **Step 5: Commit** `feat(admin): products, stock and collections with optimistic checks and storefront revalidation`.

---

### Task 6: Cloudinary signed uploads — product images and exchange photos

**Files:**
- Create: `media/CloudinaryProperties.java`, `media/CloudinarySigner.java`, `media/MediaService.java`, `media/CloudinaryClient.java`, `media/UploadTicket.java`, `media/UploadedImage.java`, `media/CustomerUploadController.java`, `media/E2eCloudinaryController.java` (`@Profile("e2e")`), `admin/catalog/ProductImageService.java`, `db/migration/V19__exchange_photos.sql`
- Modify: `admin/catalog/ProductAdminController.java`, `exchange/ExchangeService.java`, `exchange/dto/ExchangeRequestBody.java`, `exchange/ExchangeView.java`, `security/SecurityConfig.java` (CSRF ignore `/api/test/cloudinary/upload`; limit `exchange-photo` 20/hour on POST `/api/account/uploads/exchange-photo`), `application.yml`, `.env.example`
- Modify (frontend): `components/orders/ExchangeDialog.tsx` (+ test), `lib/orders.ts`
- Test: `media/CloudinarySignerTest.java`, `admin/catalog/ProductImageApiTest.java`, `exchange/ExchangePhotoApiTest.java`

**Schema (V19):** `alter table exchange_requests add column photos jsonb not null default '[]'`

**Interfaces:**
- `@ConfigurationProperties("daze.cloudinary") record CloudinaryProperties(@DefaultValue("") String cloudName, @DefaultValue("") String apiKey, @DefaultValue("") String apiSecret, @DefaultValue("") String uploadUrl)`:
  - `configured()`: all of the first three set
  - `uploadUrl()` defaults to `https://api.cloudinary.com/v1_1/{cloudName}/image/upload`
  - env `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET`; the e2e profile uses cloud `e2e`, secret `e2e-secret`, upload URL `/api/test/cloudinary/upload`
- `CloudinarySigner.sign(Map<String,String> params): String`: params sorted by key, joined `k=v` with `&`, the API secret appended, SHA-1 hex (Cloudinary's documented scheme; check their docs before go-live).
- `record UploadTicket(String uploadUrl, String apiKey, long timestamp, String folder, String allowedFormats, String signature, long maxBytes)`:
  - signed params: `allowed_formats=jpg,jpeg,png,webp,heic`, `folder`, `timestamp`
  - `maxBytes` = 10 485 760, enforced in the browser; Cloudinary's free plan has the same cap
- `record UploadedImage(String publicId, long version, String format, String signature)` is what the browser forwards from Cloudinary's response.
- `MediaService`:
  - `ticket(String folder): UploadTicket`: not configured → 503 `"photo uploads aren't set up yet"`
  - `verify(UploadedImage img, String folderPrefix): String url`:
    - `publicId` must start with `folderPrefix + "/"` and match `^[A-Za-z0-9/_-]{1,200}$`
    - `format` must be in the allowed list
    - `signature` must equal `sign({public_id, version})`, compared constant-time
    - else 400 `"that upload couldn't be verified — try again"`
    - returns `https://res.cloudinary.com/{cloud}/image/upload/f_auto,q_auto/v{version}/{publicId}.{format}`
- `CloudinaryClient.destroy(String publicId)`: a signed `POST …/image/destroy`, outside any transaction, best effort with a WARN on failure.
- Folders: products `daze/products`, site images `daze/site` (Task 9), exchange photos `daze/exchanges/{userId}`.
- Product image routes:
  - `POST /api/admin/uploads/product-image` → ticket
  - `POST /api/admin/products/{id}/images {image: UploadedImage, alt}` → `List<ImageView>`: at most 12 images (409 beyond); alt 1–200 required
  - `PATCH …/images/{imageId} {alt}`
  - `PUT …/images/order {imageIds}`: must be exactly the product's image ids → else 400 `"refresh and try reordering again"`
  - `DELETE …/images/{imageId}`: the last image of an `ACTIVE` product → 409 `"a published product needs at least one photo"`; after commit, destroy when `cloudinary_public_id` is set (seeded local images have none)
  - All audited; all evict and revalidate like Task 5.
- Exchange photos:
  - `POST /api/account/uploads/exchange-photo` → a ticket for the caller's folder
  - `ExchangeRequestBody` gains `List<UploadedImage> photos` (null = empty, at most 3, else 400); each is verified against `daze/exchanges/{callerId}`
  - stored as `[{publicId, url}]`
  - `ExchangeView` gains `List<String> photoUrls`, appended last
  - the ops email lists the photo links
- `E2eCloudinaryController`: `POST /api/test/cloudinary/upload` (multipart: `file`, `api_key`, `timestamp`, `folder`, `allowed_formats`, `signature`):
  - re-checks the signature with the signer → 401 if wrong
  - answers `{public_id: folder + "/e2e-" + uuid, version: 1, format: "png", signature: sign({public_id, version})}`
- Frontend `ExchangeDialog`:
  - an optional "add photos (up to 3)" file input (`accept="image/*"`), shown only when the ticket call doesn't return 503
  - files over `maxBytes` are refused in the browser with `"that photo is over 10 MB"`
  - each file is POSTed as `FormData` with plain `fetch` (no CSRF header, no cookies) to `ticket.uploadUrl`
  - thumbnails with a "remove" button; the request body carries the `UploadedImage`s

- [ ] **Step 1: Write failing tests.**
  - `CloudinarySignerTest`: `matchesCloudinaryDocsExample`. Params `eager=w_400,h_300,c_pad|w_260,h_200,c_crop`, `public_id=sample_image`, `timestamp=1315060510` with secret `abcd` → `bfd09f95f331f558cbd1320e67aa8d488770583e`.
  - `ProductImageApiTest`:
    - `addReorderAltDelete`
    - `forgedSignatureIs400`
    - `otherFolderIs400`: a valid signature but under `daze/exchanges/...`.
    - `reorderMustBeExactPermutation`
    - `lastImageOfActiveProductStays`
    - `thirteenthImageIs409`
    - `notConfiguredIs503`: nested properties.
  - `ExchangePhotoApiTest`: `requestWithPhotosStoresUrls`, `fourPhotosIs400`, `anotherCustomersFolderIs400`.
  - `ExchangeDialog.test.tsx`: `uploadsPhotoAndSendsIt` (mock fetch), `hidesPhotosWhenUnavailable`, `refusesLargeFile`.
- [ ] **Step 2:** Run `mvn -q test -Dtest='CloudinarySignerTest,ProductImageApiTest,ExchangePhotoApiTest'` and `npx vitest run src/components/orders`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run the same commands, plus `ExchangeApiTest`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(media): Cloudinary signed uploads for product images and exchange photos`.

---

### Task 7: Orders, refunds and shipments in the admin

**Files:**
- Create: `db/migration/V24__admin_orders.sql`, `admin/orders/AdminOrderQuery.java`, `admin/orders/AdminOrdersController.java`, `admin/orders/RefundService.java`, `admin/orders/ShipmentAdminController.java`, `admin/orders/dto/*`, `payment/RazorpayRejectedException.java`, `templates/email/order-partial-refund.html`
- Modify: `payment/PaymentService.java` (auto-refund queries scoped to `kind = 'AUTO'`), `payment/HttpRazorpayClient.java` (4xx on refund → `RazorpayRejectedException`), `payment/E2eRazorpayClient.java` (refund ids `rfnd_E2E…`), `shipment/ShipmentService.java` (`markCancelled`, `recentPickups`), `order/OrderQueryService.java` (label rule), `order/OrderEmails.java`, `email/EmailTemplates.java`
- Test: `admin/orders/AdminOrdersApiTest.java`, `admin/orders/RefundServiceTest.java`, `admin/orders/ShipmentAdminApiTest.java`; extend `order/OrderApiTest.java`, `payment/*` (unchanged expectations)

**Schema (V24):**
- `order_notes(id uuid pk default gen_random_uuid(), order_id uuid not null references orders(id), author_id uuid not null references users(id), body text not null, created_at timestamptz not null default now())`, indexed on `(order_id, created_at)`
- Refunds:
  - `alter table refunds add column kind text not null default 'AUTO' check (kind in ('AUTO','MANUAL')), add column created_by uuid references users(id)`
  - replace the status check with `status in ('PENDING','SUCCEEDED','FAILED')`
  - `drop index refunds_payment_uidx; create unique index refunds_auto_payment_uidx on refunds (razorpay_payment_id) where kind = 'AUTO';`
- `create index orders_status_created_idx on orders (status, created_at desc)`

**Interfaces:**
- `RazorpayRejectedException extends PaymentsUnavailableException`. It carries Razorpay's `error.description`, cleaned and cut to 200 characters. `PaymentService`'s automatic path catches the parent as before, so its behaviour doesn't change. Its insert becomes `on conflict (razorpay_payment_id) where kind = 'AUTO' do nothing`, and `pendingRefund` adds `and kind = 'AUTO'`.
- `GET /api/admin/orders?status=&kind=&q=&from=&to=&page=` → `PageResult<AdminOrderRow(String number, Instant createdAt, String status, String label, String kind, String customerName, String email, long totalPaise, int itemCount, String shipmentStatus)>`:
  - with no `status`, every status except `PENDING_PAYMENT` and `EXPIRED`; `status=ALL` lists everything
  - `q` matches the number (case-insensitive prefix), `contact_email` or `ship_name` via `LikeEscape`
  - newest first
- `GET /api/admin/orders/to-pack` → `List<AdminOrderRow>`: `PAID` orders (both kinds) with no live shipment, oldest first.
- `GET /api/admin/orders/{number}` → `AdminOrderDetail`:
  - the order head, address snapshot, packaging name and items
  - `payments: List<(paymentId, status, amountPaise, method, createdAt)>`
  - `refunds: List<RefundView(UUID id, long amountPaise, String status, String kind, String reason, String razorpayRefundId, Instant createdAt)>`
  - `refundablePaise`
  - `shipment: ShipmentView` with `events`
  - `exchanges: List<ExchangeView>`
  - `notes: List<(authorName, body, createdAt)>`
  - `exchangeOf`, `replacementNumbers`
  - Audits `ORDER_VIEWED`.
- `POST /api/admin/orders/{number}/notes {body}` (1–1000 characters) → 201. Audited.
- `RefundService.refund(UUID actor, String number, long amountPaise, String reason, boolean restock): RefundView`, behind `POST /api/admin/orders/{number}/refunds` (step-up):
  1. **Transaction 1.** Lock the order `for update`.
     - It must be kind `SALE`, status `PAID`, `NEEDS_ATTENTION` or `REFUNDED`, with a captured or authorised payment equal to `orders.razorpay_payment_id`. Else 409 `"this order has no payment to refund"`.
     - A `PENDING` manual refund on that payment → 409 `"a refund for this order is still pending — settle it first"`.
     - `refundable = payment.amount − sum(SUCCEEDED + PENDING refunds on that payment)`. The amount must satisfy `100 ≤ amount ≤ refundable` → else 400 `"you can refund between ₹1 and {₹refundable}"`. The reason is 3–200 characters.
     - `restock` only when this refund completes the full amount **and** there's no live shipment or it's still `MANIFESTED` → else 409 `"the parcel has left — restock it when it comes back"`.
     - Insert a `PENDING` `MANUAL` refund with `created_by`. Audit `REFUND_REQUESTED`.
  2. **Outside any transaction:** `razorpay.refund(paymentId, amount, reason)`.
  3. **Transaction 2, by outcome:**
     - Success → `SUCCEEDED` with the refund id. If the payment is now fully refunded: order `REFUNDED`, payment `REFUNDED`, restock each line if asked. After commit, email the customer: `sendRefunded` for full, the new `sendPartialRefund(orderId, amountPaise, reason)` otherwise.
     - `RazorpayRejectedException` → `FAILED`, then 422 with Razorpay's description.
     - Any other `PaymentsUnavailableException` → stays `PENDING`, 503 `"razorpay didn't confirm the refund — check the Razorpay dashboard, then settle it here"`.
- `POST /api/admin/refunds/{id}/settle {outcome: "SUCCEEDED"|"FAILED", razorpayRefundId?}` (step-up): pending manual refunds only (else 409). `SUCCEEDED` needs an id matching `^rfnd_[A-Za-z0-9]{6,30}$` and applies step 3's success branch without the Razorpay call. Audited `REFUND_SETTLED`.
- Shipments (delegating to `ShipmentService`, each audited):
  - `POST /api/admin/orders/{number}/shipment` → `create`
  - `GET …/label` → `application/pdf` with `Content-Disposition: attachment; filename="label-{number}.pdf"`
  - `POST …/shipment/record {waybill}` → `recordExisting`
  - `POST …/shipment/cancel {reason}` → the new `ShipmentService.markCancelled(String number, String reason)`: `MANIFESTED` only, else 409 `"only a shipment that hasn't been picked up can be marked cancelled"`; the reason goes into `failure_reason`
  - `POST /api/admin/pickups {date, time, expectedCount}` → `schedulePickup`
  - `GET /api/admin/pickups` → the newest 20 `pickup_requests`
- `OrderQueryService`: statuses `REFUNDED`, `NEEDS_ATTENTION` and `CANCELLED` keep their own label even when a shipment exists (Plan 3's deferred minor, which matters now).

- [ ] **Step 1: Write failing tests.**
  - `AdminOrdersApiTest`:
    - `listFiltersAndSearch`: lowercase number prefix; partial email; `q="%"` matches nothing extra.
    - `toPackListsPaidWithoutShipment`: includes an exchange replacement after `markReceived`.
    - `detailShowsEverythingAndIsAudited`
    - `notesAreAudited`
  - `RefundServiceTest`:
    - `partialRefundKeepsStatusAndEmails`
    - `fullRefundMarksRefundedAndRestocksWhenAsked`
    - `refundAboveRefundableIs400`
    - `secondRefundWhilePendingIs409`
    - `razorpayTimeoutLeavesPending503`, then `settleSucceededMarksRefunded`
    - `razorpayRejectionMarksFailed422AndFreesAmount`
    - `refundNeedsStepUp`
    - `restockRefusedAfterPickup`
    - `autoRefundStillOncePerPayment`: Plan 2's duplicate-payment flow inserts one AUTO row on redelivery.
  - `ShipmentAdminApiTest`: `createAndDownloadLabel`, `recordExistingWaybill`, `cancelManifestedOnly`, `schedulePickupAndList`, `everyActionAudited`.
  - `OrderApiTest`: `refundedShippedOrderShowsRefundedToCustomer`.
- [ ] **Step 2:** Run `mvn -q test -Dtest='AdminOrdersApiTest,RefundServiceTest,ShipmentAdminApiTest,OrderApiTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run the same command, then the full `mvn -q test` (Plan 2's payment tests must stay green). Expected: PASS.
- [ ] **Step 5: Commit** `feat(admin): orders, partial and full Razorpay refunds, and shipment actions`.

---

### Task 8: Exchange queue, customers, overview and the audit view

**Files:**
- Create: `admin/exchanges/AdminExchangesController.java`, `admin/customers/AdminCustomersService.java`, `admin/customers/AdminCustomersController.java`, `admin/overview/OverviewQuery.java`, `admin/overview/OverviewController.java`, `audit/AuditController.java`, DTOs
- Test: `admin/exchanges/AdminExchangesApiTest.java`, `admin/customers/AdminCustomersApiTest.java`, `admin/overview/OverviewApiTest.java`, `audit/AuditApiTest.java`

**Interfaces:**
- Exchanges:
  - `GET /api/admin/exchanges?status=&page=` (default `REQUESTED`) → `PageResult<AdminExchangeRow(UUID id, String orderNumber, String customerName, String productName, String fromSize, String toSize, int qty, String reason, List<String> photoUrls, String status, Instant createdAt, String replacementNumber)>`
  - `POST /api/admin/exchanges/{id}/approve {note?}`, `/reject {reason}`, `/received`, `/cancel {reason}` delegate to `ExchangeAdminService` and audit in the same transaction. Wrap each call in a `TransactionTemplate` that also calls `AuditService.record`; an exception rolls both back.
- Customers:
  - `GET /api/admin/customers?q=&page=` → `PageResult<AdminCustomerRow(UUID id, String fullName, String email, String status, boolean verified, Instant createdAt, int orderCount, long spentPaise)>`
    - role `CUSTOMER` only; `spentPaise` = the sum of `PAID`/`REFUNDED` SALE totals minus succeeded refunds
    - a deleted account shows as name `"deleted account"`
  - `GET /api/admin/customers/{id}` → `AdminCustomerDetail(profile, List<AddressDto> addresses, List<AdminOrderRow> orders)`; audits `CUSTOMER_VIEWED`. An admin id → 404.
  - `POST /{id}/disable {reason}` (3–200 characters): `DISABLED` + `SessionInvalidator.invalidateAll`. `POST /{id}/enable`. Both audited.
- Overview: `GET /api/admin/overview` → `Overview`:
  - `revenue: {today, last7Days, last30Days}`, each `(long grossPaise, long refundedPaise, int orders)`:
    - gross = SALE orders with `paid_at` in the window
    - refunded = succeeded refunds created in the window
    - "today" starts at midnight `Asia/Kolkata`
  - `ordersByStatus: Map<String,Integer>`
  - `toPack`, `needsAttention`, `exchangesWaiting`, `pendingRefunds`
  - `lowStock: List<(productName, slug, size, free)>`: ACTIVE products with free stock (stock minus open holds) ≤ 2, lowest first, max 20
  - `topProducts: List<(name, slug, qty, revenuePaise)>`: last 30 days, top 5 by qty
- Audit: `GET /api/admin/audit?actor=&action=&entity=&entityId=&from=&to=&page=` → `AuditQuery.search`. There are no other methods; PUT, POST and DELETE → 405.

- [ ] **Step 1: Write failing tests.**
  - `AdminExchangesApiTest`: `queueShowsRequestedWithPhotos`, `approveCreatesReplacementAndAudits`, `rejectNeedsReason`, `approveWhenSoldOutIs409AndAuditsNothing`.
  - `AdminCustomersApiTest`: `searchEscapesWildcards`, `viewIsAudited`, `disableEndsSessionsAndBlocksLogin`, `adminAccountsAreNotCustomers`.
  - `OverviewApiTest`: `revenueWindowsUseIndiaMidnight` (orders at 23:50 and 00:10 IST with MutableClock), `lowStockCountsHolds`, `topProductsLast30Days`.
  - `AuditApiTest`: `filtersByEntity`, `noWriteMethods`.
- [ ] **Step 2:** Run `mvn -q test -Dtest='AdminExchangesApiTest,AdminCustomersApiTest,OverviewApiTest,AuditApiTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run the same command. Expected: PASS.
- [ ] **Step 5: Commit** `feat(admin): exchange queue, customers, overview metrics and audit search`.

---

### Task 9: Content, home page, categories and settings — and the storefront reads them

**Files:**
- Create: `db/migration/V25__home_content.sql`, `admin/content/ContentAdminService.java`, `admin/content/ContentAdminController.java`, `site/HomeSettings.java`, `site/SiteController.java`, `site/dto/SiteChrome.java`, `admin/content/dto/*`
- Modify: `settings/BusinessSettings.java` (+ `registrationLine`), `settings/SettingsService.java` (`home()`, writes), `content/ContentController.java` (evict on admin edit), `receipt` and `checkout` callers of `BusinessSettings` if the constructor changes
- Modify (frontend): `components/layout/AnnouncementBar.tsx`, `components/home/Hero.tsx`, `components/layout/Footer.tsx`, `lib/types.ts` (+ `SiteChrome`), `lib/site.ts` (drop `legalName`)
- Test: `admin/content/ContentAdminApiTest.java`, `admin/content/HomeSettingsApiTest.java`, `admin/content/SettingsAdminApiTest.java`; frontend `Hero.test.tsx`, `AnnouncementBar.test.tsx`, `Footer.test.tsx`, `Markdown.test.tsx`

**Schema (V25):**
- Insert `site_settings('home', …)` seeded with today's storefront, so nothing changes visually:
  - `announcement`: `{"enabled": true, "text": "25% off collection 1 · every order packed with your name on it"}`
  - one hero slide: `imageUrl "/lifestyle/hero-1.webp"`, the current alt text, `eyebrow "collection 1 · what's on the menu?"`, `headline "summer, but make it"`, `headlineAccent "dazé"`, `primaryCta {label "shop now", href "/shop"}`, `secondaryCta {label "see the menu", href "/collections/whats-on-the-menu"}`
- `update site_settings set value = value || '{"registrationLine": null}' where key = 'business'`

**Interfaces:**
- `record HomeSettings(Announcement announcement, List<HeroSlide> heroSlides)`:
  - `Announcement(boolean enabled, String text)`
  - `HeroSlide(String imageUrl, String alt, String eyebrow, String headline, String headlineAccent, Cta primaryCta, Cta secondaryCta)`
  - `Cta(String label, String href)`
- Validation shared by home, categories and collection banners (400 with field errors):
  - announcement text 1–120
  - 1–3 slides; alt 1–200; eyebrow ≤ 60; headline 1–60; accent ≤ 20; CTA label 1–24; `secondaryCta` optional
  - **href** must match `^/(?![/\\])[A-Za-z0-9\-._~/?=&%#]*$`
  - **image URL** must be a local path `^/[A-Za-z0-9/_.-]+$` or start with `https://res.cloudinary.com/{cloudName}/image/upload/`
- Routes under `/api/admin`:
  - `GET content` → `List<(key, title, updatedAt)>`
  - `GET content/{key}`, `PUT content/{key} {title, bodyMarkdown, expectedUpdatedAt}`:
    - existing keys only (404 otherwise); title 1–80; body ≤ 50 000 characters, control characters stripped
    - a stale `updatedAt` → 409 `"this page changed since you opened it — reload to see the latest"`
    - evicts the `content` cache and revalidates
  - `GET home`, `PUT home` (whole document)
  - `POST uploads/site-image` → ticket for `daze/site`; `POST uploads/verify {image, folder: "site"}` → `{url}`
  - `PUT categories/{id} {name, imageUrl, sortOrder}`: name 1–40
  - `GET settings` → `{shipping: ShippingSettings, business: BusinessSettings}`
  - `PUT settings/shipping` (step-up):
    - flat fees 0–1 000 000; threshold null or ≥ 0; markup 0–100 000
    - origin pincode null or valid (`Pincodes.require`)
    - pickup location ≤ 80; return address ≤ 300; package dimensions 1–200 cm
  - `PUT settings/business` (step-up):
    - legal name 1–120; registered address ≤ 300; registration line ≤ 120
    - GSTIN null or `^\d{2}[A-Z]{5}\d{4}[A-Z][1-9A-Z]Z[0-9A-Z]$`
    - `gstEnabled = true` → 400 `"GST invoices aren't built yet — leave this off until the developer adds them"`
  - Every write audited (`CONTENT_UPDATED`, `HOME_UPDATED`, `CATEGORY_UPDATED`, `SETTINGS_UPDATED`). After commit: evict the relevant caches (`SettingsService.evict`, `CatalogService.evictAll` for categories) and revalidate.
- Public `GET /api/site` → `SiteChrome(Announcement announcement, List<HeroSlide> heroSlides, Footer footer)`:
  - `announcement` is null when disabled
  - `Footer(String legalName, String registeredAddress, String registrationLine)`
  - cached through the `settings` cache
- Storefront, all reading `serverFetch<SiteChrome>("/api/site")`:
  - `AnnouncementBar` renders nothing when null.
  - `Hero`: one slide renders exactly as today. With 2–3 slides it crossfades every 7 s, pauses while hovered or focused, never auto-advances under `prefers-reduced-motion`, and has dot buttons labelled `"show slide {n}"`.
  - `Footer`: `© 2026 {legalName}. Dazé is a registered company.`, then the registration line and registered address when set, then `Prices in INR.`

- [ ] **Step 1: Write failing tests.**
  - `ContentAdminApiTest`: `editShowsOnPublicApiAtOnce`, `staleContentEditIs409`, `unknownKeyIs404`, `audited`.
  - `HomeSettingsApiTest`:
    - `seededHomeMatchesStorefront`
    - `unsafeHeroLinksAre400`: `javascript:alert(1)`, `//evil.example`, `/\evil`, `https://evil.example`.
    - `foreignImageHostIs400`
    - `fourSlidesIs400`
    - `publicSiteHidesDisabledAnnouncement`
  - `SettingsAdminApiTest`: `needsStepUp`, `gstEnableRefused`, `badPincodeIs400`, `newFlatFeeUsedAtCheckoutAtOnce`, `audited`.
  - `Hero.test.tsx`: `singleSlideIsStatic`, `reducedMotionDoesNotAdvance`, `dotsSwitchSlides`.
  - `AnnouncementBar.test.tsx`: `hiddenWhenNull`.
  - `Footer.test.tsx`: `showsLegalNameAndRegistration`.
  - `Markdown.test.tsx`: `scriptTagIsNotRendered`, `javascriptLinkIsNeutralised`.
- [ ] **Step 2:** Run `mvn -q test -Dtest='ContentAdminApiTest,HomeSettingsApiTest,SettingsAdminApiTest'` and `npx vitest run`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run the same commands, then `npm run lint`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(admin): editable announcement, hero, pages, categories and settings`.

---

### Task 10: Admin console shell, secret path and sign-in screens

**Files:**
- Move: every storefront route under `src/app/` except `api/`, `internal/`, `layout.tsx`, `globals.css`, `error.tsx`, `global-error.tsx` and `not-found.tsx` → `src/app/(shop)/` with `git mv`. URLs don't change.
- Create: `src/app/(shop)/layout.tsx`, `src/components/layout/ShopFrame.tsx`, `src/proxy.ts`, `src/lib/admin/{route.ts, api.ts, types.ts, base.tsx}`, `src/app/admin-console/layout.tsx`, `src/app/admin-console/{login, verify}/page.tsx`, `src/app/admin-console/invite/[token]/page.tsx`, `src/app/admin-console/setup/[token]/page.tsx`, `src/components/admin/{AdminShell, AdminNav, RequireAdmin, StepUpProvider, StepUpDialog, EnrolForm, QrCode, RecoveryCodes, StatusChip, DataTable, Money}.tsx`
- Modify: `src/app/layout.tsx` (html, body, fonts and skip link only), `src/app/not-found.tsx` (wraps in `ShopFrame`), `package.json` (`qrcode`, `@types/qrcode`)
- Test: `lib/admin/route.test.ts`, `lib/admin/api.test.ts`, `components/admin/StepUpProvider.test.tsx`, `components/admin/EnrolForm.test.tsx`, `app/admin-console/login/page.test.tsx`

**Interfaces:**
- `resolveAdminRoute(pathname: string, adminPath: string | undefined): { kind: "admin"; target: string } | { kind: "hidden" } | { kind: "pass" }`:
  - an invalid or missing `adminPath` → any `/admin-console…` is `hidden`, everything else `pass`
  - `/{adminPath}` or `/{adminPath}/rest` → `admin`, target `/admin-console` + rest
  - `/admin-console…` → `hidden`
- `proxy.ts` (Next 16's renamed middleware; check the docs):
  - `admin` → `NextResponse.rewrite(target)` with headers `X-Robots-Tag: noindex, nofollow`, `Cache-Control: no-store`, `Referrer-Policy: no-referrer`
  - `hidden` → the storefront's normal 404 with status 404 (rewrite to a path that matches no route, and check the status in e2e)
  - the matcher skips `/api`, `/internal`, `/_next` and files with an extension
- `ShopFrame`: today's `AuthProvider`, `AnnouncementBar`, `SiteChrome`, `Footer`, `CookieBanner` and `SmoothScroll` tree, moved out of the root layout unchanged.
- `admin-console/layout.tsx` (server):
  - reads `process.env.ADMIN_PATH` and renders `<AdminBaseProvider base={"/" + path}>`
  - metadata `robots: { index: false, follow: false }`, title template `"%s · dazé admin"`
  - no storefront chrome, cookie banner or analytics
- `lib/admin/api.ts`, `adminFetch<T>(path, init)`:
  - wraps `apiFetch`
  - a 401 on anything except `/api/admin/auth/*` → `router.replace(base + "/login")`
  - a 403 with `code === "STEP_UP_REQUIRED"` → awaits `StepUpProvider.request()` (a dialog asking for "your password or a code from your authenticator app"), then retries once; cancelling throws `ApiError(403)`
- Screens and copy:
  - `login`: email, password, "sign in". A 403 `ENROL_REQUIRED` shows its detail.
  - `verify`: "enter the 6-digit code from your authenticator app", a "use a recovery code instead" toggle, "verify".
  - `invite/[token]`: name, password (with the storefront's password rules text), then `EnrolForm`. `setup/[token]`: password, then `EnrolForm`.
  - `EnrolForm`:
    - the QR code (`qrcode` → data URL from `otpauthUri`; the secret never leaves the browser)
    - "can't scan? enter this key:" plus the secret in groups of 4
    - code input, "turn on 2-step verification"
    - then `RecoveryCodes`: a list, "copy all", "download as .txt", and a required checkbox "i've saved these somewhere safe" before "continue"
- `AdminShell`:
  - sidebar nav (overview, orders, products, collections, exchanges, customers, content, settings, admins, audit log); a top bar with a menu button below 1024 px
  - the signed-in name and "sign out"
  - `RequireAdmin` loads `/api/admin/me` before rendering children
- Visual direction, applied with the frontend-design skill when building:
  - "the back room of the shop": the storefront's cream and ink
  - `pink-deep` only for primary actions and attention badges
  - Fredoka for page titles only; DM Sans everywhere else, with `tabular-nums` for money, stock and dates
  - hairline `ink/10` rules, lowercase labels like the storefront
  - `StatusChip` has one fixed colour per order, shipment, exchange and product status, used on every screen
  - `DataTable` becomes stacked cards below 640 px

- [ ] **Step 1: Write failing tests.**
  - `route.test.ts`: `adminPathRewrites`, `nestedPathRewrites`, `internalPathHidden`, `unsetPathHidesEverything`, `shortPathHidesEverything`, `storefrontPasses`.
  - `api.test.ts`: `stepUpThenRetry`, `cancelStepUpThrows`, `unauthorisedRedirectsToLogin`.
  - `StepUpProvider.test.tsx`: `submitsPasswordOrCode`.
  - `EnrolForm.test.tsx`: `showsGroupedKey`, `continueNeedsSavedCheckbox`.
  - `login/page.test.tsx`: `enrolRequiredShowsDetail`, `successGoesToVerify`.
- [ ] **Step 2:** Run `npx vitest run src/lib/admin src/components/admin src/app/admin-console`. Expected: FAIL.
- [ ] **Step 3: Implement.** Do the `git mv` into `(shop)` first and run `npx vitest run` and `npx playwright test e2e/browse.spec.ts` to prove the storefront is unchanged. Then build the shell.
- [ ] **Step 4:** Run `npx vitest run`, `npm run lint` and `npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(admin-ui): secret-path console shell, sign-in, 2FA enrolment and step-up`.

---

### Task 11: Console screens — products, orders, exchanges

**Files:**
- Create: `src/app/admin-console/{page.tsx (overview placeholder until Task 12), products/page.tsx, products/new/page.tsx, products/[id]/page.tsx, collections/page.tsx, orders/page.tsx, orders/[number]/page.tsx, exchanges/page.tsx}`
- Create: `src/components/admin/products/{ProductTable, ProductEditor, StockGrid, ImageManager, StatusActions}.tsx`, `src/components/admin/orders/{OrderTable, OrderDetail, RefundDialog, ShipmentPanel, PickupDialog, NotesPanel}.tsx`, `src/components/admin/exchanges/ExchangeQueue.tsx`, `src/lib/admin/uploads.ts`
- Test: `ProductEditor.test.tsx`, `StockGrid.test.tsx`, `ImageManager.test.tsx`, `RefundDialog.test.tsx`, `ShipmentPanel.test.tsx`, `ExchangeQueue.test.tsx`

**Interfaces (screens consume Tasks 5–8's routes exactly):**
- **Products list:** search, status tabs (all, draft, active, archived), rows with thumbnail, name, price (MRP struck through when different), stock total and status chip; "new product".
- **Product editor**, sections in order:
  - **basics:** name, link (slug, read-only once published, with the reason shown), nickname, category, collections
  - **price:** MRP and sale price in rupees, converted to paise, with the live "{n}% off" shown
  - **details:** description, fabric & care, size & fit
  - **tags:** colour label, colour families, pattern tags
  - **shipping:** weight in grams, HSN code
  - **featured:** toggle and rank
  - Save sends `expectedUpdatedAt`. A 409 shows `"this product changed since you opened it"` with a "reload" button that keeps nothing.
- **`StockGrid`:** four rows (XS–L) showing stock, held and an input. Each row saves alone with `{expected, stock}`. A 409 shows `"now {current} — check and save again"` and updates `expected` to `current`.
- **`ImageManager`:**
  - "add photos" (multiple) → ticket → direct upload → `POST images` with alt (required before the add button enables)
  - native drag-and-drop reorder **plus** "move up" / "move down" buttons for keyboard users; the order saves on drop
  - alt edit inline; remove with a confirm
- **`StatusActions`:** "publish", "move to draft", "archive", each confirmed. A publish 409 shows its detail.
- **Collections:** list plus a create/edit dialog; delete shows the 409 detail.
- **Orders list:** tabs "to pack" (`/to-pack`), "needs attention" (`status=NEEDS_ATTENTION`) and "all"; search; date range.
- **Order detail:**
  - items, customer and address, packaging name, payment and refunds, `ShipmentPanel`, exchanges, `NotesPanel`
  - "view customer" links to Task 12's customer page
- **`RefundDialog`:**
  - amount in rupees (defaults to the full refundable amount), reason, and "put items back in stock" (enabled only for a full refund before pickup)
  - submit through `adminFetch`, so step-up appears when needed
  - a 503 shows the pending message, and the refunds list shows a pending row with "settle" (outcome plus refund id)
- **`ShipmentPanel`:**
  - none or failed → "create shipment", plus "record an existing waybill"
  - manifested → waybill, "print label" (opens the PDF route in a new tab), "mark cancelled"
  - later → status and tracking events
  - the "didn't confirm" 503 detail is shown verbatim
- **`PickupDialog`** (on the orders page): date (today or later), time, number of parcels (defaults to the to-pack count).
- **Exchange queue:** status tabs; each card has the order link, sizes, reason, photo thumbnails (open full-size) and the actions for its status (approve with an optional note, reject with a required reason, mark return received, cancel).

- [ ] **Step 1: Write failing tests.**
  - `ProductEditor.test.tsx`: `showsPercentOff`, `slugReadOnlyAfterPublishWithReason`, `staleSaveShowsReload`.
  - `StockGrid.test.tsx`: `conflictUpdatesExpected`.
  - `ImageManager.test.tsx`: `altRequiredBeforeAdd`, `moveDownReordersAndSaves`.
  - `RefundDialog.test.tsx`: `defaultsToRefundable`, `restockOnlyForFullRefund`, `pendingShowsSettle`.
  - `ShipmentPanel.test.tsx`: `actionsFollowStatus`.
  - `ExchangeQueue.test.tsx`: `rejectNeedsReason`.
- [ ] **Step 2:** Run `npx vitest run src/components/admin`. Expected: FAIL.
- [ ] **Step 3: Implement**, applying Task 10's visual direction. Check each screen at 375 px and 1280 px in the browser pane against the dev API.
- [ ] **Step 4:** Run `npx vitest run` and `npm run lint`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(admin-ui): products, orders, refunds, shipments and the exchange queue`.

---

### Task 12: Console screens — overview, customers, content, settings, admins, audit log

**Files:**
- Create: `src/app/admin-console/{page.tsx, customers/page.tsx, customers/[id]/page.tsx, content/page.tsx, content/[key]/page.tsx, content/home/page.tsx, settings/page.tsx, admins/page.tsx, audit/page.tsx}`
- Create: `src/components/admin/{overview/OverviewCards, customers/CustomerTable, customers/CustomerDetail, content/PageEditor, content/HomeEditor, content/CategoryImages, settings/ShippingSettingsForm, settings/BusinessSettingsForm, admins/AdminList, admins/InviteDialog, audit/AuditTable, audit/ChangeDiff}.tsx`
- Test: `OverviewCards.test.tsx`, `CustomerDetail.test.tsx`, `PageEditor.test.tsx`, `HomeEditor.test.tsx`, `BusinessSettingsForm.test.tsx`, `AdminList.test.tsx`, `ChangeDiff.test.tsx`

**Interfaces:**
- **Overview:**
  - revenue cards for today, 7 days and 30 days: net amount large, then gross, refunded and order count small
  - attention row: to pack, needs attention, exchanges waiting and pending refunds, each linking to its filtered list
  - low stock and top products lists
  - no funnel; Plan 5 adds it
- **Customers:** search and table. The detail page shows profile, addresses and orders, plus "disable account" (reason required) or "enable account". A line under the title says `"viewing this record is logged"`.
- **Content:**
  - a pages list
  - `PageEditor`: a textarea and a live preview using the storefront `Markdown` component side by side (stacked on mobile); save with `expectedUpdatedAt` and the 409 reload pattern
  - `HomeEditor`:
    - announcement toggle and text with a character count
    - up to 3 hero slides; each has an image (upload through the site-image ticket and verify, or keep the current URL), alt, eyebrow, headline + accent, and the two CTAs with link fields
    - a preview of the slide using the storefront `Hero` markup
    - field errors from the API are shown on their fields
  - `CategoryImages`: the four categories with image upload and sort order.
- **Settings:**
  - `ShippingSettingsForm`: fees in rupees, free-shipping threshold (blank = off), markup, origin pincode, pickup location (with the note `"must match the warehouse name in Delhivery One exactly"`), return address, package size
  - `BusinessSettingsForm`: legal name, registered address, registration line, GSTIN, and the GST toggle disabled with `"GST invoices aren't built yet"`
  - Both save through `adminFetch` (step-up).
- **Admins:**
  - the list with status and last seen; pending invites with "revoke invite"
  - "invite admin"; per-admin "remove" and "reset 2-step verification" (each confirmed, hidden for yourself)
  - "my recovery codes": "{n} left" plus "make new codes", which shows `RecoveryCodes`
- **Audit log:** filters (who, action, entity, entity id, date range), a 50-per-page table (time IST, who, action, entity, IP), and expandable `ChangeDiff` rows listing each changed field as before → after.

- [ ] **Step 1: Write failing tests.**
  - `OverviewCards.test.tsx`: `netIsGrossMinusRefunded`.
  - `CustomerDetail.test.tsx`: `disableNeedsReason`.
  - `PageEditor.test.tsx`: `previewUpdatesLive`, `staleSaveShowsReload`.
  - `HomeEditor.test.tsx`: `maxThreeSlides`, `apiFieldErrorShownOnField`.
  - `BusinessSettingsForm.test.tsx`: `gstToggleDisabled`.
  - `AdminList.test.tsx`: `noRemoveOnSelf`.
  - `ChangeDiff.test.tsx`: `listsChangedFieldsOnly`.
- [ ] **Step 2:** Run `npx vitest run src/components/admin`. Expected: FAIL.
- [ ] **Step 3: Implement**, checking each screen at 375 px and 1280 px.
- [ ] **Step 4:** Run `npx vitest run`, `npm run lint` and `npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(admin-ui): overview, customers, content, settings, admins and audit log`.

---

### Task 13: Admin end-to-end flow, e2e routes, docs

**Files:**
- Create: `admin/auth/TestAdminController.java` (`@Profile("e2e")`), `frontend/e2e/admin.spec.ts`, `frontend/e2e/support/totp.ts`, `frontend/e2e/fixtures/photo.png` (a small PNG), `docs/admin-setup.md`
- Modify: `frontend/playwright.config.ts`, `application-e2e.yml` (or the e2e profile config: admin key, path, Cloudinary e2e values), `.env.example`, `docs/superpowers/plans/README.md`
- Test: `admin/auth/TestAdminControllerProfileTest.java`

**Interfaces:**
- `POST /api/test/admin/invite {email}` → `{token}` (e2e profile only). It issues an `INVITE` like the admin route, without step-up.
- `TestAdminControllerProfileTest`: without the e2e profile → 404.
- `e2e/support/totp.ts`, using `node:crypto` with no new dependency:
  - `totp(base32Secret, at = Date.now()): string`
  - `nextTotp(secret, usedSteps: Set<number>): Promise<string>` waits for a step not in the set, so a code is never reused
- `playwright.config.ts`: both servers get `ADMIN_PATH = "e2e-admin-0123456789abcdef"`; the API gets `ADMIN_TOTP_KEY` (a fixed test key) and the Cloudinary e2e values.
- `docs/admin-setup.md` covers:
  - the env vars and how to generate them (`openssl rand -base64 32` for `ADMIN_TOTP_KEY`; a 24-character random `ADMIN_PATH`)
  - first admin: set `ADMIN_BOOTSTRAP_EMAIL`, deploy, open the emailed link, enrol, then remove the variable
  - what to do if the phone is lost (a recovery code, or another admin resets 2FA)
  - **never rotate `ADMIN_TOTP_KEY`** without every admin re-enrolling, because old secrets can't be decrypted
  - the IP allowlist, settling a pending refund, the "didn't confirm" shipment procedure (linking `docs/delhivery-setup.md`), and the Cloudinary keys

- [ ] **Step 1: Write the failing e2e test** `admin.spec.ts`. Each run uses unique emails and product names (timestamp suffix).
  1. `"admin console stays hidden"`: `/admin-console` → status 404 with the storefront's not-found text. A logged-out `GET /api/admin/me` through the proxy → 401.
  2. `"invite, enrol, build a product, ship and refund an order"`:
     - The test route makes an invite. Open `/{ADMIN_PATH}/invite/{token}`, enter the name and a strong password, read the key from "can't scan? enter this key", enter `totp(key)`, tick "i've saved these", "continue" → the overview heading is visible.
     - Products → "new product": name `e2e top {ts}`, category tops, MRP 2000, sale 1500 → save. Stock M = 3. Add `photo.png` with alt `"e2e photo"`. "publish".
     - Open `/products/e2e-top-{ts}` in a new page: the name and `₹1,500` are visible immediately (revalidation).
     - As a shopper (a new browser context), `signupVerified` and `buyOne(page, "e2e-top-{ts}", "M")`.
     - Admin: orders → "to pack" shows the order → open it → "create shipment" → `awb E2E` visible.
     - "refund" ₹100 with reason `"e2e partial"` → the step-up dialog appears → enter the password → `₹100` refunded row visible, status still paid.
     - "sign out", then sign in again with the password → the verify page → `nextTotp` → the overview.
     - Audit log filtered by entity `product` shows `PRODUCT_CREATED`.
- [ ] **Step 2:** Run `npx playwright test e2e/admin.spec.ts`. Expected: FAIL at the invite step (the test route answers 404 until `TestAdminController` exists).
- [ ] **Step 3: Implement** `TestAdminController`, its profile test, the Playwright config, the docs, `.env.example` and the roadmap row (Plan 4 "built; setup in `docs/admin-setup.md`").
- [ ] **Step 4:** Run `mvn -q test` (all green), `npx vitest run` (all green) and `npx playwright test` (every spec, including browse, checkout and shipping, green).
- [ ] **Step 5: Commit** `test(e2e): admin invite, 2FA, product, shipment and refund flow; admin setup docs`.

---

## Amendments (1 Dec 2026, after Task 6)

The developer added requirements mid-build. Tasks 1–6 are built. **Execution order from here: Task 14, Task 15, then Tasks 7–13**, with Tasks 9 and 11 as amended below. Storefront layout changes (new menu, collections page, home page, product-card and full-screen galleries, signup form) are a separate plan after this one; OTP sign-in waits on the client's answer from GoKwik; Blue Dart replaces Delhivery in its own plan once the client's API keys arrive.

Decisions made with the developer:
- **A collection discount is a real price cut:** an admin-set percentage off MRP for every product in the collection while it's on.
- **Products can have videos as well as photos,** chosen several at a time in one upload.
- **Hero banners are full-screen slides** (photo or video), several of them, each shown 7–8 seconds with left/right arrows, all editable from the admin.

### Task 14: Collection flags and collection discounts

**Files:**
- Create: `db/migration/V22__collection_flags.sql`, `catalog/PriceRules.java` (or the SQL view below plus a thin reader)
- Modify: `admin/catalog/CollectionAdminService.java`, `admin/catalog/dto/CollectionForm.java`, `admin/catalog/dto/AdminCollectionView.java`, `catalog/CatalogRepository.java`, `catalog/ProductSearchRepository.java`, `catalog/dto/CollectionDto.java`, `cart/CartService.java`, `checkout/CheckoutService.java`, `shipping/ShippingCheckController.java`, `admin/catalog/ProductAdminService.java` (list shows the effective price)
- Test: `admin/catalog/CollectionAdminApiTest.java` (extend), `catalog/CollectionDiscountTest.java`, extend `checkout/CheckoutApiTest.java`

**Schema (V22):**
- `alter table collections add column is_new boolean not null default false, add column discount_percent int check (discount_percent between 1 and 90), add column state text not null default 'LIVE' check (state in ('LIVE','COMING_SOON','HIDDEN')), add column teaser text`
- `create view product_prices as` one row per product: `product_id`, `mrp_paise`, `sale_price_paise`, `discount_percent` (the largest `discount_percent` among the product's `LIVE` collections, null if none) and `price_paise` = `least(sale_price_paise, floor(mrp_paise * (100 - discount_percent) / 10000) * 100)` when a discount applies, else `sale_price_paise` (whole rupees, rounded down).

**Interfaces:**
- **Every price a shopper sees or pays comes from `product_prices.price_paise`:** catalogue cards, product detail, search and suggestions, the bag, checkout quote and place-order, and the delivery check's subtotal. Replace each direct read of `products.sale_price_paise` for pricing with the view. `mrp_paise` stays the struck-through price. The admin product form still edits the product's own `salePricePaise`; the admin list shows both.
- A discount can only lower a price, never raise it. Overlapping discounts: the largest wins. A discount on a `COMING_SOON` or `HIDDEN` collection doesn't apply.
- A price that changes between quote and payment is caught by Plan 2's existing checkout re-pricing (`CheckoutChangedException`). Add a test for it, not new code.
- `CollectionForm` gains `boolean isNew`, `Integer discountPercent` (null = off, 1–90), `String state` (`LIVE` | `COMING_SOON` | `HIDDEN`, default `LIVE`), `String teaser` (≤ 120 characters, e.g. "dropping 20 december"). `AdminCollectionView` returns them.
- Public catalogue:
  - `CollectionDto` gains `isNew`, `discountPercent`, `state`, `teaser`
  - the collections list returns `LIVE` and `COMING_SOON` in sort order, never `HIDDEN`
  - a `COMING_SOON` collection's page returns the collection with an empty product list
  - a `HIDDEN` one is 404
- Every write is audited (`COLLECTION_SAVED`); after commit, `CatalogService.evictAll()` and revalidate `catalog`.

- [ ] **Step 1: Write failing tests.**
  - `CollectionDiscountTest`:
    - `discountAppliesEverywhere`: a 30% discount on a LIVE collection changes the price on the product card, the product detail, the bag, the checkout quote and the paid order line, all to `floor(mrp × 0.7 to whole rupees)`.
    - `largestDiscountWins`
    - `discountNeverRaisesPrice`: sale price below the discounted price stays.
    - `comingSoonOrHiddenDiscountIgnored`
    - `turningDiscountOffRestoresPrice`
  - `CollectionAdminApiTest`: `flagsRoundTrip`, `discountOutOfRangeIs400`, `hiddenNotListedPublicly`, `comingSoonListedWithNoProducts`, `audited`.
  - `CheckoutApiTest`: `discountChangedBeforePayIs409` (start checkout, change the discount, place → 409 with the new total).
- [ ] **Step 2:** Run `mvn -q test -Dtest='CollectionDiscountTest,CollectionAdminApiTest,CheckoutApiTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run the same command, then the full `mvn -q test` (Plan 1–3 price expectations unchanged while no discount is set). Expected: PASS.
- [ ] **Step 5: Commit** `feat(catalog): collection flags and collection-wide discounts`.

---

### Task 15: Product videos and multi-file uploads

**Files:**
- Create: `db/migration/V23__product_media.sql`
- Modify: `media/MediaService.java`, `media/UploadTicket.java`, `media/ImageUrls.java` (allow the account's `/video/upload/` path too), `media/E2eCloudinaryController.java`, `admin/catalog/ProductImageService.java`, `admin/catalog/ProductAdminController.java`, `admin/catalog/dto/ImageView.java`, `catalog/CatalogRepository.java` and `catalog/dto/ProductDetail.java` / `ProductCard.java`
- Test: extend `admin/catalog/ProductImageApiTest.java`, `media/CloudinarySignerTest.java` if the signer changes, `catalog/CatalogApiTest` (or the existing product-detail test)

**Schema (V23):** `alter table product_images add column kind text not null default 'IMAGE' check (kind in ('IMAGE','VIDEO')), add column poster_url text`

**Interfaces:**
- `POST /api/admin/uploads/product-media {kind: "IMAGE"|"VIDEO"}` → `UploadTicket`:
  - IMAGE: as today (folder `daze/products`, `jpg,jpeg,png,webp,heic`, 10 MB).
  - VIDEO: upload URL `…/video/upload`, `allowed_formats=mp4,mov,webm`, `maxBytes` 104 857 600 (100 MB, Cloudinary's free-plan cap), same folder.
  - `UploadTicket` gains `kind`. The old `/uploads/product-image` route stays as an alias for IMAGE.
- `POST /api/admin/products/{id}/images {image: UploadedImage, alt, kind?}`: `kind` defaults to IMAGE.
  - A VIDEO is verified the same way. Its URL is `https://res.cloudinary.com/{cloud}/video/upload/q_auto/v{version}/{publicId}.mp4` and its `poster_url` is `…/video/upload/so_0,f_jpg,q_auto/v{version}/{publicId}.jpg`.
  - Caps: 12 media per product, at most 3 of them videos (409 `"a product can have up to 3 videos"`).
- Publishing still needs at least one IMAGE. Deleting the last IMAGE of an ACTIVE product is refused even if videos remain.
- `ImageView` and the storefront's product media gain `kind` and `posterUrl`. Product cards use the first IMAGE as the thumbnail. Product detail returns every item in sort order.
- The e2e Cloudinary stub accepts VIDEO tickets and answers format `mp4`.
- Multi-select needs no new endpoint: the console uploads each file with its own ticket and `POST` (Task 11, amended).

- [ ] **Step 1: Write failing tests** in `ProductImageApiTest`: `videoTicketHasVideoUrlAndLimits`, `addVideoStoresPosterAndKind`, `fourthVideoIs409`, `publishNeedsAnImageNotJustVideo`, `lastImageCantGoEvenWithVideos`, `productDetailListsMediaWithKind`.
- [ ] **Step 2:** Run `mvn -q test -Dtest='ProductImageApiTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run the same command, then the full `mvn -q test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(media): product videos alongside photos`.

---

### Task 9 — amended (hero banners)

Replaces Task 9's `HeroSlide` and `Hero` storefront rules; everything else in Task 9 stands.

- `HeroSlide(String mediaKind, String mediaUrl, String mobileMediaUrl, String posterUrl, String alt, String eyebrow, String headline, String headlineAccent, Cta primaryCta, Cta secondaryCta)`:
  - `mediaKind` is `IMAGE` | `VIDEO`; `mediaUrl` is required; `mobileMediaUrl` is optional (a portrait crop for phones)
  - `posterUrl` is required for VIDEO
  - `eyebrow`, `headline`, `headlineAccent` and both CTAs are optional, so a slide can be a photo with one button, like the reference site
  - **1–6 slides**
  - URL rules as in Task 9, extended to the account's `/video/upload/` path
- Site uploads (`POST uploads/site-image`) take `kind` like Task 15, folder `daze/site`.
- **Seed (V25):** one IMAGE slide, `/lifestyle/hero-1.webp`, its current alt, no eyebrow or headline, `primaryCta {label "shop now", href "/shop"}`. This drops "summer, but make it dazé" as asked.
- **Storefront `Hero`: a full-screen carousel.**
  - The slide fills the viewport (`100svh`).
  - With 2+ slides it advances every **7.5 s**, with left and right arrow buttons ("previous slide" / "next slide"), dot buttons ("show slide n") and swipe on touch.
  - It pauses while hovered or focused, and never auto-advances under `prefers-reduced-motion`.
  - Videos are `muted playsInline loop autoPlay` with the poster shown first. `mobileMediaUrl` is used below 640 px when set.
  - Text and buttons render only when set.
  - The transparent header over the hero belongs to the storefront plan; this task leaves the header as it is.
- Tests replace Task 9's Hero tests: `singleSlideIsStaticAndFullScreen`, `advancesEvery7500ms` (fake timers), `arrowsAndDotsSwitchSlides`, `reducedMotionDoesNotAdvance`, `videoSlideIsMutedInlineWithPoster`, `noHeadlineRendersNoHeading`. `HomeSettingsApiTest` adds `sevenSlidesIs400`, `videoNeedsPoster`.

### Task 11 — amended (media and collections screens)

- `ImageManager` becomes **`MediaManager`**:
  - "add photos or videos" opens one file picker with `multiple` (`accept="image/*,video/mp4,video/quicktime,video/webm"`)
  - each file gets its own ticket (IMAGE or VIDEO by MIME type) and uploads straight to Cloudinary, at most 3 at a time
  - each file has its own progress bar and its own error, so one failed file doesn't stop the rest
  - alt text is pre-filled `"{product name} — photo {n}"` / `"— video {n}"` and editable before saving
  - size limits come from the ticket and are checked in the browser first
  - videos show their poster with a play mark
  - reorder (drag + move buttons) and remove work the same for both kinds
- Collections screen: the create/edit dialog adds "mark as new", "discount %" (blank = none) with the live effect shown ("prices in this collection show 25% off MRP"), state (live / coming soon / hidden) and teaser; the list shows those as chips.
- Tests: `MediaManager.test.tsx`: `uploadsSeveralFilesInParallelWithProgress`, `oneFailureDoesNotStopOthers`, `videoUsesVideoTicket`, `oversizeRefusedBeforeUpload`; `CollectionDialog.test.tsx`: `discountShowsEffectLine`, `discountOutOfRangeShowsError`.
- Every edit form posts `expectedUpdatedAt` back **exactly as the server sent it** (the ISO string, never re-serialised through `Date`), or saves 409 every time.

## Not in this plan

- Storefront layout refresh (menu with categories dropdown, collections page, home page, product-card and full-screen galleries, signup country code and pincode autofill): the next plan.
- OTP sign-in (waiting on GoKwik) and the Blue Dart switch (waiting on API keys): their own plans.
- Conversion funnel card and manual "complete the look" pairings: Plan 5.
- GST tax invoices (the toggle stays locked off): after GST registration.
- Coupons, gift cards, reviews and wishlists: spec non-goals for v1.
- Strict CSP (it must allow `api.cloudinary.com` for console uploads and the `data:` QR image), dependency scanning, the Render memory check and deploy: Plan 6.
- Emailing customers from the console, and bulk actions (bulk label printing, CSV export): not asked for. The founder works one order at a time at launch volume.
- Per-product package presets: only if the client needs more than one mailer size (Plan 3's call stands).
