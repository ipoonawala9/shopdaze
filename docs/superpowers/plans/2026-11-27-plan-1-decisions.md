# Plan 1 — decisions log

Every deliberate deviation from the plan and every review finding, copied from the build ledger (one line each: what was decided — why — cost if wrong).

## Rulings

- Ruling: no repo existed; git init on main with docs-only commit, work on branch plan-1-foundation (no worktree) — repo was empty so isolation via branch is enough — cost if wrong: none, branch can be moved
- Task 2: Ruling: RateLimitFilter keys by client IP only (plan said keyFn); per-account/email limits are enforced in services via RateLimiter.consume — filters run before the session/principal is known — cost if wrong: small refactor
- Task 3: Ruling: users.email is text with unique + check(email = lower(email)) instead of citext — Hibernate schema validation rejects citext for String, and emails are already normalised in DTOs — cost if wrong: none functionally
- Task 3: Ruling: session principal name = user id (AuthenticatedUser), SessionInvalidator.invalidateAll(UUID) instead of (String email) — email changes on account deletion would orphan sessions — cost if wrong: none
- Task 3: Ruling: explicit DefaultCookieSerializer bean (DAZE_SESSION, HttpOnly, SameSite=Lax, Secure from daze.cookies.secure) — Boot 4 did not apply server.servlet.session.cookie.* to Spring Session (cookie came back as SESSION without HttpOnly); added sessionCookieIsHardened test — cost if wrong: none
- Task 4: Ruling: no AuthToken JPA entity/repository; TokenService uses JdbcClient (atomic update…returning) — the entity added nothing — cost if wrong: none
- Task 4: Ruling: EmailSender bean chosen in EmailConfig by daze.email.provider (log default, smtp) rather than two @Conditional components — clearer failure when smtp is set without spring.mail.host — cost if wrong: none
- Task 4: Ruling: per-email forgot-password limit (3/h) silently skips sending instead of 429 — a 429 would reveal the email exists — cost if wrong: none
- Task 5: Ruling: no JPA catalogue entities yet; reads use JdbcClient (CatalogRepository + ProductSearchRepository) — entities only earn their keep for admin writes in Plan 4 and Hibernate array mapping would have added validation risk now — cost if wrong: Plan 4 adds entities against the same schema
- Task 5: Ruling: facets are computed over the base filter (category/collection/q/onSale) ignoring all facet filters (sizes/colours/price), not "each ignoring only its own" — simpler query, effect only on facet breadth — cost if wrong: small query change
- Task 5: Ruling: suggest also matches prefix tsquery ('dr' -> 'dr:*') built from letters/digits only — trigram similarity alone misses 2-letter prefixes; safe because only [\p{L}\p{N}] tokens reach to_tsquery — cost if wrong: none
- Task 5: Ruling: search_vector uses an immutable SQL wrapper daze_join_tags() for array_to_string — Postgres requires immutable functions in generated columns — cost if wrong: none
- Task 6: Ruling: added GET /api/account/addresses/{id} (plan listed only list/create/update/delete) — the plan's own ownership test requires a single-address GET — cost if wrong: none
- Task 6: Ruling: fixed TextSanitizer from Task 3 — its regex didn't strip \p{Cf} (e.g. U+202E bidi override); now strips Cc+Cf except ZWJ/ZWNJ (needed by Devanagari and emoji); unicodeNamesRoundTrip covers both — cost if wrong: none
- Task 6: Ruling: malformed address id → 404 (same as someone else's id) — avoids distinguishing probes — cost if wrong: none
- Task 7: Ruling: Next 16 scaffold enables cacheComponents — no `runtime`/`dynamic` segment exports allowed, so the proxy route has none (route handlers are uncached by default); serverFetch uses 'use cache' + cacheLife('minutes') + cacheTag('catalog') instead of fetch revalidate — cost if wrong: none
- Task 7: Ruling: client IP header is configurable (CLIENT_IP_HEADER, default x-forwarded-for; cf-connecting-ip on Cloudflare) — the trustworthy header differs per platform and a fixed choice would be spoofable on one of them — cost if wrong: one env var
- Task 7: Ruling: @types/node bumped 20→22 and vitest installed with npm 11 — npm 10 arborist crashes on vitest 5's optional peer set; lockfile installs (npm ci) are unaffected — cost if wrong: CI may need npm 11
- Task 7: Ruling: added Allura (script) font for the signature name tag and Disha's sign-off — echoes the logo's "by Disha" script; used only in those two places — cost if wrong: one font removal
- Task 7: Ruling: consent read via useSyncExternalStore (useConsent) instead of setState-in-effect — React lint rule forbids the latter — cost if wrong: none
- Task 8: Ruling: one 1600px WebP per product photo (not -1600/-800 pairs) at /products/{slug}/{n}.webp — next/image generates responsive sizes itself; keeps public/ at 13 MB — cost if wrong: none
- Task 8: Ruling: V8 seed and docs/assets-mapping.md are generated from scripts/assets/mapping.json — single source of truth for the mapping; also seeds categories.image_url (tile images) — cost if wrong: none
- Task 8: Ruling: skipped img-9353/9355/9357 (sideways, low-light phone shots) — not shop quality; listed in assets-mapping.md for the developer to override — cost if wrong: re-run process with them added
- Task 9: Ruling: no generateStaticParams on [slug]/[category] routes; data components call connection() or read params/searchParams inside <Suspense> — Cache Components would otherwise call the API at build time, making builds depend on a running backend — cost if wrong: pages render per request (data still cached via 'use cache')
- Task 9: Ruling: active nav underline moved into NavLinks with its own Suspense — usePathname in the layout blocked prerendering under Cache Components — cost if wrong: none
- Task 9: Ruling: price filter uses three bands (under ₹1,000 / ₹1,000–₹1,200 / over ₹1,200) instead of a slider — six products at four price points; bands are easier on mobile — cost if wrong: small component swap
- Task 9: Ruling: collection page adds a café-menu price list (dotted leaders, struck MRP) — the collection is literally named "what's on the menu?"; structure encodes the theme — cost if wrong: remove one component
- Task 9: Ruling: dev servers run via Bash background, not preview_start — the preview tool lacked macOS permission to read ~/Desktop — cost if wrong: none
- Task 10: Ruling: cart persist uses skipHydration + rehydrate() in SiteChrome, a never-throwing storage wrapper and a merge() that validates each stored line — avoids server/client HTML mismatch on the badge and survives blocked/corrupt localStorage; added drops-malformed-lines test — cost if wrong: none
- Task 10: Ruling: added useBagDrawer (tiny UI store) so "add to bag" on the product page can open the drawer owned by SiteChrome — cost if wrong: none
- Task 11: Ruling: "change password" in settings sends the emailed reset link rather than an old/new password form — the plan said "uses the forgot flow"; it also signs out other devices — cost if wrong: add a change-password endpoint later
- Task 11: Ruling: email is read-only on the profile page — no change-email flow in Plan 1 scope (needs re-verification) — cost if wrong: small follow-up
- Task 11: Ruling: reset-password and verify-email pages set referrer "no-referrer" — the token is in the URL and must not leak to third parties — cost if wrong: none
- Task 12: Ruling: e2e runs its own API on port 18081 (profiles local,e2e) and a production build on 3001 instead of reusing dev servers — keeps dev sessions untouched and tests the real build; 8081 is used by another program on this Mac — cost if wrong: none
- Task 12: Ruling: e2e gives each test its own x-forwarded-for IP — per-IP signup limit (5/h) would otherwise fail repeat runs — cost if wrong: none
- Task 12: Ruling: fixed a real bug the e2e found — "log out" on /account raced the RequireAuth redirect and landed on /login; logout(redirectTo) now does a full page load — cost if wrong: none
- Task 12: Ruling: e2e locators count only :visible elements — Next 16 keeps the previous route mounted but hidden for instant back navigation — cost if wrong: none
- Final: Ruling: re-graded #7 (duplicate-signup race → 500 logging the email), #8 (session cookie not Secure by default) and #10 (deletion leaves newsletter email + live tokens) from Minor to Important — each breaks a spec promise (no PII in logs; protect customer data; privacy-policy deletion right) — cost if wrong: three small extra fixes
- Final: Ruling: declined-to-judge "per-IP limits vs Indian mobile CGNAT" — stands for now (plan values), flagged to revisit before the launch drop since many shoppers share carrier IPs — cost if wrong: legitimate shoppers briefly rate-limited during a sale
- Final: Ruling: declined-to-judge "signup 409 reveals registered emails" — stands (plan-specified; rate-limited; spec only requires non-enumeration on forgot-password) — cost if wrong: email enumeration at 5 tries/hour/IP
- Final: Ruling: declined-to-judge "CSRF token not rotated at login; XSRF cookie not Secure" — stands until Plan 6 hardening; session cookie is the real credential — cost if wrong: low
- Final: Ruling: declined-to-judge items "lockout DoS", "HSTS/CSP/JSON logs", "\p{Cf} strips flag tag chars", "forgot-password timing", facets/price bands/no generateStaticParams — stand as reasoned by the reviewer — cost if wrong: low

## Review fixes

- NUL bytes giving 500 in search/suggest/login/forgot/newsletter — hostileSearchInputNeverErrors (+ "\u0000" cases, and the test helper now sends a real URI so %00 actually reaches the server) and nulBytesInEmailNeverError RED→GREEN, suite 87/87
- unbounded concurrent Argon2 (OOM risk on 512 MB) — BoundedPasswordEncoder (2 permits, 5 s wait, then 503) — refusesWorkBeyondThePermitsInsteadOfQueueingForever RED→GREEN, suite 87/87
- breach check / hashing inside DB transactions (pool of 5) — signup, login, reset, delete now hash before a short TransactionTemplate write; lockout counter is one atomic SQL update (also fixes minor #5); login always hashes before rejecting locked/disabled accounts (also fixes minor #6) — slowWorkRunsOutsideTransactions, resetHashesOutsideTransactions RED→GREEN, suite 87/87
- duplicate-signup race → clean 409 without logging the email — insertLosingTheRaceIsAConflict RED→GREEN, suite 87/87
- session cookie Secure default (true; false only in application-local.yml) — sessionCookieIsHardened (+Secure) RED→GREEN, suite 87/87
- account deletion now removes auth tokens and newsletter subscription — deleteAnonymisesAndBlocksLogin RED→GREEN, suite 87/87
- missing branded error page and URL numbers the API rejects — error.tsx + global-error.tsx; parseFilters drops page > 10,000 and prices > ₹10 lakh — error page test + "drops numbers the API would reject" RED→GREEN, frontend 46/46, e2e 7/7

## Deferred minor findings

- client-IP header is only trustworthy on Vercel (x-forwarded-for) or Cloudflare (cf-connecting-ip); x-real-ip fallback is spoofable elsewhere — document per host in Plan 6
- ProxySecretFilter health/webhook exemption matches raw getRequestURI(); safe today only because StrictHttpFirewall rejects ../ — switch to normalised servlet path
- rate limits key full IPv6 addresses; key IPv6 by /64

## Task completion

- Task 1: complete (commits a15678f..d17b63c, tests: bash -c 'cd backend && mvn -q test' → 2026-11-27T16:47:59.459+05:30  INFO 62002 --- [daze-api] [omcat-handler-0] o.s.web.servlet.DispatcherServlet        : Completed initialization in 1 ms)
- Task 2: complete (commits d17b63c..fbad25d, tests: bash -c 'cd backend && mvn -q test > /dev/null 2>&1 && echo ALL-BACKEND-TESTS-PASS' → ALL-BACKEND-TESTS-PASS)
- Task 3: complete (commits fbad25d..7938034, tests: bash -c 'cd backend && mvn -q test > /dev/null 2>&1 && echo ALL-BACKEND-TESTS-PASS' → ALL-BACKEND-TESTS-PASS)
- Task 4: complete (commits 7938034..1732446, tests: bash -c 'cd backend && mvn -q test > /dev/null 2>&1 && echo ALL-BACKEND-TESTS-PASS' → ALL-BACKEND-TESTS-PASS)
- Task 5: complete (commits 1732446..3f71aca, tests: bash -c 'cd backend && mvn -q test > /dev/null 2>&1 && echo ALL-BACKEND-TESTS-PASS' → ALL-BACKEND-TESTS-PASS)
- Task 6: complete (commits 3f71aca..39be7dc, tests: bash -c 'cd backend && mvn -q verify > /dev/null 2>&1 && echo BACKEND-VERIFY-PASS' → BACKEND-VERIFY-PASS)
- Task 7: complete (commits 39be7dc..8855429, tests: bash -c 'cd frontend && npx vitest run > /dev/null 2>&1 && npm run lint > /dev/null 2>&1 && echo FRONTEND-TESTS-LINT-PASS' → FRONTEND-TESTS-LINT-PASS)
- Task 8: complete (commits 8855429..fba48c4, tests: bash -c 'cd backend && mvn -q test > /dev/null 2>&1 && echo ALL-BACKEND-TESTS-PASS' → ALL-BACKEND-TESTS-PASS)
- Task 9: complete (commits fba48c4..bcedf76, tests: bash -c 'cd frontend && npx vitest run > /dev/null 2>&1 && npm run lint > /dev/null 2>&1 && echo FRONTEND-TESTS-LINT-PASS' → FRONTEND-TESTS-LINT-PASS)
- Task 10: complete (commits bcedf76..81837cb, tests: bash -c 'cd frontend && npx vitest run > /dev/null 2>&1 && npm run lint > /dev/null 2>&1 && echo FRONTEND-TESTS-LINT-PASS' → FRONTEND-TESTS-LINT-PASS)
- Task 11: complete (commits 81837cb..b228095, tests: bash -c 'cd frontend && npx vitest run > /dev/null 2>&1 && npm run lint > /dev/null 2>&1 && echo FRONTEND-TESTS-LINT-PASS' → FRONTEND-TESTS-LINT-PASS)
- Task 12: complete (commits b228095..357a1ea, tests: bash -c 'cd frontend && npx playwright test > /dev/null 2>&1 && echo E2E-7-PASS' → E2E-7-PASS)
