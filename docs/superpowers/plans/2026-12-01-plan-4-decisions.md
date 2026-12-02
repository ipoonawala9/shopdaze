# Plan 4 decisions log

Rulings made while building the admin dashboard, in order, then what was deliberately left. Recorded from the build ledger.

## Rulings

- Ruling: work on branch plan-4-admin in the main checkout, not a worktree — same as Plans 2–3, which the developer merged that way — cost if wrong: none (branch isolates the work).
- Pre-flight Ruling P1: T5 creates `media/ImageUrls.allowed(String url, String cloudName)` (local `^/[A-Za-z0-9/_.-]+$` or `https://res.cloudinary.com/{cloudName}/image/upload/` prefix; blank cloud name → local only) reading cloud name from `daze.cloudinary.cloud-name` (blank default); T6 binds it through CloudinaryProperties; T9 reuses ImageUrls for home/categories — spec silent, plan's T9 rule applied earlier — cost if wrong: small refactor.
- Ruling: carry Task 1 minors 1–3 (Locale.ROOT in Totp, redact AdminProperties.toString) into Task 3's dispatch as a small first commit, since Task 3 is the first consumer — cheap hardening on the sign-in path — cost if wrong: one extra commit
- Task 2: Ruling: the plan's redaction rule (drop keys containing "code") would strip hsnCode from product audits and postal codes — narrow it to keys containing password|secret|token|totp|hash, keys equal to "code", and keys containing "recoverycode"; applied as a fix round on Task 2 — plan defect, spec only requires no passwords/secrets/tokens/TOTP/hashes — cost if wrong: a future secret field named *Code would need adding to the list
- Task 3: Ruling: concerns 1–4 accepted (RateLimiter refills on the injected Clock; one alert per recovery-code sign-in; >8 h session silently dropped on /api/admin/auth/** so re-login works; /api/auth/me doesn't exist, test uses /api/account/me) — reasonable readings of the brief — cost if wrong: low
- Task 3: Ruling: an admin can reset their password through the customer forgot-password email; sign-in still needs TOTP, so the second factor holds — spec §8 requires TOTP for every admin login, not a separate reset flow — cost if wrong: mailbox compromise alone still can't sign in
- Task 4: Ruling: concerns accepted — pending enrolment secret is AES-GCM sealed in the (JDBC) session row, never in users until the code verifies (the plan's "not the database" meant the account row); step-up takes password or TOTP, not recovery codes; wrong ENROL passwords and the 5th wrong step-up count toward lockout; revoking an already-disabled admin is a 204 no-op that still ends sessions; serial-suite reliance noted — cost if wrong: low
- Task 5: Ruling: stock may be set below held units (held is shown; take() and claim logic already compute free stock) — the brief bounds stock 0–9999 only — cost if wrong: a checkout hold could outlast the stock and its payment be auto-refunded by Plan 2's sold-out path
- Task 5: Ruling: revalidateTag("catalog", { expire: 0 }) — Next 16 updateTag only works in Server Actions — cost if wrong: none
- Task 6: Ruling: signer written before its test (no RED for CloudinarySignerTest) — the test pins Cloudinary's documented vector, so it still proves the signer — cost if wrong: none
- Ruling (developer decisions): collection discount = real % off MRP, largest wins, LIVE collections only; OTP sign-in deferred pending GoKwik; Blue Dart swap is its own plan; storefront layout is Plan 4b after Plan 4 — cost if wrong: reorder only
- Ruling: migrations renumbered to follow execution order — Task 14 V22, Task 15 V23, Task 7 V24 (was V20), Task 9 V25 (was V21) — so a database that ran part of the branch never meets an out-of-order version — cost if wrong: none
- Task 14: Ruling: discounted price floors at ₹1 (greatest(100, …)) — reviewer showed MRP < ₹10 at high discounts gives ₹0 lines; a give-away is never intended — cost if wrong: none (prices ≥ ₹1 already required on products)
- Task 15: Ruling: no up-front RED run; a targeted revert (cap 3→99) showed fourthVideoIs409 failing, then restored — acceptable evidence; the storefront Gallery filters videos out until Plan 4b renders them — cost if wrong: none
- Task 7: Ruling: concerns accepted — refunds.restock column (so a later settle can restock) and a partial unique index (one PENDING manual refund per payment) are sound additions; partial+restock gets its own 409; Razorpay outcome recorded in refunds rows, not audit; customerName = ship-to name; full refund leaves an unpicked shipment for the admin to mark cancelled; sold_count not reduced on refund — cost if wrong: low (bestseller sort slightly inflated by refunds)
- Task 7: Ruling (plan-mandated Important): NEEDS_ATTENTION orders have no orders.razorpay_payment_id → fall back to the single captured/authorised payment row; >1 → 409 to use the Razorpay dashboard; restock refused for NEEDS_ATTENTION — captured money must have a refund path — cost if wrong: low
- Task 7: Ruling: also fix in the same round — audit label downloads (LABEL_DOWNLOADED, PDF carries the address) and turn a late Razorpay success after a FAILED settle into SUCCEEDED + completion (prevents an over-refund)
- Task 8: Ruling: implementation written before tests (no clean RED) — accepted with the reviewer asked to check each test fails without its rule; exchange audit via in-transaction Consumer overloads on ExchangeAdminService instead of a wrapping TransactionTemplate (same atomicity, emails still after commit) — cost if wrong: weaker test evidence
- Task 9: Ruling: extras accepted (GET /api/admin/categories for ids; posterUrl in the upload-verify response); fourSlidesIs400 → fourSlidesIsFine per the amendment; announcement/footer stream in with sized fallbacks; hero not checked in a browser (checked at Task 13 e2e / Plan 4b) — cost if wrong: low
- Task 10: Ruling: extras accepted (AdminUi, AuthCard, EnrolScreen, LoginForm/VerifyForm, proxy.test.ts, overview placeholder with an absolute title); useAdminFetch() hook over createAdminFetch(deps). The 8080 dev API runs main (Plan 3) code, so admin routes 403 there — expected. A test admin t10-founder-…@example.com was left in the local dev DB — tell the developer.
- Task 11: Ruling: XMLHttpRequest for uploads (per-file progress needs it; still a plain credential-less form post); 'add all' in parallel (server enforces caps); 'all' tab follows the API default with a checkbox for unpaid/expired — cost if wrong: none
- Task 12: Ruling: "pending refunds" card needs a real filtered list (plan: "each linked to its filtered list") — add an orders-list filter for orders with a PENDING refund, link the card to it — cost if wrong: one extra query param
- Task 12: Ruling: home, shipping and business settings saves must detect a clash (plan Review Focus 3: "never a silent overwrite") — add expectedUpdatedAt (site_settings.updated_at) with the same 409 pattern as pages; categories stay last-save-wins (no updated_at, low stakes) — cost if wrong: one extra field
- Final: Ruling: coming-soon/hidden collections fix the console copy only (products keep their own status; leave drafts until launch) — enforcing it is a product decision for the developer — cost if wrong: products in a coming-soon collection are buyable if published
- Final: Ruling: markReceived allowed only while the original order is PAID; partial refunds with an open exchange stay allowed — stops refund + free replacement — cost if wrong: an exchange after a full refund must be handled outside the console
- Final: Ruling: settle accepts AUTO refunds (reverses the plan's manual-only rule) — captured money must have a refund path (Task 7 ruling) — cost if wrong: low, step-up still guards it
- Final: Ruling: hero pause on touch included in the wave (reviewer graded Minor) — phones are most of the traffic and it's one line — cost if wrong: none
- Final: Ruling: "declined to judge" items stand as the reviewer reasoned (step-up list as in the plan; funnel/pairings/status changes; robots.txt; lockout; sold_count; Delhivery-side cancel; CSP/memory → Plan 6; HEIC via f_auto → go-live check; next/image host breadth pre-existing; console visuals unreviewed) — cost if wrong: low

## Deferred minors and carried notes

- Pre-flight note: e2e signs in by password once per run (enrolment signs in without /login), so the 5/15 min per-IP admin-login limit allows 5 local reruns per 15 min — acceptable.
- Task 1 minor: Totp.code String.format without Locale.ROOT (non-ASCII digits under e.g. ar locale); base32Decode toUpperCase without Locale.ROOT; AdminProperties.toString exposes totpKey; SecretBox null aad → NPE; path stripped of whitespace; tamper test only flips tag byte.
- Ruling: carry Task 1 minors 1–3 (Locale.ROOT in Totp, redact AdminProperties.toString) into Task 3's dispatch as a small first commit, since Task 3 is the first consumer — cheap hardening on the sign-in path — cost if wrong: one extra commit
- Task 3: minor (deferred): verify-failure counter is a non-atomic session read-increment-write (bounded by the per-IP verify limit; brief specified the session counter)
- Task 3: minor (deferred): device-check failure after startVerified gives a 500 with a live verified session
- Task 3: minor (deferred): admin vs non-admin email distinguishable by a few ms on wrong password; lazy dummy hash
- Task 3: minor (deferred): AdminProperties.toString still prints path and ipAllowlist
- Task 3: minor (deferred): proxy-secret 403 / allowlist 404 / AdminSessionFilter 401 lack admin headers (rule at final review)
- Task 3: minor (deferred): no integration test proving the allowlist filter is wired to /api/admin routes
- Task 4: minor (deferred): HEAD requests bypass GET-only rate-limit rules (RateLimitFilter matches method exactly)
- Task 4: minor (deferred): EnrolmentService.finish maps every DataIntegrityViolationException to 409 EMAIL_TAKEN — narrow to the users email constraint
- Task 4: minor (deferred): secretNeverStoredBeforeCodeVerified lacks a positive control
- Task 4: minor (deferred): no tests for invite revoked mid-flow, target revoked mid-ENROL, mutual-revoke race
- Task 4: minor (deferred): step-up failure counter non-atomic (bounded by per-IP limit); exactly 5:00 treated as expired
- Task 5: note: subagent commit trailers name the subagent's own model (Sonnet 5.5) — accurate attribution, left as is
- Task 5: minor (deferred): slugs like t-shirt/tshirt collide on SKU → misleading "link already used" 409
- Task 5: minor (deferred): StockChange.expected is primitive int (omitted → 0)
- Task 5: minor (deferred): no tests for revalidator-empty-on-failure, duplicate-key race, HttpStorefrontRevalidator unit, concurrent stock CAS
- Task 5: carry to Task 11/12: the console must send expectedUpdatedAt back as the exact ISO string from the view (server truncates to micros; a JS Date round-trip loses precision → 409 every save)
- Task 6: carry to Task 8: ExchangeAdminService views return photoUrls = [] — the admin exchange queue must load photos from exchange_requests.photos
- Task 6: carry to docs (Task 13): check Cloudinary's signing scheme against their docs before go-live
- Task 6: minor (deferred): one Cloudinary upload attached to two products → deleting from one destroys the other's photo (check global use before destroy)
- Task 6: minor (deferred): duplicate photos in one exchange request stored twice; ops-email photo order not guaranteed (no WITH ORDINALITY); object URLs not revoked on close; E2eCloudinaryController untested; 50 ms sleep in a dialog test
- Task 6: go-live check: Cloudinary account uses SHA-1 API signatures and fixed (not dynamic) folders so the signed folder prefixes public_id
- Task 14: minor (deferred): quote→place price change isn't caught on a first placement (charged amount is always the shown Razorpay amount); consider optional expectedTotalPaise on PlaceOrderRequest
- Task 14: minor (deferred): pre-existing READ COMMITTED gap between fingerprint, subtotal select and line insert in CheckoutService — set subtotal from sum(line_total) or use REPEATABLE READ
- Task 14: carry to Task 11/Plan 4b: CollectionForm.isNew is a required boolean (console must send it); frontend Collection type lacks isNew/discountPercent/state/teaser
- Task 15: minor (deferred): client-supplied `format`/kind not covered by Cloudinary's response signature — an image can be registered as VIDEO (broken URL, orphaned destroy); harden with per-kind sub-folders or resource_type
- Task 15: minor (deferred): e2e stub doesn't prove the video endpoint; no tests that a first-sorted video is skipped in cart/checkout/suggestions/admin list; no HttpCloudinaryClient video-destroy test; "that photo…" messages
- Task 7: minor (deferred): a late duplicate payment on a manually REFUNDED order is recorded but never auto-refunded (Plan 2 REFUNDED branch only retries AUTO rows)
- Task 7: minor (deferred): no idempotency key on refund submits (console must disable the button in flight); "between ₹1 and ₹0" message when nothing is refundable
- Task 7: minor (deferred): late success after a FAILED settle can over-commit if a second refund was created meanwhile (Razorpay would reject the second)
- Task 8: minor (deferred): no test that an audit failure rolls back an exchange action; disable invalidates sessions after commit; orderCount vs spentPaise scopes differ; no '%' search assertion; photo-order and 7-day boundary weakly tested; OverviewApiTest.setUp deletes all orders (relies on serial tests)
- Task 9: minor (deferred, RE-GRADE AT FINAL — likely Important by effect): hero hover-pause sticks on phones after a tap (onMouseEnter from touch), so auto-advance stops for mobile shoppers — use pointer events with pointerType === "mouse"
- Task 9: minor (deferred): href rule accepts "/..//evil", "/%2F%2Fevil", "/%5Cevil" (same-origin but broken links); reduced-motion users get autoplay before hydration; dot hit targets ~14×24 px; hero streams behind connection() (LCP preload lost; getSiteChrome x3); disabled announcement layout shift; VIDEO slide can point at an image URL; verify with no image → 500
- Task 9: carry to Task 10: run `npm run build` (Task 9's layout/connection()/"use cache" changes weren't build-checked)
- Task 10: minor (deferred): root error.tsx renders shop errors without the shop chrome — add (shop)/error.tsx (Plan 4b); npm audit cross-spawn via eslint (dev-only, pre-existing)
- Task 10: minor (deferred): no e2e assertion of the hidden 404 (Task 13 owns it); step-up dialog cancel while busy; 401 inside step-up dialog shows inline instead of redirecting; AdminField focus is border-only; RequireAdmin duplicates the /me fetch
- Task 10: minor (deferred): matcher doesn't cover /admin-console.rsc on the bare root (gate still 404s, maybe with 200 status) — add "/admin-console(\\..*)?"
- Task 11: minor (deferred): parallel "add all" can briefly show a stale media list; parseInt accepts "300abc" (weight, rank, sortOrder); rupeesToPaise strips all commas; untested: publish 409, NotesPanel, PickupDialog, orders-tab query strings, collection delete 409
- Task 12: note: builder reports an rm of its own scratchpad credential files was stopped by a safety check and re-run with literal paths; only its own test files by its account; told the developer
- Task 12: minor (deferred): StrictMode double CUSTOMER_VIEWED in dev; categories last-save-wins; HOME_UPDATED diff shows slides as one blob; no tests for InviteDialog/CategoryImages/AuditTable/?tab=/AdminList actions; audit filter lists hard-coded
- Task 12: minor (deferred): stale-save 409s tested sequentially only; direct SQL edits to site_settings don't bump updated_at
- Final: Ruling: "declined to judge" items stand as the reviewer reasoned (step-up list as in the plan; funnel/pairings/status changes; robots.txt; lockout; sold_count; Delhivery-side cancel; CSP/memory → Plan 6; HEIC via f_auto → go-live check; next/image host breadth pre-existing; console visuals unreviewed) — cost if wrong: low

## Fixed by the final review's fix wave (so no longer open above)

- Task 6: shared upload — a photo stays in Cloudinary while a past order or another product still shows it.
- Task 7: late duplicate payment on a refunded order is refunded; refunds lock after any 5xx answer.
- Task 9: hero pause sticks on phones (pointer events, mouse only).
- Task 10: `(shop)/error.tsx` restores the shop frame on errors.
- Task 14: the pay button never opens Razorpay for a total the shopper hasn't seen.

## Known and left after the fix wave

- Creating a shipment on an order that already has one answers 409 while a manual refund is pending (the console shows no button then).
- "refund pending — don't ship" also appears on shipped orders with a pending goodwill refund.
- After a refund is settled FAILED and Razorpay then confirms it, restock is skipped if a shipment existed (logged).
- A full refund after an exchange is RECEIVED is still allowed.
- Checkout could store a photo URL in the instant it is deleted.
- Not checked in a browser: the overview with real figures, customer detail with orders, the audit pager, removing or resetting another admin, the pending-refunds tab and stale-save notices, the shop error page, the console's look overall.
