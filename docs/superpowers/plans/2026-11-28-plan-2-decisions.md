# Plan 2 — decisions log

Every deliberate deviation from the plan and every review finding, copied from the build ledger (what was decided — why — cost if wrong).

## Rulings

- Ruling: work on branch plan-2-checkout from main — same pattern as Plan 1 — cost if wrong: none
- Task 2: Ruling: availability is an SQL fragment (inventory/Availability.of) bound to the app Clock (:now), not a DB view using now() — the plan's later tests advance the app clock to lapse holds, which a DB-clock view would ignore — cost if wrong: none
- Task 2: Ruling: CatalogTestSupport resets inventory before AND after each test (Fixtures.resetInventory also deletes reservations) — later checkout tests leave holds that would leak into catalogue assertions — cost if wrong: none
- Task 3: Ruling: cart_items gets a position column — keeps bag order stable across syncs; added soldOutFlagged and emptyAndClear tests — cost if wrong: none
- Task 3: Ruling: added signedIn()/verified() helpers to ApiTestSupport for checkout-era tests — cost if wrong: none
- Task 4: Ruling: ApiException gained an optional properties map (used by CartProblemException to return the bag in the 409) — keeps common free of checkout types — cost if wrong: none
- Task 4: Ruling: an idempotency key whose order is CANCELLED/EXPIRED answers 410; the browser then starts a new attempt with a fresh key — the unique (user, key) constraint forbids reusing it for a new order — cost if wrong: one extra click after a payment-provider outage
- Task 4: Ruling: added GoneException (410) and AccountService.normalise(AddressRequest) (shared validation for one-off checkout addresses); order subtotal is recomputed inside the insert transaction from the server cart — cost if wrong: none
- Task 5: Ruling: scheduling is behind daze.scheduling.enabled (off in tests; tests call OrderExpiryJob.run() directly); run() returns RAN/SKIPPED, which the idle test asserts instead of spying on JdbcClient — a timer firing mid-test would make clock-based tests flaky — cost if wrong: none
- Task 5: Ruling: fixed a real API bug — Jackson 3 rejects JSON that omits primitive fields, so a checkout without "saveAddress" or an address without "isDefault" got "Failed to read request"; both are now optional Booleans (null = false); regression test isDefaultIsOptional — cost if wrong: none
- Task 5: Ruling: TestClient now does real CSRF (GET /api/csrf, echo X-XSRF-TOKEN) instead of spring-security-test's csrf(), which swaps the token store in the shared filter chain and leaked into later tests (order-dependent failure of csrfEndpointIssuesCookie) — test-only; production CSRF unchanged and now exercised end to end — cost if wrong: none
- Task 6: Ruling: webhook dedupe stores the event id first and sets processed_at only after success; an unprocessed duplicate is reprocessed (confirm is idempotent) — inserting-then-failing would otherwise drop an event forever — cost if wrong: none
- Task 6: Ruling: payment rows only move forward (FAILED < AUTHORIZED < CAPTURED < REFUNDED) — the plan's upsert let a late browser callback downgrade a webhook-captured payment; caught by paidExactlyOnceWhicheverArrivesFirst — cost if wrong: none
- Task 6: Ruling: a duplicate (second) payment for a paid order is refunded without emailing the customer and logged at WARN — rare; Plan 4 admin surfaces refunds — cost if wrong: customer sees a refund without an explanation email
- Task 6: Ruling: LoggingEmailSender gained count(to, subjectFragment) so tests can assert "exactly one confirmation email" — cost if wrong: none
- Task 7: Ruling: OrderDetail gained paymentReference (the Razorpay payment id) — the receipt needs it and the plan's record lacked it; visible only to the order's owner — cost if wrong: none
- Task 8: Ruling: new addresses entered at checkout are saved to the address book via the existing AddressForm (no "don't save" checkbox) — reuses the tested form and keeps checkout on addressId; the API still accepts one-off unsaved addresses — cost if wrong: add the checkbox and inline fields later
- Task 8: Ruling: PayButton stays locked after a successful payment (until navigation) — a double click could otherwise start a second checkout attempt once the first finished; caught by the double-click test — cost if wrong: none
- Task 8: Ruling: extracted the paper tag into components/brand/PaperTag (used by the hero NameTag and the checkout preview; Task 9's order page reuses it) — done in Task 8 rather than 9 because the preview needed it first — cost if wrong: none
- Task 8: Ruling: ApiError carries the full problem body (needed for the 409's cart); summary component named SummaryPanel to avoid clashing with the OrderSummary type — cost if wrong: none
- Task 9: Ruling: added E2eRazorpayClient (@Profile e2e, @Primary) and e2e-only test keys in application-e2e.yml — without them the e2e backend would call real Razorpay with blank keys and checkout would 503; profile test asserts it's absent elsewhere — cost if wrong: none
- Task 9: Ruling: order page reads params/searchParams in an async server child inside <Suspense>, then renders the client OrderPage — Cache Components rule from Plan 1 — cost if wrong: none
- Task 9: Ruling: e2e is one happy-path checkout; sold-out/race cases stay in backend tests — keeps e2e repeatable on one database — cost if wrong: none
- Task 9: Ruling: order numbers keep their capitals inside lowercase headings (normal-case span) — customers quote them to support — found in the manual browser check — cost if wrong: none
- Final: Ruling: re-graded 5 minors to Important — draft products leaking through the cart (unreleased drop details), refunded orders getting a normal receipt (looks like proof of payment), a late webhook wiping a refilled bag, retries consuming the checkout rate limit (shoppers locked out during provider blips), huge quantities overflowing to a 500 (stack-trace log flooding, same grade as Plan 1's NUL fix) — each affects a real shopper and was cheap — cost if wrong: five small extra fixes
- Final: fixed cart changing between checks and order insert — cart row locked FOR UPDATE in the insert transaction, readiness and fingerprint re-checked inside it (fee stays valid because the fingerprint includes prices and quantities); a new attempt releases the shopper's own earlier holds, and the bag view ignores the shopper's own holds — newOrderReleasesTheShoppersOwnEarlierHold RED→GREEN; Ruling: no deterministic race test for the lock itself (would need a test seam in production code) — covered by the in-transaction fingerprint check — cost if wrong: a rare race could still 409 and ask the shopper to retry
- Final: Ruling: updated refundFailureLeavesNeedsAttention's expectation from "no refund row" to "PENDING refund row" — the old expectation encoded the bug being fixed — cost if wrong: none
- Final: Ruling: declined-to-judge items (Delhivery rates, admin views, auto-capture setting, no email for duplicate-payment refund, 15-min hold vs spec 30, pessimistic vs optimistic locks, verified email before paying, orphan Razorpay orders, GST/CSP/deploy) stand as reasoned by the reviewer; auto-capture goes in the go-live checklist — cost if wrong: low

## Review fixes

- stale idempotency key charging an outdated order (plan defect) — orders store a checkout fingerprint; same key + different contents cancels the old order (409 CHECKOUT_CHANGED) and the client retries with a fresh key; client keys are tied to a payload+bag fingerprint — sameKeyDifferentBodyCancelsOldOrderAndAsksToRetry, bagChangedAfterClosingPaymentGetsANewOrder, PayButton "starts a fresh attempt…" and "retries once…" RED→GREEN, backend 174/174, frontend 60/60
- paid order reported as "expired" (double-charge path) — 409 ALREADY_PAID with orderNumber for PAID/REFUNDED/NEEDS_ATTENTION on place and session; client goes to the order — paidOrderWithSameKeyIsReportedAsPaidNotExpired, PayButton "sends the shopper to their order…" RED→GREEN
- failed auto-refunds never retried — refund recorded PENDING inside the deciding transaction (unique per payment); webhook answers 500 while pending so Razorpay redelivers; redeliveries retry; duplicate-payment refunds happen once (also fixes that minor) — failedRefundIsRetriedByTheNextWebhookDelivery, duplicatePaymentIsRefundedExactlyOnce RED→GREEN
- cart changing between checks and order insert — cart row locked FOR UPDATE in the insert transaction, readiness and fingerprint re-checked inside it (fee stays valid because the fingerprint includes prices and quantities); a new attempt releases the shopper's own earlier holds, and the bag view ignores the shopper's own holds — newOrderReleasesTheShoppersOwnEarlierHold RED→GREEN; Ruling: no deterministic race test for the lock itself (would need a test seam in production code) — covered by the in-transaction fingerprint check — cost if wrong: a rare race could still 409 and ask the shopper to retry
- promoted minors — drafts excluded from cart resolution (draftProductsCannotBeAddedOrSeen), receipts only for PAID (refundedOrderHasNoReceipt), payment removes only ordered items from the bag (paymentOnlyRemovesTheOrderedItemsFromTheBag), rate limit applied after the idempotent lookup (retriesWithTheSameKeyDontUseUpTheRateLimit), quantities clamped while merging (hugeQuantitiesAreCappedNotOverflowed) — all RED→GREEN; added concurrentDoubleSubmitWithSameKeyMakesOneOrder (passed first: the DuplicateKey path already handled it; kept as a guard)

## Deferred minor findings

- when the browser callback pays first, a later webhook with a different amount returns ALREADY_PAID without a warning (Razorpay enforces the order amount, so unlikely) — log/flag mismatches in the PAID branch
- raw webhook payload isn't stored on payments (spec §5) — useful for investigating NEEDS_ATTENTION
- payment.captured for an unknown Razorpay order logs WARN; should be ERROR (money captured with no order)
- webhook_events grows without bound — add a retention job in Plan 6

## Task completion

- Task 1: complete (commits d190ad1..5ed2ba6, tests: bash -c 'cd backend && mvn -q test > /dev/null 2>&1 && echo ALL-BACKEND-TESTS-PASS' → ALL-BACKEND-TESTS-PASS)
- Task 2: complete (commits 5ed2ba6..e06f8d5, tests: bash -c 'cd backend && mvn -q test > /dev/null 2>&1 && echo ALL-BACKEND-TESTS-PASS' → ALL-BACKEND-TESTS-PASS)
- Task 3: complete (commits e06f8d5..1ecc970, tests: bash -c 'cd backend && mvn -q test > /dev/null 2>&1 && echo ALL-BACKEND-TESTS-PASS' → ALL-BACKEND-TESTS-PASS)
- Task 4: complete (commits 1ecc970..28ac290, tests: bash -c 'cd backend && mvn -q test > /dev/null 2>&1 && echo ALL-BACKEND-TESTS-PASS' → ALL-BACKEND-TESTS-PASS)
- Task 5: complete (commits 28ac290..ba85316, tests: bash -c 'cd backend && mvn -q test > /dev/null 2>&1 && echo ALL-BACKEND-TESTS-PASS' → ALL-BACKEND-TESTS-PASS)
- Task 6: complete (commits ba85316..fdabd8d, tests: bash -c 'cd backend && mvn -q test > /dev/null 2>&1 && echo ALL-BACKEND-TESTS-PASS' → ALL-BACKEND-TESTS-PASS)
- Task 7: complete (commits fdabd8d..e67e730, tests: bash -c 'cd backend && mvn -q verify > /dev/null 2>&1 && echo BACKEND-VERIFY-PASS' → BACKEND-VERIFY-PASS)
- Task 8: complete (commits e67e730..00f9a6e, tests: bash -c 'cd frontend && npx vitest run > /dev/null 2>&1 && npm run lint > /dev/null 2>&1 && echo FRONTEND-TESTS-LINT-PASS' → FRONTEND-TESTS-LINT-PASS)
- Task 9: complete (commits 00f9a6e..421292a, tests: bash -c 'cd frontend && npx vitest run > /dev/null 2>&1 && npx playwright test > /dev/null 2>&1 && echo FRONTEND-UNIT-AND-E2E-PASS' → FRONTEND-UNIT-AND-E2E-PASS)

## After merge

- Post-merge verification on main found a real deadlock: checkout inserts order lines (FK → variant, KEY SHARE) before the stock hold took FOR UPDATE on the same variant, so two shoppers racing for one size could deadlock and one got a 500. The stock lock is now FOR NO KEY UPDATE, which still serialises stock writers but doesn't wait on FK key-share locks. `CheckoutApiTest.lastUnitGoesToOneShopper` failed 5/5 run alone, passes 8/8 after; suite 174/174.
- The same test's follow-up assumed shopper B lost the race; when B won, B's retry correctly replaced their own pending order and succeeded. It now checks whichever shopper lost.
