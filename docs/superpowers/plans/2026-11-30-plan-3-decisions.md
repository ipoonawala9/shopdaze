# Plan 3 decisions log

Rulings made while building Plan 3 (shipping & exchanges), in order, each with what it costs if wrong.

## Rulings

-   Ruling: T4 always passes the deadline (every order is SALE until T6); T6 makes it null for EXCHANGE orders and adds the test — cost if wrong: none, ordering only.
- Task 4: Ruling: LoggingEmailSender gained a sentInTransaction() counter (main code, log provider only) so emailSentOutsideTransaction can assert on the real sender — cost if wrong: none (a dev/test-only provider)
- Task 5: Ruling: added shipment/TrackingQuery (shared reader for an order's visible shipment) used by both OrderQueryService and the public TrackingController; plus test untrackedOrderHasNullTracking — cost if wrong: none
- Task 6: Ruling: the exchange rate limit (5/hour/customer) is consumed right after the ownership check, before validation, instead of last — so a customer can't use invalid attempts to probe or to spam; every attempt on their own order counts — cost if wrong: a customer who fumbles the form 5 times waits an hour (they can still email the shop)
- Task 6: Ruling: ExchangeView lives in com.daze.exchange (not exchange/dto) since admin services return it too; OrderDetail.kind appended last rather than in the middle to keep constructor churn small — cost if wrong: none
- Task 6: Ruling: ItemExchange.qty is Integer (null with no request); after a REJECTED/CANCELLED request the line is eligible again within the window (the unique index allows it) — cost if wrong: a customer could re-ask after a rejection; the shop can reject again
- Task 7: Ruling: CheckoutFlow also falls back to standard when a quote no longer offers the chosen method (Delhivery may not offer express to a pincode, which Task 2 introduced) — otherwise the shopper would be stuck with no quote — cost if wrong: none
- Task 7: Ruling: the saved pincode is read with useSyncExternalStore (server snapshot "") instead of a lazy useState initialiser, to avoid a hydration mismatch and the set-state-in-effect lint rule — cost if wrong: none
- Task 8: Ruling: added lib/format formatDateTime (IST, "3 dec, 6:40 pm") with its own test; the 'track your order' link goes in the footer help column only (plan's choice) — cost if wrong: none
- Task 9: Ruling: OrderDetailView shows a short note on EXCHANGE (replacement) orders ('this is your size exchange…'), not in the plan, so a ₹0 order doesn't look like a mistake; the dialog's reason label is "what's not right about the fit?" — cost if wrong: copy only
- Task 10: Ruling: there is no root README yet (Plan 6 writes it), so the Delhivery setup and go-live list live in docs/delhivery-setup.md, linked from the roadmap — cost if wrong: Plan 6 merges it
- Task 10: Ruling: e2e test routes are called with page.request plus the browser's XSRF token (helper testPost), not by exempting /api/test/** from CSRF — cost if wrong: none
- Task 10: Ruling: the checkout spec's getByLabel("pincode") became exact, since the product page's "check delivery to your pincode" box stays mounted (hidden) behind checkout — cost if wrong: none
- Task 10: Ruling: found that repeated e2e runs sell out Avocado Set M in the shared local database (latent since Plan 2, doubled by the new spec). Added E2eStockReset (@Profile e2e ApplicationRunner) that restores stock to 10 and drops open holds when the e2e API boots, before the storefront build can prerender stock. Verified by two back-to-back full e2e runs (9/9 each) — cost if wrong: none outside e2e; a dev API started with the e2e profile also resets local stock
- Final: Ruling: webhook token in the URL path (possible Render request logs) — stands per plan deviation 5; the token is rotatable and the webhook only triggers a verified re-fetch — cost if wrong: someone who reads the logs can trigger re-fetches, nothing more
- Final: Ruling: undeliverable pincodes pass (and the product page says "delivers to") while Delhivery is down or unconfigured — stands: the carrier must never block a sale; shipment creation catches it later — cost if wrong: an occasional order the shop must refund by hand
- Final: Ruling: express offered in the flat fallback even where Delhivery may not run express — stands; go-live checklist covers express — cost if wrong: an express order shipped as surface; shop refunds the difference
- Final: Ruling: shipping emails are at most once (stamped in the transaction, a failed send isn't retried) — stands per plan — cost if wrong: a customer misses one shipping email; tracking is still on the order page
- Final: Ruling: shipped_at takes the delivered time when tracking jumps straight to delivered — stands, cosmetic — cost if wrong: none
- Final: Ruling: one exchange per order line even for part of a multi-piece line — stands per plan's unique index — cost if wrong: customer emails the shop for the second piece
- Final: Ruling: re-request after rejection, rate limit before validation — stand (Task 6 rulings)
- Final: Ruling: exchange photos, admin routes/screens, RTO/NDR restocking, shipment cancellation API — stand as deferred to Plan 4 / done by hand
- Final: Ruling: Delhivery paths and field names — stand as unverified, gated by DelhiveryStagingCheck and docs/delhivery-setup.md
- Final: Ruling: the label PDF is fetched from whatever https pdf_download_link Delhivery returns — stands; Delhivery is trusted and it's https-only — cost if wrong: a compromised Delhivery response makes the server fetch one URL
- Final: Ruling: E2eStockReset — stands (Task 10 ruling, e2e profile only)
- Final: Ruling: client-IP resolution for the new per-IP rate limits — Plan 2 infrastructure, unchanged
- Final: Ruling: the reconcile path for unconfirmed creates is a manual recordExisting(orderNumber, waybill) plus a clear failure reason and docs, not an automatic lookup — Delhivery's lookup-by-reference API is unverified — cost if wrong: the shop checks Delhivery One by hand when a create times out

## Final review fixes

- Final: fixed slow Delhivery stalls quotes (no overall deadline, failures not remembered) — slowDelhiveryFallsBackWithinDeadline, outageIsRememberedForAMinute, slowExpressDropsExpressOnly RED→GREEN, suite 298/298 (2 skipped opt-in)
- Final: fixed ₹0/negative standard rate accepted and cached (free or broken delivery) — zeroStandardRateFallsBackToFlatAndIsNotCached RED→GREEN, suite 298/298
- Final: fixed unconfirmed Delhivery create marked plain FAILED and late completion overwriting a recovered row (DuplicateKey) — unconfirmedCreateTellsAdminToCheckDelhivery, lateCompletionDoesNotOverwriteRecoveredRow, recordExistingWaybill RED→GREEN, suite 298/298
- Final: fixed webhook bodies buffered in full before auth (memory exhaustion) — WebhookBodyLimitFilterTest (3 tests) RED→GREEN, suite 298/298
- Final: fixed invisible keyboard focus on exchange size options (re-graded) — ExchangeDialog "uses visible, focusable size controls" RED→GREEN, vitest 82/82, e2e 9/9

## Deferred minors

- poll/clear race on ActiveShipmentsFlag can leave a just-created shipment unpolled until the next create or restart (webhook still works)
- StatusType DL maps to DELIVERED whatever the status string (e.g. a DTO-style return status); tighten once portal field values are known
- delivered email can show an exchange deadline already in the past when tracking learns of delivery late
- Delhivery scan "detail" (may include receiver names) is returned by the tracking APIs though the UI never shows it
- public /track says "packed soon" for refunded / needs-attention / unpaid orders
- a shipment's tracking label overrides REFUNDED / NEEDS_ATTENTION in order history (matters once Plan 4 adds refunds)
- exchange dialog offers XS–L regardless of the product's variants and enables "send request" for a 1–2 character reason the server refuses (server message is shown)
- a place-order 409 UNDELIVERABLE (quote was on flat fallback, Delhivery recovered) shows the notice but doesn't switch checkout into the undeliverable state; the attempt also uses a checkout rate-limit token
- delivery fee can differ between review and payment if Delhivery drops in/out between the two calls (Razorpay shows the final amount)
