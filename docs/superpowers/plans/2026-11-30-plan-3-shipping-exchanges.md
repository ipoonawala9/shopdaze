# Plan 3: Shipping & Exchanges Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Delivery fees come from Delhivery's live rates. Pincodes Delhivery can't reach are caught on the product page and at checkout. A paid order can be turned into a Delhivery shipment with a printable label and a pickup request. Customers follow the parcel in their account, on a public tracking page and by email. Within 48 hours of delivery, a customer can ask to exchange an item for another size. The shop approves, receives the return and ships a ₹0 replacement.

**Architecture:**
- **One adapter for Delhivery.** All Delhivery HTTP calls sit behind one `DelhiveryClient` interface. `HttpDelhiveryClient` calls Delhivery's REST API with Spring `RestClient`. An e2e stand-in replaces it in browser tests and a fake replaces it in API tests.
- **Live rates with a fallback.** `DelhiveryShippingQuoter` becomes the `@Primary` `ShippingQuoter`. It falls back to Plan 2's `FlatRateShippingQuoter` whenever Delhivery is unconfigured, down or slow, so checkout is never blocked by the carrier. Serviceability is checked first: an undeliverable pincode is refused with a 409.
- **Shipments.** A shipment is a row per order. Shop-side operations (create shipment, print label, schedule pickup, approve/reject/receive exchanges) are services in this plan. Their `/api/admin/**` endpoints arrive in Plan 4, which brings admin login with mandatory 2FA, step-up and the audit log. Until then `/api/admin/**` stays `denyAll`. Browser tests drive these services through e2e-only routes.
- **Tracking.** A scheduled poll every 2 hours updates active shipments. Delhivery's push webhook is accepted too, but it is only a nudge: the API re-fetches the waybill's tracking from Delhivery instead of trusting the payload. Status only moves forward. The shipped and delivered emails each go out once.
- **Exchanges.** An exchange request is a row per order line. Approval takes the new size from stock and opens a ₹0 replacement order in `AWAITING_RETURN`. Receiving the returned item restocks the old size and turns the replacement `PAID`, so it ships through the normal shipment flow.

**Tech Stack:** Plans 1–2's stack. No new dependencies. Delhivery's B2C REST API through `RestClient` with header `Authorization: Token <token>`.

**Spec:** `docs/specs/2026-11-27-daze-store-design.md` (§7 shipping, exchanges, product page pincode check; §13 shipping price, exchange fulfilment, email limits, Neon compute; §8 ownership checks, webhook replay protection)

## Delhivery API shapes are unverified

The public help centre doesn't document request or response formats. They sit in the login-gated developer portal (`ucp.delhivery.com/developer-portal/documents`).

The endpoint paths and fields below are the commonly used B2C API, written as defaults. Each one is a constant in `HttpDelhiveryClient` and is pinned by a JSON fixture in `src/test/resources/delhivery/`.

When the client's token arrives:
1. Read the portal's pages for these APIs.
2. Fix any constant or fixture that differs.
3. Run the opt-in `DelhiveryStagingCheck` (Task 1).

Nothing outside `HttpDelhiveryClient` and its fixtures may depend on Delhivery's field names.

| Call | Default |
|---|---|
| Serviceability | `GET /c/api/pin-codes/json/?filter_codes={pin}` → `delivery_codes[].postal_code.{pin, pre_paid "Y"/"N", remarks, district, state_code}`; empty list = not serviceable; `remarks` containing "embargo" = not serviceable |
| Charges | `GET /api/kinko/v1/invoice/charges/.json?md={S\|E}&ss=Delivered&d_pin=&o_pin=&cgm={grams}&pt=Pre-paid` → `[{total_amount: <rupees, decimal>}]` |
| Create shipment | `POST /api/cmu/create.json`, form body `format=json&data=<json>` with `{shipments:[{name, add, pin, city, state, country:"India", phone, order, payment_mode:"Prepaid", products_desc, total_amount, quantity, weight, shipment_length, shipment_width, shipment_height, shipping_mode:"Surface"\|"Express", seller_name}], pickup_location:{name}}` → `{success, packages:[{waybill, status, remarks:[]}], rmk}` |
| Label | `GET /api/p/packing_slip?wbns={waybill}&pdf=true` → `{packages:[{pdf_download_link}]}`, then GET that link for the PDF bytes |
| Pickup | `POST /fm/request/new/` JSON `{pickup_time:"HH:mm:ss", pickup_date:"yyyy-MM-dd", pickup_location, expected_package_count}` → `{pickup_id}` |
| Tracking | `GET /api/v1/packages/json/?waybill={wb1,wb2,…}` → `ShipmentData[].Shipment.{AWB, Status:{Status, StatusType, StatusDateTime, StatusLocation, Instructions}, Scans[].ScanDetail.{Scan, ScanDateTime, ScannedLocation, Instructions}}` |

Base URLs: staging `https://staging-express.delhivery.com` (default), production `https://track.delhivery.com`.

## Global Constraints

- Everything in Plans 1–2's Global Constraints still applies:
  - Java 25, Spring Boot `4.1.3`, uuid keys, integer paise, ProblemDetail errors
  - lowercase UI copy, palette and fonts
  - the Next.js 16 rules: params inside `<Suspense>`, no segment config, `:visible` in e2e
- **No outbound calls inside transactions.** No Delhivery call and no email send runs inside a database transaction. Use short `TransactionTemplate` writes on either side, as Plan 2's checkout does.
- **Secrets come from env vars only:**
  - `DELHIVERY_TOKEN`
  - `DELHIVERY_BASE_URL` (default staging)
  - `DELHIVERY_WEBHOOK_TOKEN` (blank disables the webhook)

  The token never reaches the browser or the logs.
- **Timeouts:** Delhivery connect `3s`, read `5s`. A quote must never wait longer than that before falling back.
- **Fee rule** (spec §13):
  - The live rate is converted from rupees to paise and rounded **up to the next whole rupee**.
  - Then `markupPaise` is added. Standard is free when `freeShippingThresholdPaise != null && subtotal >= threshold`; express never is.
  - The same rule applies to flat fees (Plan 2 behaviour is unchanged).
- **Standard = Delhivery Surface (`S`), Express = Delhivery Express (`E`).** Estimates stay `"7–15 business days"` for standard and `"faster delivery"` for express. The policy promises nothing more, and no TAT API is confirmed.
- **Shipping emails: shipped and delivered only** (spec §13 overrides §7's three emails, to stay inside the email limits).
- **Exchange window:** exactly `48` hours after the shipment's delivered time (Delhivery's delivered `StatusDateTime`).
  - Only a different size of the same product, and only for `SALE` orders.
  - The customer arranges return shipping. The policy text stays as written.
- **Ownership:** every customer route resolves orders by `(user_id, number)` in the service layer. Another customer's order is a 404, never a 403.
- **Neon compute** (spec §13): the tracking poll skips the database when an in-memory "active shipments?" flag is clear, and polls only shipments in `MANIFESTED`, `IN_TRANSIT` or `OUT_FOR_DELIVERY`.
- **Times shown to customers** are formatted in `Asia/Kolkata`.

## Deviations and scope calls (recorded so the developer can check them)

1. **Admin endpoints and UI are Plan 4.** This plan builds the shop-side operations as services with integration tests. Plan 4 exposes them under `/api/admin/**`, behind 2FA, step-up and the audit log.
2. **Exchange photos are Plan 4.** Spec §7 says customers "can attach photos". Uploads go to Cloudinary via signed params, which Plan 4 builds for product images. The request form here takes size, quantity and reason.
3. **One package-size preset in settings**, not one per product. Every Collection 1 piece ships in the same mailer. Plan 4 can add per-product presets if the client needs them.
4. **The Delhivery webhook is verify-by-fetch.** The push payload is used only to find which waybills changed. Their status is re-fetched from Delhivery's tracking API. This avoids depending on an undocumented payload, and a leaked webhook token can't fake a delivery.
5. **The webhook token is in the path** (`/api/webhooks/delhivery/{token}`). Whether Delhivery can send custom headers is unknown. The app writes no access log, so the path isn't recorded.

## Review Focus

1. **Delhivery down, slow or unconfigured while someone is checking out.** The shopper still sees standard and express fees (flat fallback) within a few seconds and can pay. Test: Task 2 `delhiveryDownFallsBackToFlatRates`, `unconfiguredUsesFlatRates`.
2. **A pincode Delhivery can't serve (or an embargoed one), including a saved address entered before this plan.** The product page says it can't deliver there. Checkout refuses the quote and the order with 409 `UNDELIVERABLE`, and no order is created. Test: Task 2 `undeliverablePincodeBlocksQuoteAndOrder`, Task 7 `DeliveryCheck.test.tsx`.
3. **Tracking updates repeated, out of order, or pushed by a forged webhook.** Status never moves backwards. One shipped email and one delivered email go out. A payload claiming "Delivered" changes nothing unless Delhivery's own tracking says so. Test: Task 4 `statusNeverMovesBackwards`, `repeatedSnapshotSendsEachEmailOnce`, `webhookIgnoresPayloadAndRefetches`.
4. **Exchange asked for after 48 hours, for another customer's order, twice for the same line, for the same size, or for more pieces than were bought.** Each is refused with a clear message, and nothing is written. Test: Task 6 `windowClosesAfter48Hours`, `otherCustomersOrderIs404`, `secondRequestForSameLineIs409`, `sameSizeIs400`, `qtyAboveLineIs400`.
5. **Approving an exchange whose new size sold out, approving twice, or creating a shipment twice at once.** 409 with no stock change. Exactly one shipment and one Delhivery call. Test: Task 6 `approveWhenSizeSoldOutIs409AndChangesNothing`, `approveTwiceIs409`; Task 3 `concurrentCreateMakesOneShipment`.

---

## File structure (new or changed)

```
backend/src/main/java/com/daze/
├─ shipping/   DelhiveryProperties, DelhiveryClient, HttpDelhiveryClient, DelhiveryConfig, E2eDelhiveryClient,
│              Pincodes, FeeRules, DelhiveryShippingQuoter, UndeliverableException, ShippingUnavailableException,
│              DelhiveryRejectedException, ShippingCheckController, dto/DeliveryCheck
│              (changed) FlatRateShippingQuoter (no longer @Primary, uses FeeRules + Pincodes)
├─ shipment/   ShipmentStatus, ShipmentService, ShipmentView, TrackingStatusMapper, ShipmentTracker,
│              ActiveShipmentsFlag, TrackingPollJob, DelhiveryWebhookController, TrackingController,
│              dto/{Tracking, TrackingView, TrackRequest}, TestShippingController (@Profile e2e)
├─ exchange/   ExchangeStatus, ExchangeService, ExchangeAdminService, ExchangeController, ExchangeEmails,
│              dto/{ExchangeRequestBody, ExchangeView}
├─ inventory/  (changed) InventoryService: take(), restock()
├─ order/      (changed) OrderQueryService, OrderEmails, dto/OrderDetail, dto/OrderSummary
├─ settings/   (changed) ShippingSettings
├─ config/     (changed) CacheConfig, DazeProperties (email.ops)
└─ security/   (changed) SecurityConfig rate-limit rules
backend/src/main/resources/
├─ db/migration/ V13__shipping_settings.sql, V14__shipments.sql, V15__exchanges.sql
└─ templates/email/ order-shipped.html, order-delivered.html, exchange-received.html, exchange-ops.html,
                    exchange-approved.html, exchange-rejected.html
backend/src/test/resources/delhivery/ pincode-ok.json, pincode-empty.json, pincode-embargo.json, charges.json,
                    create-ok.json, create-rejected.json, packing-slip.json, pickup.json, track.json
frontend/src/
├─ lib/        shipping.ts (types), (changed) orders.ts
├─ components/product/  DeliveryCheck.tsx  (+ ProductPurchase uses it)
├─ components/orders/   TrackingTimeline.tsx, ExchangeDialog.tsx, ItemExchange.tsx (+ OrderDetailView uses them)
├─ components/checkout/ (changed) CheckoutFlow, DeliveryStep (undeliverable message)
└─ app/        track/page.tsx, track/TrackForm.tsx; (changed) Footer link
frontend/e2e/shipping.spec.ts
```

---

### Task 1: Delhivery client

**Files:**
- Create: `shipping/DelhiveryProperties.java`, `shipping/DelhiveryClient.java`, `shipping/HttpDelhiveryClient.java`, `shipping/DelhiveryConfig.java`, `shipping/E2eDelhiveryClient.java`
- Create: `shipping/ShippingUnavailableException.java`, `shipping/DelhiveryRejectedException.java`
- Create: fixtures under `src/test/resources/delhivery/` (shapes from the table above)
- Modify: `application.yml` (`daze.delhivery.*` from env), `.env.example`, `support/TestBeans.java` (add `FakeDelhiveryClient`)
- Test: `shipping/HttpDelhiveryClientTest.java`, `shipping/DelhiveryStagingCheck.java`

**Interfaces:**
- Produces: `@ConfigurationProperties("daze.delhivery") record DelhiveryProperties(@DefaultValue("https://staging-express.delhivery.com") String baseUrl, @DefaultValue("") String token, @DefaultValue("") String webhookToken)`, with `boolean configured()` (token not blank).
- Produces: `interface DelhiveryClient`. Never call it inside a transaction.
  - Records:
    - `record Serviceability(boolean prepaid, boolean embargoed)`
    - `record ShipmentRequest(String orderNumber, String name, String phone, String line1, String line2, String city, String state, String pincode, String productsDesc, long declaredValuePaise, int quantity, int weightGrams, int lengthCm, int breadthCm, int heightCm, ShippingMethod method, String pickupLocation, String sellerName)`
    - `record TrackingEvent(Instant at, String status, String location, String detail)`
    - `record TrackingSnapshot(String waybill, String statusType, String status, Instant statusAt, String location, List<TrackingEvent> scans)`
  - Methods:
    - `Optional<Serviceability> serviceability(String pincode)`: empty means Delhivery doesn't list the pincode.
    - `long chargesPaise(ShippingMethod method, String originPincode, String destPincode, int weightGrams)`: rupees × 100, rounded up to whole rupees, so `104.30` → `10500`.
    - `String createShipment(ShipmentRequest req)`: returns the waybill.
    - `byte[] label(String waybill)`
    - `String requestPickup(String pickupLocation, LocalDate date, LocalTime time, int expectedCount)`: returns the pickup id.
    - `List<TrackingSnapshot> track(List<String> waybills)`: at most 25 per call.
- Produces the exceptions:
  - `ShippingUnavailableException extends ApiException`: 503, detail `"our delivery partner isn't reachable right now — try again shortly"`, or a given detail. Thrown when unconfigured, on a transport error, a non-2xx status, or an unparseable body.
  - `DelhiveryRejectedException extends ApiException`: 422. Its detail is Delhivery's remark, cleaned with `TextSanitizer.stripControl` and cut to 200 characters. Thrown when create returns `success:false` or a package `status` other than `"Success"`.
- Wiring and logging:
  - `DelhiveryConfig` builds the client with a `SimpleClientHttpRequestFactory`: connect 3000 ms, read 5000 ms.
  - Logs carry the call name and HTTP status only. Never the token, phone or address.
  - Dates parse as ISO local date-times in `Asia/Kolkata`.
- Test doubles:
  - `E2eDelhiveryClient` (`@Profile("e2e") @Primary`):
    - every pincode is serviceable; charges are 9000 (S) and 18000 (E)
    - waybills are `"E2E"` plus 10 digits; the label is a one-page PDF rendered with OpenPDF
    - pickup returns `"PU-E2E"`; `track` returns an empty list
  - `FakeDelhiveryClient` (tests, `@Primary`): records calls in `AtomicInteger`s and lets tests set the serviceability, charges, an exception to throw, and tracking snapshots per waybill.

- [ ] **Step 1: Write failing tests.** `HttpDelhiveryClientTest` uses `MockRestServiceServer` on a `RestClient.Builder` and the fixtures:
  - `sendsTokenHeader`: the request has `Authorization: Token tok_test`.
  - `serviceablePincode`: `pincode-ok.json` → `prepaid=true`, `embargoed=false`.
  - `unlistedPincodeIsEmpty`: `pincode-empty.json` → `Optional.empty()`.
  - `embargoedPincode`: `pincode-embargo.json` → `embargoed=true`.
  - `chargesRoundUpToRupee`: `total_amount` `104.3` → `10500`. The query has `md=S`, `cgm=800`, `pt=Pre-paid`.
  - `createReturnsWaybill`: the form field `format=json` is present; `data` parses to JSON with `shipments[0].order == "DZ-10001"`, `payment_mode == "Prepaid"`, `shipping_mode == "Express"` for EXPRESS, and `pickup_location.name`. The result is the waybill from `create-ok.json`.
  - `createRejectedThrows422`: `create-rejected.json` → `DelhiveryRejectedException` whose detail contains the remark.
  - `serverErrorIs503`: a 500 → `ShippingUnavailableException`.
  - `unconfiguredIs503WithoutCalling`: a blank token throws with no request made.
  - `trackParsesStatusAndScans`: `track.json` → `statusType "UD"`, `status "In Transit"`, two scans, `statusAt` in IST.
  - `labelFollowsPdfLink`: `packing-slip.json`, then a second expectation on the link returns `%PDF` bytes.
- [ ] **Step 2: Write `DelhiveryStagingCheck`.** It's annotated `@EnabledIfEnvironmentVariable(named = "DELHIVERY_TOKEN", matches = ".+")` and makes read-only calls against `DELHIVERY_BASE_URL`: serviceability for `400050`, and charges S/E from the `DELHIVERY_ORIGIN_PIN` env var to `400050` at 500 g. It asserts the results parse (charges > 0). It is skipped in normal runs.
- [ ] **Step 3:** Run `mvn -q test -Dtest=HttpDelhiveryClientTest`. Expected: FAIL (classes missing).
- [ ] **Step 4: Implement** per the Interfaces. The paths are `private static final` constants matching the table above.
- [ ] **Step 5:** Run `mvn -q test -Dtest='HttpDelhiveryClientTest,DelhiveryStagingCheck'`. Expected: PASS, with the staging check skipped.
- [ ] **Step 6: Commit** `feat(shipping): Delhivery REST client with fixtures and opt-in staging check`.

---

### Task 2: Live delivery quotes and pincode serviceability

**Files:**
- Create: `db/migration/V13__shipping_settings.sql`
- Create: `shipping/Pincodes.java`, `shipping/FeeRules.java`, `shipping/DelhiveryShippingQuoter.java`, `shipping/UndeliverableException.java`, `shipping/ShippingCheckController.java`, `shipping/dto/DeliveryCheck.java`
- Modify: `shipping/FlatRateShippingQuoter.java` (drop `@Primary`; use `Pincodes` + `FeeRules`), `settings/ShippingSettings.java`, `config/CacheConfig.java`, `security/SecurityConfig.java`
- Test: `shipping/DelhiveryShippingQuoterTest.java`, `shipping/ShippingCheckApiTest.java`; modify `FlatRateShippingQuoterTest`, `SettingsServiceTest`, `checkout/CheckoutApiTest.java`

**Schema (V13):** update the `shipping` row: `value = value || '{"originPincode": null, "pickupLocation": null, "returnAddress": null, "packageLengthCm": 30, "packageBreadthCm": 25, "packageHeightCm": 5}'`. A comment says the developer sets the first three by SQL until Plan 4's settings screen exists.

**Interfaces:**
- Produces: `record ShippingSettings(long standardFeePaise, long expressFeePaise, Long freeShippingThresholdPaise, long markupPaise, String originPincode, String pickupLocation, String returnAddress, int packageLengthCm, int packageBreadthCm, int packageHeightCm)`.
- Produces: `Pincodes.require(String pincode): String`. It applies the `^[1-9]\d{5}$` check (moved from the flat quoter) and throws `BadRequestException("enter a valid 6-digit pincode")` on a bad pincode.
- Produces: `FeeRules.apply(ShippingMethod method, long basePaise, long subtotalPaise, ShippingSettings s): long`, following the Global Constraints fee rule.
- Produces: `UndeliverableException extends ApiException`: 409, properties `code = "UNDELIVERABLE"` and `pincode`, detail `"we can't deliver to {pin} yet — try another pincode"`.
- Produces: `DelhiveryShippingQuoter implements ShippingQuoter`, `@Primary`. `options(pincode, subtotal, grams)` works like this:
  1. `Pincodes.require`.
  2. If `!props.configured()` or `originPincode == null`, return `flat.options(...)`.
  3. `serviceability(pin)`, cached in the `delhivery-pins` cache for 24 h. Empty, `!prepaid` or `embargoed` throws `UndeliverableException`.
  4. Standard: `chargesPaise(STANDARD, origin, pin, slab)`, cached in `delhivery-rates` for 6 h. The key is `method|origin|pin|slab`, where `slab = ceil(grams / 500) * 500`.
  5. Express is the same with `EXPRESS`. A failure or a result ≤ 0 drops express from the list.
  6. Any `ShippingUnavailableException` in steps 3–4 returns `flat.options(...)` and logs WARN without the pincode.
  7. Both fees pass through `FeeRules.apply`. Labels and estimates are as in Plan 2.
- Produces: `GET /api/shipping/check?pincode=&slug=` → `DeliveryCheck(String pincode, boolean serviceable, List<ShippingOption> options)`.
  - It uses the product's sale price and `weight_grams`; with no slug, 0 and 400.
  - An undeliverable pincode → `serviceable=false`, `options=[]` (200).
  - A bad pincode → 400. An unknown or draft slug → 404.
  - Rate limit `delivery-check`: 20 per minute per IP.
- Checkout needs no new code: `quote` and `placeOrder` already call the quoter, so `UndeliverableException` propagates as a 409 before any order row is written. Add the cache names in `CacheConfig` with `registerCustomCache` and their own `expireAfterWrite`.

- [ ] **Step 1: Write failing tests.**
  - `DelhiveryShippingQuoterTest` (unit; fake client, fake settings, real `FlatRateShippingQuoter`):
    - `liveRatesWithMarkup`: S 10500 and E 21000 with markup 1000 → 11500 / 22000.
    - `freeStandardAboveThresholdOnLiveRates`
    - `slabRoundsUpTo500g`: 820 g asks Delhivery for `cgm=1000`.
    - `ratesAreCached`: two quotes make one charges call per method.
    - `undeliverableThrows409`: empty and embargoed serviceability both throw.
    - `delhiveryDownFallsBackToFlatRates`: serviceability throws `ShippingUnavailableException` → 9900 / 19900.
    - `expressFailureDropsExpressOnly`
    - `unconfiguredUsesFlatRates`: blank token → no client calls, flat fees.
    - `noOriginPincodeUsesFlatRates`
  - `ShippingCheckApiTest`:
    - `serviceablePincodeListsOptions`
    - `undeliverableIsServiceableFalse`
    - `badPincode400`
    - `unknownSlug404`
    - `rateLimited`: the 21st call in a minute → 429.
  - `CheckoutApiTest`: `undeliverablePincodeBlocksQuoteAndOrder`. A saved address on an unserviceable pincode gets 409 `code=UNDELIVERABLE` from quote and from place, and `select count(*) from orders` is unchanged.
  - Update `FlatRateShippingQuoterTest` and `SettingsServiceTest` for the new record fields. `SettingsServiceTest.readsSeededSettings` also asserts `packageLengthCm == 30`.
- [ ] **Step 2:** Run `mvn -q test -Dtest='DelhiveryShippingQuoterTest,ShippingCheckApiTest,CheckoutApiTest,FlatRateShippingQuoterTest,SettingsServiceTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
  - The test config (`src/test/resources/config/application.yml`) sets `daze.delhivery.token: tok_test`.
  - The seeded `originPincode` stays null, so every other test keeps Plan 2's flat fees.
  - Task 2's tests set the origin pincode to `400001` through `jdbc` in `@BeforeEach` and set it back to null in `@AfterEach`, calling `settings.evict()` each time.
- [ ] **Step 4:** Run the same command. Expected: PASS. Then run the full `mvn -q test`. Expected: all green, with Plan 2's ₹99 / ₹199 expectations unchanged.
- [ ] **Step 5: Commit** `feat(shipping): live Delhivery rates with flat fallback and pincode serviceability`.

---

### Task 3: Shipments, labels and pickups

**Files:**
- Create: `db/migration/V14__shipments.sql`
- Create: `shipment/ShipmentStatus.java`, `shipment/ShipmentService.java`, `shipment/ShipmentView.java`, `shipment/ActiveShipmentsFlag.java`
- Test: `shipment/ShipmentServiceTest.java`

**Schema (V14):**
- `shipments(...)`:
  - `id uuid pk default gen_random_uuid()`
  - `order_id uuid not null references orders(id)`
  - `status text not null check (status in ('CREATING','FAILED','MANIFESTED','IN_TRANSIT','OUT_FOR_DELIVERY','DELIVERED','RTO','LOST','CANCELLED'))`
  - `waybill text unique`, `carrier_status text`, `failure_reason text`
  - `events jsonb not null default '[]'`
  - `last_synced_at`, `shipped_at`, `out_for_delivery_at`, `delivered_at`, `shipped_email_at`, `delivered_email_at` (all `timestamptz`)
  - `created_at timestamptz not null default now()`, `updated_at timestamptz not null default now()`
- `create unique index shipments_live_order_uidx on shipments (order_id) where status not in ('FAILED','CANCELLED')`
- `create index shipments_active_idx on shipments (status) where status in ('MANIFESTED','IN_TRANSIT','OUT_FOR_DELIVERY')`
- `pickup_requests(id uuid pk default gen_random_uuid(), pickup_date date not null, pickup_time time not null, expected_count int not null check (expected_count > 0), delhivery_pickup_id text not null, created_at timestamptz not null default now())`

**Interfaces:**
- Produces: `enum ShipmentStatus`, each with `int rank()`:
  - `CREATING(0)`, `FAILED(0)`, `MANIFESTED(1)`, `IN_TRANSIT(2)`, `OUT_FOR_DELIVERY(3)`, `DELIVERED(4)`, `RTO(9)`, `LOST(9)`, `CANCELLED(9)`
  - `boolean terminal()` is true for rank ≥ 4.
  - `boolean active()` is true for MANIFESTED, IN_TRANSIT and OUT_FOR_DELIVERY.
- Produces: `record ShipmentView(String orderNumber, String status, String waybill, String failureReason)`.
- Produces: `ActiveShipmentsFlag`, the same shape as `OrderExpiryFlag`: `markActive()`, `isActive()`, `clear()`. It starts `true`.
- Produces: `ShipmentService.create(String orderNumber): ShipmentView`, in three steps:
  1. **Transaction 1.** Lock the order row `for update`. Unknown order → 404. Status not `PAID` → `ConflictException("only paid orders can be shipped")`.
     - A live shipment (not FAILED/CANCELLED) whose status isn't CREATING: return its view (idempotent).
     - A CREATING row younger than 2 minutes → `ConflictException("this shipment is already being created")`. An older one is marked FAILED with reason `"interrupted"`.
     - Otherwise insert a `CREATING` row.
  2. **Outside any transaction.** If `pickupLocation` is null, throw `ShippingUnavailableException("set the delhivery pickup location first")` and mark the row FAILED. Otherwise build the `ShipmentRequest`:
     - the address snapshot from the order
     - `productsDesc` = `"<name> <size> x<qty>"` joined by `"; "`, cut to 200 characters
     - `declaredValuePaise` = `sum(unit_price_paise * qty)`; `quantity` = sum of qty; `weightGrams` = `sum(products.weight_grams * qty)`
     - dimensions from settings; `sellerName` = `business.legalName`

     Then call `createShipment`.
  3. **Transaction 2.** On success: `MANIFESTED`, `waybill`, `carrier_status = 'Manifested'`, then `flag.markActive()`. On `ShippingUnavailableException` or `DelhiveryRejectedException`: `FAILED` with `failure_reason` = the detail, then rethrow.
- Produces: `ShipmentService.label(String orderNumber): byte[]`. 404 when the order has no live shipment with a waybill.
- Produces: `ShipmentService.schedulePickup(LocalDate date, LocalTime time, int expectedCount): UUID`.
  - A date before today in `Asia/Kolkata`, or `expectedCount < 1`, → 400.
  - A null `pickupLocation` → `ShippingUnavailableException("set the delhivery pickup location first")`.
  - Call Delhivery, then insert a `pickup_requests` row.
- Produces: `ShipmentService.view(String orderNumber): Optional<ShipmentView>` (latest live shipment, for Plan 4).

- [ ] **Step 1: Write failing tests** in `ShipmentServiceTest` (integration; uses `Checkouts.place` + `pay`, `FakeDelhiveryClient`):
  - `createsShipmentForPaidOrder`: MANIFESTED with a waybill. The fake got `quantity`, `weightGrams` = 400 × qty and `declaredValuePaise` = the subtotal.
  - `createTwiceReturnsSameShipment`: one Delhivery call.
  - `concurrentCreateMakesOneShipment`: two threads → one MANIFESTED row and ≤ 1 Delhivery call. The loser gets the same view or a 409.
  - `unpaidOrderIs409`: a `PENDING_PAYMENT` order.
  - `rejectionMarksFailedAndAllowsRetry`: the first call throws `DelhiveryRejectedException("pincode not serviceable")` → FAILED with that reason. A second create succeeds.
  - `staleCreatingIsRecovered`: a CREATING row aged 3 minutes (MutableClock) → create succeeds.
  - `missingPickupLocationIs503`
  - `labelReturnsPdf`: the bytes start with `%PDF`.
  - `pickupInPastIs400`
  - `pickupRecorded`: a row with the fake's id.
  - `createMarksActiveFlag`
- [ ] **Step 2:** Run `mvn -q test -Dtest=ShipmentServiceTest`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run it again. Expected: PASS.
- [ ] **Step 5: Commit** `feat(shipment): create Delhivery shipments, labels and pickup requests`.

---

### Task 4: Tracking updates, poll job, webhook and shipping emails

**Files:**
- Create: `shipment/TrackingStatusMapper.java`, `shipment/ShipmentTracker.java`, `shipment/TrackingPollJob.java`, `shipment/DelhiveryWebhookController.java`
- Create: `templates/email/order-shipped.html`, `templates/email/order-delivered.html`
- Modify: `email/EmailTemplates.java`, `order/OrderEmails.java`, `security/SecurityConfig.java` (rate limit)
- Test: `shipment/TrackingStatusMapperTest.java`, `shipment/ShipmentTrackerTest.java`, `shipment/TrackingPollJobTest.java`, `shipment/DelhiveryWebhookTest.java`, `order/OrderEmailsTest.java` (extend)

**Interfaces:**
- Produces: `TrackingStatusMapper.map(String statusType, String status): Optional<ShipmentStatus>`. Matching is case-insensitive, tried in this order:
  1. status starts with `"RTO"`, or type `RT` → `RTO`
  2. type `CN`, or status contains `"cancel"` → `CANCELLED`
  3. status `"Lost"` → `LOST`
  4. type `DL` → `DELIVERED`
  5. type `UD` with status `"Dispatched"` → `OUT_FOR_DELIVERY`
  6. type `UD` with status in `"Manifested"`, `"Not Picked"`, `"Open"` → `MANIFESTED`
  7. any other `UD` → `IN_TRANSIT`
  8. anything else → empty
- Produces: `ShipmentTracker.apply(DelhiveryClient.TrackingSnapshot snap): boolean` (true if anything changed).
  - **One transaction:**
    - Lock the shipment by `waybill` (unknown → false).
    - Merge the scans into `events`: dedupe on `(at, status, location)`, newest first, capped at 100. Set `carrier_status` and `last_synced_at`.
    - The mapped status is applied only if `terminal()`, or if `rank > current.rank` while current isn't terminal. Statuses never move backwards, and a terminal status never changes again.
    - Stamp `shipped_at` (first rank ≥ 2), `out_for_delivery_at` and `delivered_at = snap.statusAt`.
    - **Email decision:** reaching rank ≥ 2 with `shipped_email_at` null queues "shipped", unless the new status is DELIVERED, RTO, LOST or CANCELLED. Reaching DELIVERED with `delivered_email_at` null queues "delivered". Either email's column is stamped in the same transaction (at most once). Reaching DELIVERED also stamps `shipped_email_at` if null, so a late "shipped" email can't follow.
  - **After commit:** send the queued emails via `OrderEmails.sendShipped(orderId, waybill)` and `sendDelivered(orderId, deliveredAt)`. An email failure is logged and doesn't undo the update.
- Produces the email templates:
  - `EmailTemplates.orderShipped(OrderEmailData d, String waybill)`: subject `"your dazé order {n} is on its way ✿"`. Shows the waybill and links to the order page.
  - `orderDelivered(OrderEmailData d, Instant exchangeDeadline)`: subject `"your dazé order {n} has arrived ✿"`. It includes `"wrong size? you can request a size exchange from your order page until {deadline, IST, e.g. 3 dec, 6:40 pm}."` only for `SALE` orders; `exchangeDeadline` is null for replacements.
  - Both have plain-text alternatives, like the existing ones.
- Produces: `TrackingPollJob.Result run()` with `enum Result { RAN, SKIPPED }` (the same shape as `OrderExpiryJob`). `@Scheduled(fixedDelay = 7_200_000, initialDelay = 300_000)`.
  - SKIPPED when `!props.configured()` or `!flag.isActive()`.
  - Otherwise select the waybills of `active()` shipments, in chunks of 25. Call `track` per chunk and `apply` per snapshot. A chunk that throws is logged and skipped.
  - Afterwards, `flag.clear()` if no active shipments remain.
- Produces: `POST /api/webhooks/delhivery/{token}`.
  - A blank configured token, or a mismatch compared with `MessageDigest.isEqual`, → 404.
  - A body over 64 KB → 413.
  - Parse the body as a JSON tree and collect the string values of fields named `AWB`, `awb`, `waybill` or `Waybill` at any depth, at most 25.
  - Keep only waybills that exist in `shipments`. Call `client.track(known)` and `apply` each.
  - Respond `200 {"ok":true}` even when nothing matched. A `ShippingUnavailableException` from the fetch → 503, so Delhivery retries.
  - Rate limit `delhivery-webhook`: 120 per minute per IP. CSRF and the proxy secret are already exempt under `/api/webhooks/**`.

- [ ] **Step 1: Write failing tests.**
  - `TrackingStatusMapperTest`: a table test covering every rule above, plus `("DL","RTO")` → RTO and `("PP","Pickup")` → empty.
  - `ShipmentTrackerTest` (integration; a shipment from `ShipmentService.create`):
    - `inTransitSendsShippedEmailOnce`: the same snapshot applied twice → `LoggingEmailSender.count(email, "on its way") == 1`.
    - `deliveredSendsDeliveredEmailWithDeadline`: the body contains the deadline 48 h after `statusAt`.
    - `statusNeverMovesBackwards`: DELIVERED, then an older IN_TRANSIT snapshot → stays DELIVERED; `delivered_at` unchanged.
    - `repeatedSnapshotSendsEachEmailOnce`: IN_TRANSIT, OUT_FOR_DELIVERY, DELIVERED, DELIVERED → exactly one "on its way" email and one "has arrived" email.
    - `jumpStraightToDeliveredSendsOnlyDelivered`
    - `eventsDedupedNewestFirst`
    - `unknownWaybillIsIgnored`
    - `emailSentOutsideTransaction`: the sender records whether a transaction was active, as `FakePwnedChecker` does. Expect 0.
  - `TrackingPollJobTest`:
    - `skipsWhenUnconfigured`: the job is constructed directly with a blank `DelhiveryProperties`.
    - `skipsWhenFlagClear`
    - `pollsOnlyActiveShipments`: a DELIVERED shipment's waybill isn't requested.
    - `clearsFlagWhenNothingActive`
    - `chunkFailureDoesNotStopOthers`: 30 active shipments, the first chunk throws, the second chunk is applied.
  - `DelhiveryWebhookTest` (MockMvc, no proxy secret):
    - `wrongTokenIs404`
    - `blankConfiguredTokenIs404`
    - `webhookIgnoresPayloadAndRefetches`: the payload says `"Status":"Delivered"` for the waybill, but the fake `track` returns IN_TRANSIT → status IN_TRANSIT.
    - `unknownWaybill200NoFetch`
    - `oversizedBody413`
- [ ] **Step 2:** Run `mvn -q test -Dtest='TrackingStatusMapperTest,ShipmentTrackerTest,TrackingPollJobTest,DelhiveryWebhookTest,OrderEmailsTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces. The test config sets `daze.delhivery.webhook-token=whk_test_token_000000000000`.
- [ ] **Step 4:** Run it again. Expected: PASS.
- [ ] **Step 5: Commit** `feat(shipment): tracking poll, verify-by-fetch webhook, shipped and delivered emails`.

---

### Task 5: Tracking for customers: account and public page APIs

**Files:**
- Create: `shipment/TrackingController.java`, `shipment/dto/Tracking.java`, `shipment/dto/TrackingView.java`, `shipment/dto/TrackRequest.java`
- Modify: `order/OrderQueryService.java`, `order/dto/OrderDetail.java`, `order/dto/OrderSummary.java`, `security/SecurityConfig.java`
- Test: `shipment/TrackingApiTest.java`; extend `order/OrderApiTest.java`

**Interfaces:**
- Produces: `record Tracking(String status, String statusLabel, String waybill, Instant shippedAt, Instant deliveredAt, List<DelhiveryClient.TrackingEvent> events)`.
  - Labels:
    - `MANIFESTED` "packed — waiting for pickup"
    - `IN_TRANSIT` "on its way"
    - `OUT_FOR_DELIVERY` "out for delivery"
    - `DELIVERED` "delivered"
    - `RTO` "returning to us"
    - `LOST` "we're looking into it"
  - There's no `Tracking` (null) when the order has no shipment or only FAILED/CREATING/CANCELLED ones.
- Changes: `OrderDetail` gains a trailing `Tracking tracking` field.
- Changes to the list: `OrderSummary` keeps its fields, and its `statusLabel` becomes the tracking label when a live shipment exists. `OrderDetail.statusLabel` follows the same rule.
- Produces: `POST /api/track {orderNumber, email}` → `TrackingView(String orderNumber, String statusLabel, Instant placedAt, String deliveryCity, Tracking tracking)`.
  - The order number is trimmed and upper-cased; the email goes through `TextSanitizer.normaliseEmail`. Matches `lower(contact_email)` and excludes EXPIRED and CANCELLED orders.
  - No match, wrong email, or a malformed number → `NotFoundException("we couldn't find an order with those details")`.
  - The response never contains the address lines, phone or items.
  - Rate limit `track`: 10 per 15 minutes per IP. It's a public route; CSRF still applies, since the storefront sends the token.

- [ ] **Step 1: Write failing tests.**
  - `TrackingApiTest`:
    - `trackByNumberAndEmail`: shows "on its way" after an IN_TRANSIT snapshot.
    - `emailIsCaseInsensitive`
    - `wrongEmailLooksLikeMissingOrder`: same status and same body as an unknown number.
    - `responseHasNoAddressOrPhone`: the JSON has no `line1`, `phone` or `items` fields.
    - `expiredOrderNotFound`
    - `rateLimited`: the 11th call → 429.
  - `OrderApiTest`:
    - `detailIncludesTrackingAfterShipment`
    - `listShowsShipmentLabel`: "delivered" after a DELIVERED snapshot.
    - `noTrackingBeforeShipment`: `tracking` is null.
- [ ] **Step 2:** Run `mvn -q test -Dtest='TrackingApiTest,OrderApiTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run it again. Expected: PASS.
- [ ] **Step 5: Commit** `feat(shipment): tracking in order history and a public tracking lookup`.

---

### Task 6: Exchange requests and replacement orders

**Files:**
- Create: `db/migration/V15__exchanges.sql`
- Create: `exchange/ExchangeStatus.java`, `exchange/ExchangeService.java`, `exchange/ExchangeAdminService.java`, `exchange/ExchangeController.java`, `exchange/ExchangeEmails.java`, `exchange/dto/ExchangeRequestBody.java`, `exchange/dto/ExchangeView.java`
- Create: `templates/email/exchange-received.html`, `exchange-ops.html`, `exchange-approved.html`, `exchange-rejected.html`
- Modify: `inventory/InventoryService.java` (`take`, `restock`), `order/OrderQueryService.java`, `order/dto/OrderDetail.java`, `order/dto/OrderSummary.java`, `config/DazeProperties.java` (`email.ops`, default `hey.shopdaze@gmail.com`), `email/EmailTemplates.java`
- Test: `exchange/ExchangeApiTest.java`, `exchange/ExchangeAdminServiceTest.java`, extend `inventory/InventoryServiceTest.java`

**Schema (V15):**
- Orders:
  - `alter table orders add column kind text not null default 'SALE' check (kind in ('SALE','EXCHANGE'))`
  - `alter table orders add column exchange_of uuid references orders(id)`
  - Drop and re-add `orders_status_check` with `'AWAITING_RETURN'` added.
- `exchange_requests(...)`:
  - `id uuid pk default gen_random_uuid()`
  - `order_id uuid not null references orders(id)`, `order_item_id uuid not null references order_items(id)`, `user_id uuid not null references users(id)`
  - `qty int not null check (qty between 1 and 5)`, `requested_size text not null check (requested_size in ('XS','S','M','L'))`, `reason text not null`
  - `status text not null check (status in ('REQUESTED','APPROVED','REJECTED','RECEIVED','CANCELLED'))`
  - `admin_note text`, `replacement_order_id uuid references orders(id)`
  - `created_at timestamptz not null default now()`, `decided_at timestamptz`, `received_at timestamptz`, `updated_at timestamptz not null default now()`
- `create unique index exchange_requests_line_uidx on exchange_requests (order_item_id) where status not in ('REJECTED','CANCELLED')`: at most one live or completed exchange per order line.

**Interfaces:**
- Produces in `InventoryService`, both `@Transactional(MANDATORY)` with variants locked `for no key update` as in `lock()`. Both evict the catalogue after commit.
  - `take(UUID variantId, int qty)`: free = stock minus open, unexpired holds. If free < qty, throw `OutOfStockException` with one shortfall. Otherwise `stock -= qty`.
  - `restock(UUID variantId, int qty)`: `stock += qty`.
- Changes to orders:
  - `OrderDetail` gains `String kind`. `OrderDetail.Item` gains leading `UUID id` and trailing `ItemExchange exchange`.
  - `record OrderDetail.ItemExchange(boolean eligible, Instant deadline, String status, String requestedSize, int qty, String note)`. `note` is set only for REJECTED. `eligible` is true when kind is SALE, status PAID, the shipment DELIVERED, `now <= delivered_at + 48h`, and the line has no live request.
  - `OrderSummary` gains `String kind`.
  - Label for `AWAITING_RETURN`: "waiting for your return".
  - `receiptAvailable` is only for SALE+PAID.
- Produces: `POST /api/account/orders/{number}/exchanges {itemId: uuid, size, qty, reason}` → 201 `ExchangeView(UUID id, String orderNumber, String productName, String fromSize, String toSize, int qty, String status, Instant createdAt)`. `ExchangeService.request(userId, number, body)` checks, in this order:
  1. The order isn't the caller's → 404.
  2. Kind isn't SALE, or no DELIVERED shipment → `ConflictException("exchanges open once your order is delivered")`.
  3. `now > delivered_at + 48h` → `GoneException("the 48-hour exchange window for this order has closed")`.
  4. The item isn't in the order → 404.
  5. The size isn't XS–L, equals the item's size, or has no variant for that product → 400 `"pick a different size"`.
  6. qty not between 1 and the line's qty → 400.
  7. reason: `TextSanitizer.cleanRequired(reason, "reason", 500)` with at least 3 characters.
  8. An existing live request → 409 `"you've already asked to exchange this item"`. The unique index is the backstop: map `DuplicateKeyException` to the same 409.
  9. Rate limit `exchange`: 5 per hour per user.

  The request is inserted as REQUESTED. After commit, `ExchangeEmails` sends:
  - `exchange-ops` to `props.email().ops()`: subject `"exchange request {n}: {product} {from} → {to}"`, with customer email, reason and qty.
  - `exchange-received` to the customer: subject `"we've got your exchange request ✿"`.
- Produces: `ExchangeAdminService` (no HTTP route until Plan 4). Every method locks the request row `for update`, and a wrong current status → `ConflictException("this exchange is already {status}")`.
  - `approve(UUID requestId, String note): ExchangeView`. REQUESTED → APPROVED. In one transaction:
    - `inventory.take(newVariant, qty)`. An `OutOfStockException` propagates as 409 and nothing is written.
    - Insert the replacement order:
      - `kind='EXCHANGE'`, `exchange_of`=original, `status='AWAITING_RETURN'`, a new number from `OrderNumbers`
      - all money 0; `shipping_method`, `packaging_name`, `contact_email` and the address snapshot copied from the original
      - `idempotency_key = requestId`, `expires_at = now`
    - Insert one `order_items` row: product, name, slug and image copied; `size` = new; `unit_price_paise` and `mrp_paise` copied; the request's `qty`; `line_total_paise = 0`.
    - Set `replacement_order_id`, `decided_at` and `admin_note`.

    After commit, send `exchange-approved` to the customer, with `returnAddress` from settings, or when null the line `"reply to this email and we'll send you the return address"`. It also includes the policy reminder (original condition, tags attached, customer pays return shipping).
  - `reject(UUID requestId, String reason)`: REQUESTED → REJECTED. `reason` is required (3–300 characters) and stored in `admin_note`. After commit, send `exchange-rejected` with the reason.
  - `markReceived(UUID requestId)`: APPROVED → RECEIVED. Restock the original line's variant by qty, and turn the replacement from `AWAITING_RETURN` to `PAID` with `paid_at = now`. It can now be shipped with `ShipmentService.create`. No email; the shipping emails follow.
  - `cancelApproved(UUID requestId, String reason)`: APPROVED → CANCELLED. Restock the new size (gives back what `approve` took), and turn the replacement to `CANCELLED`. No email; the shop talks to the customer directly.

- [ ] **Step 1: Write failing tests.**
  - `InventoryServiceTest`:
    - `takeRespectsOpenHolds`: stock 2 with a hold of 2 → `take(1)` throws.
    - `restockAdds`
  - `ExchangeApiTest`. Setup: place, pay, ship, apply a DELIVERED snapshot at clock T.
    - `requestWithinWindow201`: two emails, ops and customer. The detail shows the line's `exchange.status == "REQUESTED"` and `eligible == false`.
    - `windowClosesAfter48Hours`: at T+48h+1s → 410 and no row.
    - `beforeDeliveryIs409`
    - `otherCustomersOrderIs404`
    - `itemFromAnotherOrderIs404`
    - `sameSizeIs400`
    - `unknownSizeIs400`: `"XXL"`.
    - `qtyAboveLineIs400`
    - `blankReasonIs400`
    - `secondRequestForSameLineIs409`
    - `replacementOrderCannotBeExchanged`
    - `rateLimited`
  - `ExchangeAdminServiceTest`:
    - `approveCreatesZeroRupeeReplacementAndTakesStock`: L stock −1; replacement `total_paise = 0`, kind EXCHANGE, AWAITING_RETURN, linked; approval email sent. The customer's order list shows it with "waiting for your return".
    - `approveWhenSizeSoldOutIs409AndChangesNothing`: no replacement, request still REQUESTED, stock unchanged.
    - `approveTwiceIs409`
    - `rejectStoresReasonAndEmails`
    - `markReceivedRestocksOldSizeAndReleasesReplacement`: M stock +1; replacement PAID; `ShipmentService.create(replacement)` succeeds with `declaredValuePaise` = the original unit price × qty.
    - `cancelApprovedRestocksNewSize`
    - `replacementHasNoReceipt`
- [ ] **Step 2:** Run `mvn -q test -Dtest='ExchangeApiTest,ExchangeAdminServiceTest,InventoryServiceTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces. Emails go after commit, never inside a transaction.
- [ ] **Step 4:** Run it again. Expected: PASS. Then the full `mvn -q test`. Expected: all green.
- [ ] **Step 5: Commit** `feat(exchange): size exchange requests and ₹0 replacement orders`.

---

### Task 7: Storefront: pincode check and undeliverable checkout

**Files:**
- Create: `frontend/src/lib/shipping.ts`, `frontend/src/components/product/DeliveryCheck.tsx`
- Modify: `components/product/ProductPurchase.tsx` (renders `<DeliveryCheck slug=… />` under the add-to-bag button), `components/checkout/CheckoutFlow.tsx`, `components/checkout/DeliveryStep.tsx`
- Test: `components/product/DeliveryCheck.test.tsx`, `components/checkout/DeliveryStep.test.tsx`

**Interfaces:**
- Produces: `type DeliveryCheck = { pincode: string; serviceable: boolean; options: ShippingOption[] }` and `checkDelivery(pincode: string, slug?: string): Promise<DeliveryCheck>`, which wraps `apiFetch` on `GET /api/shipping/check`.
- `DeliveryCheck` component:
  - A labelled input "check delivery to your pincode" (`inputMode="numeric"`, `maxLength=6`) and a "check" button.
  - A non-6-digit value shows "enter a valid 6-digit pincode" without fetching.
  - Serviceable: `"delivers to {pin}"` plus one line per option: `"{label} · {estimate} · {fee or 'free'}"`.
  - Not serviceable: `"we can't deliver to {pin} yet"`.
  - An `ApiError` shows its detail.
  - The last checked pincode is kept in `localStorage["daze_pincode"]` inside try/catch and pre-filled.
- Checkout: when the quote call fails with status 409 and `body.code === "UNDELIVERABLE"`, `CheckoutFlow` passes `undeliverable={pincode}` to `DeliveryStep`, which shows `"we can't deliver to {pin} yet — choose or add another address"`. The pay button stays disabled (`canPay` also requires no undeliverable state).

- [ ] **Step 1: Write failing tests.**
  - `DeliveryCheck.test.tsx`, with `fetch` mocked:
    - `shortPincodeShowsErrorWithoutFetching`
    - `serviceableShowsFees`: "standard · 7–15 business days · ₹99" and "express · faster delivery · ₹199".
    - `undeliverableShowsMessage`
    - `prefillsSavedPincode`
  - `DeliveryStep.test.tsx`: `undeliverableShowsMessageAndNoOptions`.
- [ ] **Step 2:** Run `npx vitest run src/components/product/DeliveryCheck.test.tsx src/components/checkout/DeliveryStep.test.tsx`. Expected: FAIL.
- [ ] **Step 3: Implement**, following the existing component style (lowercase copy, `Field` and `Button` from `components/ui`).
- [ ] **Step 4:** Run them again, then `npx vitest run` and `npm run lint`. Expected: PASS, lint clean.
- [ ] **Step 5: Commit** `feat(storefront): pincode delivery check and undeliverable checkout message`.

---

### Task 8: Storefront: tracking timeline and public tracking page

**Files:**
- Create: `components/orders/TrackingTimeline.tsx`, `app/track/page.tsx`, `app/track/TrackForm.tsx`
- Modify: `lib/orders.ts` (types `Tracking`, `TrackingEvent`, `TrackingView`; `OrderDetail.tracking`), `components/orders/OrderDetailView.tsx`, `components/layout/Footer.tsx` (help column link "track your order" → `/track`)
- Test: `components/orders/TrackingTimeline.test.tsx`, `app/track/TrackForm.test.tsx`; extend `components/orders/OrderDetailView.test.tsx`

**Interfaces:**
- `TrackingTimeline({ tracking }: { tracking: Tracking })` shows:
  - the status label as a pill, and the waybill (`"delhivery awb {waybill}"`)
  - the events as an ordered list, newest first, each with time (`formatDate` + time in IST), status and location
  - "shipped {date}" and "delivered {date}" when present
- `OrderDetailView`: when `order.tracking` exists, render the timeline under "delivering to" in place of the "we'll email tracking once it ships" line.
- `/track` page:
  - Heading "track your order". `TrackForm` has fields "order number" (placeholder `DZ-10001`) and "email used at checkout".
  - Submit posts to `/api/track` and renders the `TrackingTimeline`, or "packed soon — we'll email tracking once it ships" when `tracking` is null.
  - 404 shows the API's detail; 429 shows "too many tries — wait a few minutes".
  - The page is client-rendered and reads no search params.

- [ ] **Step 1: Write failing tests.**
  - `TrackingTimeline.test.tsx`:
    - `rendersEventsNewestFirst`
    - `showsWaybillAndDeliveredDate`
  - `TrackForm.test.tsx`:
    - `submitsTrimmedUppercasedNumber`: `" dz-10001 "` → body `orderNumber: "DZ-10001"`.
    - `notFoundShowsMessage`
    - `untrackedOrderShowsPackedSoon`
  - `OrderDetailView.test.tsx`: `showsTimelineWhenShipped`.
- [ ] **Step 2:** Run those test files with `npx vitest run`. Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4:** Run `npx vitest run` and `npm run lint`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(storefront): tracking timeline and public order tracking page`.

---

### Task 9: Storefront: size exchange requests

**Files:**
- Create: `components/orders/ItemExchange.tsx`, `components/orders/ExchangeDialog.tsx`
- Modify: `lib/orders.ts` (`OrderDetail.kind`, `Item.id`, `Item.exchange: ItemExchange`), `components/orders/OrderDetailView.tsx` (renders `<ItemExchange>` under each line), `app/orders/[number]/OrderPage.tsx` (reloads detail after a request)
- Test: `components/orders/ExchangeDialog.test.tsx`, `components/orders/ItemExchange.test.tsx`

**Interfaces:**
- `ItemExchange({ orderNumber, item, onRequested })` shows:
  - Eligible: a button "request a size exchange" plus `"until {deadline, IST}"`.
  - REQUESTED: "exchange requested: {from} → {to} · we'll review it shortly".
  - APPROVED: "exchange approved — please send the item back (check your email for the address)".
  - REJECTED: "exchange declined: {note}".
  - RECEIVED: "we've received your return — your new size ships soon".
  - Anything else: nothing.
- `ExchangeDialog` uses the existing `Modal`:
  - A size radio group of XS, S, M, L without the current size.
  - A qty select from 1 to the line qty, shown only when qty > 1.
  - A reason textarea (required, 500 max, character count).
  - The policy line "exchanges are for size only. the item must be unworn with tags attached, and you arrange the return shipping." links to `/policies/returns-exchanges`, using the existing policy slug from `lib/site.ts`.
  - Submit button "send request". On success it calls `onRequested` and closes. Errors show the API detail.

- [ ] **Step 1: Write failing tests.**
  - `ExchangeDialog.test.tsx`:
    - `currentSizeNotOffered`
    - `reasonRequired`: submit disabled while empty.
    - `submitsBody`: `{itemId, size: "L", qty: 1, reason}` to `/api/account/orders/DZ-10001/exchanges`.
    - `showsApiError`: a 410 detail.
  - `ItemExchange.test.tsx`:
    - `eligibleShowsButtonAndDeadline`
    - `rejectedShowsNote`
    - `ineligibleShowsNothing`
- [ ] **Step 2:** Run those test files with `npx vitest run`. Expected: FAIL.
- [ ] **Step 3: Implement.** Check the policy slug in `lib/site.ts` rather than assuming it.
- [ ] **Step 4:** Run `npx vitest run` and `npm run lint`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(storefront): request a size exchange from the order page`.

---

### Task 10: End-to-end flow, e2e routes, docs

**Files:**
- Create: `shipment/TestShippingController.java` (`@Profile("e2e")`), `frontend/e2e/shipping.spec.ts`
- Modify: `frontend/e2e/support/helpers.ts` (`buyOne(page, request, slug, size)` from the checkout spec's steps), `README.md` (Delhivery setup), `.env.example`, `docs/superpowers/plans/README.md` (Plan 3 status)
- Test: `shipment/TestShippingControllerProfileTest.java`

**Interfaces:**
- Produces e2e-only routes, which reach the API only through the storefront's test-route allowance as in Plan 2:
  - `POST /api/test/orders/{number}/ship` → `ShipmentService.create(number)`. If `shipping.pickupLocation` is null, it first sets it to `"Daze E2E"` (the e2e database only) and calls `settings.evict()`.
  - `POST /api/test/orders/{number}/tracking {status: "IN_TRANSIT"|"OUT_FOR_DELIVERY"|"DELIVERED"}` → `ShipmentTracker.apply` with a synthetic snapshot. The status type is `DL` for DELIVERED and `UD` otherwise; status strings are `"In Transit"`, `"Dispatched"` and `"Delivered"`; time is now; location `"Mumbai_Hub (Maharashtra)"`.
  - `POST /api/test/exchanges/latest/approve?email=` → `ExchangeAdminService.approve` for that customer's newest request.
- `TestShippingControllerProfileTest`: without the e2e profile, the routes are 404, like Plan 2's `TestPaymentControllerProfileTest`.
- README "Delhivery" section covers:
  - the env vars
  - registering the pickup location (warehouse) in Delhivery One, whose exact name goes in settings
  - the SQL to set `originPincode`, `pickupLocation` and `returnAddress` until Plan 4
  - running `DelhiveryStagingCheck`
  - the webhook URL `https://<render-host>/api/webhooks/delhivery/<DELHIVERY_WEBHOOK_TOKEN>`
  - the go-live list: production base URL, live token, a confirmed express service, and the portal-checked field names

- [ ] **Step 1: Write the failing e2e test** `shipping.spec.ts` → `"paid order ships, is tracked, and can be exchanged"`:
  1. `signupVerified`. On `/products/avocado-set`, fill "check delivery to your pincode" with `400050`, click "check", and expect "delivers to 400050". With no origin pincode set this shows the flat fees, which is still the serviceable path.
  2. `buyOne(page, request, "avocado-set", "M")`. Note the order number from the URL.
  3. `request.post` the ship route, then the tracking route with `IN_TRANSIT`. Reload the order page: expect "on its way" and "delhivery awb E2E" to be visible.
  4. Tracking route with `DELIVERED`. Reload: expect "delivered" and a "request a size exchange" button.
  5. Open the dialog, pick L, type a reason, "send request". Expect "exchange requested: M → L".
  6. Sign out (account page), go to `/track`, enter the order number in lowercase plus the email, and expect "delivered".
  7. Approve via the test route, reload the account orders list, and expect "waiting for your return".
- [ ] **Step 2:** Run `npx playwright test e2e/shipping.spec.ts`. Expected: FAIL at step 3, because the test routes answer 404 until `TestShippingController` exists.
- [ ] **Step 3: Implement** `TestShippingController` and its profile test, then the README, `.env.example` and roadmap updates.
- [ ] **Step 4:** Run `mvn -q test` (all green), `npx vitest run` (all green) and `npx playwright test` (all specs, including Plan 2's checkout, green).
- [ ] **Step 5: Commit** `test(e2e): ship, track and exchange flow; Delhivery setup docs`.

---

## Not in this plan

- `/api/admin/**` routes and screens for shipments, labels, pickups and the exchange queue, including the "to pack" list: Plan 4.
- Exchange photos (Cloudinary signed uploads): Plan 4.
- Per-product package presets: Plan 4, only if the client needs more than one mailer size.
- Cancelling a Delhivery shipment through the API (it isn't in the portal's API list): done in the Delhivery One dashboard. Plan 4 can add a "mark cancelled" action.
- NDR (failed-delivery) handling and RTO restocking: the shop handles these by hand from the Delhivery dashboard in v1. An RTO shows as "returning to us".
- Strict CSP: Plan 6. It needs no new browser origins for this plan, since every Delhivery call is server-side.
