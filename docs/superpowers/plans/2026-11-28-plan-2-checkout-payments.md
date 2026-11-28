# Plan 2: Checkout & Payments Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A signed-in, email-verified shopper can turn their bag into a paid order: choose or add an address, choose standard or express delivery, set the name for their personalised packaging, and pay with Razorpay. The order is confirmed by email and appears in their account with a downloadable receipt. Stock is held while they pay and can never be oversold.

**Architecture:**
- The browser's bag stays the working copy. It is pushed to a server cart (replace, not merge) at login and when checkout starts.
- Checkout prices everything on the server and opens a `PENDING_PAYMENT` order. It reserves the sizes for 15 minutes, then creates a Razorpay order. The Razorpay HTTP call happens outside any database transaction.
- The order becomes `PAID` when either the browser's signed payment callback or Razorpay's signed webhook arrives, whichever is first. Both are idempotent.
- Stock is decremented once, at that moment. If a payment arrives after its reservation lapsed and the stock is gone, the payment is refunded automatically.
- A scheduled job expires unpaid orders and releases their reservations.

**Tech Stack:** Plan 1's stack, plus:
- OpenPDF `3.0.5` for receipts, with Noto Sans (OFL) embedded for the ₹ sign.
- Razorpay Orders and Refunds REST API, called through Spring `RestClient`.
- Razorpay Checkout.js, loaded in the browser from `https://checkout.razorpay.com/v1/checkout.js`.

**Spec:** `docs/specs/2026-11-27-daze-store-design.md` (§7 cart and checkout, §13 stock held at checkout, §8 security, §3 tax and payments)

**Deviation from spec §5 (recorded here and in the spec):** the spec lists the `razorpay-java` SDK. This plan calls Razorpay's REST API with Spring `RestClient` instead, for three reasons:
- It needs only two endpoints (create order, refund) plus signature checks, which are a few lines of HMAC.
- The SDK pulls in OkHttp and org.json, adding memory on the 512 MB box.
- `RestClient` can be tested with `MockRestServiceServer` like the breach-check client.

## Global Constraints

- Everything in Plan 1's Global Constraints still applies (Java 25, Spring Boot `4.1.3`, uuid keys, paise, ProblemDetail errors, lowercase UI copy, palette and fonts).
- **Money:** every amount is computed on the server in integer paise. Client-sent prices are never read. Razorpay amounts are paise, currency `INR`.
- **Bag limits:** at most `5` per line (`MAX_PER_LINE`) and `20` distinct lines.
- **Reservations:** the hold lasts exactly `15` minutes. An order's `expires_at` = `created_at + 15 min`.
- **No outbound calls inside transactions:** no HTTP call (Razorpay, breach check, email over SMTP) runs inside a database transaction. Use `TransactionTemplate` for the short writes either side, the way Plan 1's review fix did.
- **Prepaid only:** no cash on delivery. No card data ever reaches the server; only Razorpay ids are stored.
- **Secrets** come only from env vars: `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`. The key id reaches the browser only inside a checkout-session response. The secrets never leave the server.
- **Signatures:** every check compares with `MessageDigest.isEqual` on the hex bytes.
- **GST:** not registered. Order lines carry `hsn_code`, `tax_rate_bp` and `tax_paise` (all zero now). The receipt says "receipt", never "tax invoice", and shows no tax line.
- **Next.js 16 (Plan 1 rulings):**
  - Read `params`, `searchParams` and `useSearchParams` only inside `<Suspense>`.
  - Don't use route segment config exports.
  - Count only `:visible` elements in e2e.
- **Payment-provider allow-list for Plan 6:** the strict CSP must allow `https://checkout.razorpay.com` (script and frame) and `https://api.razorpay.com` (frame and connect).

## Review Focus

1. **Tampered bag sent from the browser** (prices edited, qty 50, an archived product, size `XXL`, an unknown slug). The server ignores sent prices, caps or rejects quantities, and refuses checkout with a 409 that lists the problem lines. Test: Task 3 `replaceIgnoresClientPricesAndClampsQuantities`, Task 4 `checkoutRefusesProblemLines`.
2. **"Pay" double-clicked, or the page reloaded mid-checkout.** The same order and Razorpay order come back, never two. Test: Task 4 `sameIdempotencyKeyReturnsSameOrder`.
3. **Webhook replayed, forged, or arriving before/after the browser callback.** The order is paid once, stock is decremented once, and one confirmation email goes out. Test: Task 6 `paidExactlyOnceWhicheverArrivesFirst`, `replayedWebhookIsIgnored`, `forgedWebhookRejected`.
4. **Two shoppers racing for the last unit of a size.** One gets the order; the other gets a 409 "only 0 left in M". Test: Task 4 `lastUnitGoesToOneShopper`.
5. **Payment landing after the 15-minute hold, when the size has since sold out; or a captured amount that doesn't match the order.** The first is refunded automatically and emailed. The second goes to `NEEDS_ATTENTION` and is never marked paid. Test: Task 6 `latePaymentWithStockGoneIsRefunded`, `amountMismatchNeedsAttention`.

---

## File structure (new or changed)

```
backend/src/main/java/com/daze/
├─ settings/   SiteSettings, SettingsService, ShippingSettings, BusinessSettings
├─ shipping/   ShippingMethod, ShippingOption, ShippingQuoter, FlatRateShippingQuoter
├─ inventory/  InventoryService, StockShortfall, OutOfStockException
├─ cart/       CartService, CartController, dto/{CartLineInput, CartView, CartLineView}
├─ order/      OrderStatus, OrderRepository (JdbcClient), OrderNumbers, OrderQueryService, OrderController,
│              ReceiptRenderer, OrderEmails, OrderExpiryJob, dto/{OrderSummary, OrderDetail}
├─ payment/    RazorpayProperties, RazorpayClient, HttpRazorpayClient, RazorpaySignatures, PaymentService,
│              RazorpayWebhookController, TestPaymentController (@Profile e2e)
├─ checkout/   CheckoutService, CheckoutController, dto/{QuoteRequest, CheckoutQuote, PlaceOrderRequest,
│              CheckoutSession, VerifyPaymentRequest}
└─ common/     (add) OutOfStock → 409 mapping in ApiExceptionHandler, ForbiddenException
backend/src/main/resources/
├─ db/migration/ V9__settings.sql, V10__orders_inventory.sql, V11__carts.sql
├─ fonts/NotoSans-Regular.ttf, fonts/NotoSans-Bold.ttf, fonts/OFL.txt
└─ templates/email/ order-confirmed.html, order-refunded.html
frontend/src/
├─ lib/        cart-sync.ts, payments.ts, orders.ts (types)
├─ components/checkout/ CheckoutFlow, BagReview, AddressStep, DeliveryStep, PackagingStep, OrderSummary, PayButton
├─ components/orders/   OrderCard, OrderDetailView, PackedForTag
└─ app/        checkout/page.tsx (replaces placeholder), orders/[number]/page.tsx, account/orders/page.tsx
frontend/e2e/checkout.spec.ts
```

---

### Task 1: Site settings and flat-rate shipping quotes

**Files:**
- Create: `db/migration/V9__settings.sql`
- Create: `settings/SettingsService.java`, `settings/ShippingSettings.java`, `settings/BusinessSettings.java`
- Create: `shipping/ShippingMethod.java`, `shipping/ShippingOption.java`, `shipping/ShippingQuoter.java`, `shipping/FlatRateShippingQuoter.java`
- Test: `shipping/FlatRateShippingQuoterTest.java`, `settings/SettingsServiceTest.java`

**Schema (V9):**
- `site_settings(key text pk check (key ~ '^[a-z0-9-]+$'), value jsonb not null, updated_at timestamptz not null default now())`
- Seeds:
  - `shipping` = `{"standardFeePaise": 9900, "expressFeePaise": 19900, "freeShippingThresholdPaise": null, "markupPaise": 0}`
  - `business` = `{"legalName": "Dazé", "registeredAddress": null, "gstEnabled": false, "gstin": null}`
- The fees are placeholders until Delhivery live rates arrive in Plan 3. The README tells the developer to confirm them with the client.

**Interfaces:**
- Produces: `record ShippingSettings(long standardFeePaise, long expressFeePaise, Long freeShippingThresholdPaise, long markupPaise)` and `record BusinessSettings(String legalName, String registeredAddress, boolean gstEnabled, String gstin)`.
- Produces: `SettingsService.shipping(): ShippingSettings` and `SettingsService.business(): BusinessSettings`. Both are read through `JsonMapper` and cached in the `settings` Caffeine cache (add the name to `CacheConfig`). Also `SettingsService.evict()` for Plan 4.
- Produces: `enum ShippingMethod { STANDARD, EXPRESS }` and `record ShippingOption(ShippingMethod method, String label, long feePaise, String estimate)`.
  - Labels: `"standard"` and `"express"`.
  - Estimates: `"7–15 business days"` for standard and `"faster delivery"` for express. The policy promises no express timeline, so none is invented.
- Produces: `interface ShippingQuoter { List<ShippingOption> options(String pincode, long subtotalPaise, int weightGrams); }`. `FlatRateShippingQuoter` is the `@Primary` implementation in this plan. Plan 3 adds a Delhivery implementation and keeps this one as its fallback.
- Fee rule: `fee = baseFee + markupPaise`. When `freeShippingThresholdPaise != null` and `subtotal >= threshold`, the standard fee is 0 (express keeps its fee). The pincode must match `^[1-9]\d{5}$`, else `BadRequestException("enter a valid 6-digit pincode")`.

- [ ] **Step 1: Write failing tests:**
  - `FlatRateShippingQuoterTest` (unit, fake `SettingsService`):
    - `defaultFees`: standard 9900, express 19900, in that order.
    - `markupAdded`: markup 1000 gives 10900 / 20900.
    - `freeStandardAboveThreshold`: threshold 200000 and subtotal 254800 gives standard 0, express 19900.
    - `badPincode`: `"012345"` gives 400.
  - `SettingsServiceTest` (integration):
    - `readsSeededSettings`: legal name `"Dazé"`, `gstEnabled=false`.
    - `cachesUntilEvicted`: an update via jdbc isn't seen until `evict()`.
- [ ] **Step 2:** Run `mvn -q test -Dtest='FlatRateShippingQuoterTest,SettingsServiceTest'`. Expected: FAIL (classes missing).
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run them again. Expected: PASS.
- [ ] **Step 5: Commit** `feat(shipping): site settings and flat-rate shipping quotes`.

---

### Task 2: Order schema, stock reservations and live availability

**Files:**
- Create: `db/migration/V10__orders_inventory.sql`
- Create: `inventory/InventoryService.java`, `inventory/StockShortfall.java`, `inventory/OutOfStockException.java`
- Modify: `catalog/ProductSearchRepository.java`, `catalog/CatalogRepository.java` (availability from the view)
- Modify: `common/ApiExceptionHandler.java` (`OutOfStockException` → 409 with a `shortfalls` property)
- Test: `inventory/InventoryServiceTest.java`, `catalog/AvailabilityTest.java`

**Schema (V10):**
- `create sequence order_number_seq start 10001`
- `orders(...)`:
  - **ids and state:** `id uuid pk`, `number text unique not null`, `user_id uuid not null references users(id)`, `status text not null check (status in ('PENDING_PAYMENT','PAID','EXPIRED','CANCELLED','REFUNDED','NEEDS_ATTENTION'))`
  - **money (all paise):** `subtotal_paise bigint`, `discount_paise bigint default 0`, `shipping_paise bigint`, `tax_paise bigint default 0`, `total_paise bigint`, plus `check (total_paise = subtotal_paise - discount_paise + shipping_paise + tax_paise)`
  - **delivery:** `shipping_method text check in ('STANDARD','EXPRESS')`, `packaging_name text not null`, `contact_email text not null`
  - **address snapshot** (columns, so they're queryable): `ship_name`, `ship_phone`, `ship_line1`, `ship_line2`, `ship_city`, `ship_state`, `ship_pincode`
  - **payment:** `idempotency_key uuid not null`, `razorpay_order_id text unique`, `razorpay_payment_id text unique`
  - **times:** `expires_at timestamptz not null`, `paid_at timestamptz`, `created_at`, `updated_at`
  - **constraint:** `unique (user_id, idempotency_key)`
- `order_items(id uuid pk, order_id uuid not null references orders on delete cascade, product_id uuid not null, variant_id uuid not null references product_variants(id), product_name text, slug text, size text, image_url text, unit_price_paise bigint, mrp_paise bigint, qty int check (qty between 1 and 5), hsn_code text, tax_rate_bp int default 0, tax_paise bigint default 0, line_total_paise bigint)`
- `stock_reservations(id uuid pk, order_id uuid not null references orders on delete cascade, variant_id uuid not null references product_variants(id), qty int not null check (qty > 0), expires_at timestamptz not null, released_at timestamptz, consumed_at timestamptz)` plus a partial index on `(variant_id) where released_at is null and consumed_at is null`
- `payments(id uuid pk, order_id uuid not null references orders, razorpay_payment_id text unique not null, amount_paise bigint, status text check in ('AUTHORIZED','CAPTURED','FAILED','REFUNDED'), method text, signature_verified boolean not null default false, source text check in ('CHECKOUT','WEBHOOK'), created_at, updated_at)`
- `refunds(id uuid pk, order_id uuid not null references orders, razorpay_payment_id text not null, razorpay_refund_id text unique, amount_paise bigint not null, reason text not null, created_at)`
- `webhook_events(event_id text pk, event text not null, received_at timestamptz not null default now(), processed_at timestamptz)`
- `create view variant_availability as select v.id as variant_id, v.product_id, v.size, v.stock - coalesce((select sum(r.qty) from stock_reservations r where r.variant_id = v.id and r.released_at is null and r.consumed_at is null and r.expires_at > now()), 0) as available from product_variants v`

**Interfaces:**
- Produces: `record StockShortfall(String slug, String size, int requested, int available)` and `OutOfStockException(List<StockShortfall>)`, which maps to 409 ProblemDetail. Its detail is `"some sizes just sold out"`, and its `shortfalls` property is the list.
- Produces: `InventoryService.available(Collection<UUID> variantIds): Map<UUID, Integer>`, read from the view.
- Produces: `InventoryService.reserve(UUID orderId, Map<UUID, Integer> qtyByVariant, Instant expiresAt)`.
  - It must be called inside a transaction.
  - It locks the variant rows with `select … from product_variants where id in (:ids) order by id for update` (fixed order, so no deadlocks).
  - It computes availability under the lock and throws `OutOfStockException` listing every short line before writing any reservation.
- Produces: `InventoryService.claimForPaidOrder(UUID orderId): boolean`.
  - It must be called inside a transaction, and locks the order's variant rows in id order.
  - For each item: `available` = stock minus active reservations of *other* orders. If every item fits, it decrements `stock`, marks this order's reservations `consumed_at = now()`, and returns `true`.
  - Otherwise it changes nothing and returns `false`.
  - This one method serves both on-time and late payments.
- Produces: `InventoryService.release(UUID orderId)`, which sets `released_at` on the order's open reservations.
- Catalogue: `sold_out`, the size filter, size facets and `ProductDetail.sizes[].inStock` all use `variant_availability.available > 0` instead of `stock > 0`.

- [ ] **Step 1: Write failing tests:**
  - `InventoryServiceTest`. Its setup inserts a throwaway `PENDING_PAYMENT` order row via jdbc for a fresh user, and restores stock to 10 afterwards.
    - `reserveReducesAvailability`: reserve 3 of avocado M → available 7.
    - `reserveRefusesShortfallAndWritesNothing`: lines {M:11, L:1} → `OutOfStockException` with one shortfall `(avocado-set, M, 11, 10)`, and no reservation rows exist for the order.
    - `expiredReservationNoLongerCounts`: insert a reservation with `expires_at` in the past → available 10.
    - `claimDecrementsAndConsumes`: reserve 2, claim → `true`, stock 8, reservation `consumed_at` set, available 8. (Claiming twice is prevented by the caller: `PaymentService` only claims under the order-row lock while the status isn't `PAID`, and Task 6 tests that.)
    - `claimFailsWhenOthersHoldTheStock`: another order reserves all 10, then claim for an order whose reservation expired → `false`, stock unchanged.
  - `AvailabilityTest`:
    - `fullyReservedSizeShowsSoldOut`: reserve all 10 of cherry-berry-top `S` → `/api/products/cherry-berry-top` has `S inStock=false`, and `/api/products?sizes=S` excludes it.
- [ ] **Step 2:** Run `mvn -q test -Dtest='InventoryServiceTest,AvailabilityTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Schema and Interfaces. After `reserve`, `release` or `claimForPaidOrder` commits, call `CatalogService.evictAll()` through `TransactionSynchronization.afterCommit`.
- [ ] **Step 4:** Run them, then the full suite `mvn -q test`. Expected: PASS (Plan 1's catalogue tests still pass).
- [ ] **Step 5: Commit** `feat(inventory): order schema, stock reservations, live availability`.

---

### Task 3: Server cart

**Files:**
- Create: `db/migration/V11__carts.sql`
- Create: `cart/CartService.java`, `cart/CartController.java`, `cart/dto/CartLineInput.java`, `cart/dto/CartView.java`, `cart/dto/CartLineView.java`
- Test: `cart/CartApiTest.java`

**Schema (V11):**
- `carts(id uuid pk, user_id uuid unique not null references users on delete cascade, updated_at timestamptz not null default now())`
- `cart_items(cart_id uuid references carts on delete cascade, variant_id uuid references product_variants(id) on delete cascade, qty int not null check (qty between 1 and 5), primary key (cart_id, variant_id))`

**Interfaces:**
- Produces: `record CartLineInput(@NotBlank @Size(max=60) String slug, @NotBlank String size, @Min(1) int qty)`. Any extra JSON fields (such as prices) are ignored.
- Produces: `record CartLineView(String slug, String name, String size, String image, long unitPrice, long mrp, int qty, int available, String problem)`, where `problem ∈ {null, "UNAVAILABLE", "SOLD_OUT", "ONLY_N_LEFT"}`:
  - `UNAVAILABLE`: the product isn't ACTIVE.
  - `SOLD_OUT`: available is 0.
  - `ONLY_N_LEFT`: qty > available > 0.
- Produces: `record CartView(List<CartLineView> lines, long subtotal, int count, boolean checkoutReady)`. `checkoutReady` = no line has a problem and there is at least one line.
- Produces: `CartService.get(UUID userId): CartView`, `CartService.replace(UUID userId, List<CartLineInput> items): CartView`, `CartService.clear(UUID userId)`.
- `replace` rules:
  - Unknown slugs and sizes outside XS–L are dropped.
  - Duplicate slug+size lines are summed.
  - qty is clamped to 5.
  - More than 20 distinct lines gives 400.
  - Archived or draft products are kept and flagged `UNAVAILABLE`, so the shopper sees why.
  - Prices always come from `products`.
- Produces endpoints (authenticated, under the existing `/api/account/**` rule):
  - `GET /api/account/cart` → `CartView`
  - `PUT /api/account/cart {items: CartLineInput[]}` → `CartView` (max request 20 items)
  - `DELETE /api/account/cart` → 204
  - Rate limit `PUT`: 60 per hour per user (in the service, via `RateLimiter`).

- [ ] **Step 1: Write failing tests** in `CartApiTest` (logged-in `TestClient`s, catalogue restored after each test):
  - `replaceThenGetRoundTrips`: PUT `[{avocado-set,M,2},{cherry-berry-top,S,1}]` → subtotal 344700, count 3, `checkoutReady=true`.
  - `replaceIgnoresClientPricesAndClampsQuantities` *(Review Focus 1)*: PUT `{slug:"avocado-set", size:"M", qty:50, salePrice:1, mrp:1}` → qty 5 and unitPrice 127400. Unknown slug `"nope"` and size `"XXL"` lines are dropped.
  - `duplicateLinesAreSummed`.
  - `archivedProductFlagged`: set lemonade-set ARCHIVED → its line has `problem="UNAVAILABLE"` and `checkoutReady=false`.
  - `lowStockFlagged`: pina-colada-pants M stock 1 and qty 3 → `problem="ONLY_N_LEFT"`, `available=1`.
  - `tooManyLines400`: 21 distinct lines → 400. (Only 24 variants exist, so the test inserts throwaway variants or repeats products across sizes.)
  - `cartIsPrivate`: user B's GET never shows A's items, and without login → 401.
- [ ] **Step 2:** Run `mvn -q test -Dtest=CartApiTest`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces, with JdbcClient reads joined to `variant_availability`.
- [ ] **Step 4:** Run it. Expected: PASS.
- [ ] **Step 5: Commit** `feat(cart): server cart with server-side pricing and problem flags`.

---

### Task 4: Checkout: quote, place order, reserve stock, create the Razorpay order

**Files:**
- Create: `payment/RazorpayProperties.java`, `payment/RazorpayClient.java`, `payment/HttpRazorpayClient.java`, `payment/RazorpaySignatures.java`
- Create: `checkout/CheckoutService.java`, `checkout/CheckoutController.java`, `checkout/dto/*`
- Create: `order/OrderStatus.java`, `order/OrderNumbers.java`, `order/OrderExpiryFlag.java`, `common/ForbiddenException.java`, `common/PaymentsUnavailableException.java`
- Modify: `config/DazeProperties.java` (nested `Razorpay`), `application.yml`, `.env.example`; test `support/TestBeans.java` (`FakeRazorpayClient`)
- Test: `payment/HttpRazorpayClientTest.java`, `payment/RazorpaySignaturesTest.java`, `checkout/CheckoutApiTest.java`

**Interfaces:**
- Produces: `record RazorpayProperties(String keyId, String keySecret, String webhookSecret)` bound under `daze.razorpay.*`.
  - Values can be blank in local dev. With blank values, `HttpRazorpayClient` throws `PaymentsUnavailableException`.
  - Test config sets `key-id: rzp_test_dummy`, `key-secret: test_key_secret`, `webhook-secret: test_webhook_secret`.
- Produces: `interface RazorpayClient`:
  - `RazorpayOrderRef createOrder(long amountPaise, String receipt, Map<String,String> notes)`, where `record RazorpayOrderRef(String id, long amountPaise)`
  - `RazorpayRefundRef refund(String paymentId, long amountPaise, String reason)`, where `record RazorpayRefundRef(String id)`
- `HttpRazorpayClient` details:
  - `POST https://api.razorpay.com/v1/orders` with basic auth `keyId:keySecret` and body `{"amount":…, "currency":"INR", "receipt":…, "notes":{…}}`.
  - `POST /v1/payments/{id}/refund` with body `{"amount":…, "notes":{"reason":…}}`.
  - 5 s connect/read timeouts. Non-2xx → `PaymentsUnavailableException`. The Razorpay error body is logged without amounts or customer data.
- Produces: `RazorpaySignatures.checkoutValid(String orderId, String paymentId, String signature, String keySecret): boolean`, i.e. HMAC-SHA256 hex of `orderId + "|" + paymentId`. Also `RazorpaySignatures.webhookValid(byte[] body, String signature, String webhookSecret): boolean`. Both use constant-time comparison and return false for null or blank input.
- Produces: `OrderNumbers.next(): String` → `"DZ-" + nextval('order_number_seq')`.
- Produces: `OrderExpiryFlag`, an in-memory `AtomicBoolean` component with `markPending()`, `isPending()` and `clear()`. It starts `true` at boot, so orders created before a restart still expire. Task 5's job reads it.
- Produces: `PaymentsUnavailableException` → 503 `"payments are temporarily unavailable — please try again shortly"`.
- Produces endpoints (authenticated):
  - `POST /api/account/checkout/quote {addressId?: uuid, pincode?: string, shippingMethod?: STANDARD|EXPRESS}` → `CheckoutQuote(CartView cart, List<ShippingOption> shippingOptions, ShippingMethod selectedMethod, long shippingFee, long total)`. The pincode comes from the saved address or the body, and the method defaults to STANDARD.
  - `POST /api/account/checkout` with body `PlaceOrderRequest`:
    - `@NotNull UUID idempotencyKey`
    - either `UUID addressId` or `AddressRequest address` (Plan 1's DTO), plus `boolean saveAddress`
    - `@NotNull ShippingMethod shippingMethod`
    - `@Size(max=40) String packagingName`
  - It returns `CheckoutSession(String orderNumber, String razorpayOrderId, long amount, String currency, String keyId, String businessName, Prefill prefill, Instant expiresAt)`, where `record Prefill(String name, String email, String contact)`.
  - `GET /api/account/checkout/{number}/session` → the same `CheckoutSession` while the order is `PENDING_PAYMENT` and not expired, else 410 `"this checkout has expired — your bag is still saved"`.
- `CheckoutService.placeOrder` rules, in this order:
  1. 10 per hour per user; over that → 429.
  2. Email verified, else `ForbiddenException("please confirm your email before paying")` → 403.
  3. If an order exists for `(user, idempotencyKey)`, return its session, creating the Razorpay order now if it had none.
  4. Load the server cart. Empty → 400 `"your bag is empty"`. If `!checkoutReady` → 409 with `cart` in the problem.
  5. Address: the saved one (owned, else 404) or the new one, validated exactly like Plan 1's `AccountService`, and saved to the book when `saveAddress`.
  6. `packagingName` → `TextSanitizer.cleanOptional(…, 40)`. It defaults to the account's first name.
  7. Quote shipping with `ShippingQuoter`.
  8. **Transaction A:** insert the order (`PENDING_PAYMENT`, `expires_at = now + 15m`) and its items with snapshots, then `InventoryService.reserve(...)`. A shortfall rolls everything back → 409.
  9. **Outside any transaction:** `RazorpayClient.createOrder(total, number, {order_number})`. On failure, run a transaction that releases the reservation and sets the order to `CANCELLED`, then return 503.
  10. **Transaction B:** store `razorpay_order_id`. Then `OrderExpiryFlag.markPending()`.
- The server cart is **not** cleared here. It's cleared only when the order is paid (Task 5).
- Security: add `/api/account/checkout/**` to the rate-limited services (as above). No new public routes.

- [ ] **Step 1: Write failing tests:**
  - `RazorpaySignaturesTest`:
    - `checkoutSignatureMatchesRazorpayFormula`: compute the expected value with `javax.crypto.Mac` in the test, then assert true; one flipped character → false; null → false.
    - `webhookSignatureOverRawBody`.
  - `HttpRazorpayClientTest` (`MockRestServiceServer`):
    - `createOrderPostsAmountInPaiseWithBasicAuth`: assert the path `/v1/orders`, the `Authorization: Basic base64("rzp_test_dummy:test_key_secret")` header, and the JSON `amount=254800`, `currency=INR`, `receipt="DZ-10001"`. The response `{"id":"order_ABC","amount":254800}` gives `id order_ABC`.
    - `serverErrorBecomesPaymentsUnavailable`.
    - `blankKeysMeanPaymentsUnavailable`.
  - `CheckoutApiTest` (`FakeRazorpayClient` records calls and can be told to fail):
    - `quoteShowsShippingAndTotal`: bag `{avocado M ×2}` → subtotal 254800, standard 9900, total 264700.
    - `unverifiedEmailIs403`.
    - `emptyBag400`.
    - `checkoutRefusesProblemLines` *(Review Focus 1)*: archive a product in the bag → 409, and the body includes `cart.lines[0].problem="UNAVAILABLE"`.
    - `placeOrderReservesAndReturnsSession`: 200, number matches `^DZ-\d{5,}$`, `razorpayOrderId` from the fake, amount 264700, `keyId rzp_test_dummy`, `prefill.email` = the account email. The DB order is `PENDING_PAYMENT` with `expires_at ≈ now+15m`, and avocado M is available at 8.
    - `packagingNameDefaultsAndIsCleaned`: omitted → the first name; `"Riya\u0007 ✿"` → `"Riya ✿"`; 41 characters → 400.
    - `sameIdempotencyKeyReturnsSameOrder` *(Review Focus 2)*: two POSTs with the same key → the same number and the same razorpayOrderId, `FakeRazorpayClient.created.size() == 1`, and a single reservation set.
    - `lastUnitGoesToOneShopper` *(Review Focus 4)*:
      - Setup: set lemonade M stock to 1, and give two verified users each a bag `{lemonade M ×1}`.
      - Fire both checkouts concurrently from two threads, starting together on a `CountDownLatch`.
      - Expect exactly one 200 and one 409, with the 409's `shortfalls[0]` = `(lemonade-set, M, 1, 0)`.
    - `razorpayFailureReleasesStock`: the fake fails → 503, the order is `CANCELLED`, avocado M is available at 10.
    - `othersAddressIs404`.
    - `sessionReturnsWhilePendingAnd410AfterExpiry`: advance `MutableClock` 16 minutes. The expiry job doesn't exist yet, so the session check uses `expires_at < now` itself.
- [ ] **Step 2:** Run `mvn -q test -Dtest='RazorpaySignaturesTest,HttpRazorpayClientTest,CheckoutApiTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces. The order rows are written with `JdbcClient` inside `TransactionTemplate` (no JPA entity for orders).
- [ ] **Step 4:** Run them, then the full suite. Expected: PASS.
- [ ] **Step 5: Commit** `feat(checkout): quote, place order with stock reservation, razorpay order`.

---

### Task 5: Order expiry job and order emails

**Files:**
- Create: `order/OrderExpiryJob.java`, `order/OrderEmails.java`
- Create: `templates/email/order-confirmed.html`, `templates/email/order-refunded.html`
- Modify: `email/EmailTemplates.java` (two methods), `DazeApplication.java` (`@EnableScheduling`)
- Test: `order/OrderExpiryJobTest.java`, `order/OrderEmailsTest.java`

**Interfaces:**
- Consumes: `OrderExpiryFlag` (created in Task 4).
- Produces: `@Scheduled(fixedDelay = 60_000, initialDelay = 30_000) OrderExpiryJob.run()`. When `OrderExpiryFlag.isPending()` is false it does nothing (no query, so idle Neon compute stays idle). Otherwise it:
  - runs `update orders set status='EXPIRED', updated_at=now() where status='PENDING_PAYMENT' and expires_at < :now returning id`
  - releases those orders' reservations
  - evicts the catalogue cache if any rows changed
  - clears the flag when no `PENDING_PAYMENT` orders remain
  - takes `Clock` for testability, and `run()` is public so tests call it directly
- Produces: `EmailTemplates.orderConfirmed(OrderEmailData d)` and `EmailTemplates.orderRefunded(OrderEmailData d, String reason)`, where `record OrderEmailData(String to, String firstName, String orderNumber, String packagingName, List<Line> lines, long subtotal, long shipping, long total, String addressBlock, String orderUrl)` and `record Line(String name, String size, int qty, long lineTotal)`.
  - Order confirmed: subject `"your dazé order DZ-10001 is confirmed ✿"`. The body includes the packaging-name line `"we'll pack it with “Riya” on it"`, a lines table, totals, the address, a "view your order" link (`${frontendUrl}/orders/{number}`) and the 7–15 business days note.
  - Order refunded: subject `"we've refunded your dazé order DZ-10001"`. The body explains the reason, the full refund amount, that banks take 5–7 business days, and a contact line.
- Produces: `OrderEmails.sendConfirmed(UUID orderId)` and `OrderEmails.sendRefunded(UUID orderId, String reason)`. They load the order and send through `EmailSender` (async under SMTP). Task 6 calls them after a payment commits.

- [ ] **Step 1: Write failing tests:**
  - `OrderExpiryJobTest`:
    - `expiresOverdueOrdersAndReleasesStock`: place an order, advance the clock 16 minutes, `run()` → status EXPIRED and available back to 10.
    - `leavesFreshOrdersAlone`.
    - `idleWhenNothingPending`: after a `run()` that clears the flag, a second `run()` issues no SQL (spy on `JdbcClient` or count via a `DataSource` proxy listener).
    - `markPendingWakesItUp`: `OrderExpiryFlag.markPending()` makes the next `run()` query again.
  - `OrderEmailsTest`:
    - `confirmationHasItemsTotalsAndPackagingName`: for an order placed via the Task 4 API (it needn't be paid to render the email), the captured email HTML contains `DZ-`, `Avocado Set`, `size M`, `₹2,647`, `“Riya”`, and `/orders/DZ-`.
    - `refundEmailHasAmountAndReason`.
    - `htmlEscapesUserText`: packaging name `<b>x</b>` appears escaped.
- [ ] **Step 2:** Run `mvn -q test -Dtest='OrderExpiryJobTest,OrderEmailsTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces. Money in emails is formatted `₹2,647` (Indian grouping, no decimals), matching the frontend.
- [ ] **Step 4:** Run them, then the full suite. Expected: PASS.
- [ ] **Step 5: Commit** `feat(orders): expiry job and order emails`.

---

### Task 6: Payment confirmation: browser callback, webhook, late payments and refunds

**Files:**
- Create: `payment/PaymentService.java`, `payment/RazorpayWebhookController.java`, `payment/TestPaymentController.java`
- Modify: `checkout/CheckoutController.java` (verify endpoint)
- Test: `payment/PaymentFlowTest.java`, `payment/RazorpayWebhookTest.java`, `payment/TestPaymentControllerProfileTest.java`

**Interfaces:**
- Produces: `POST /api/account/checkout/{number}/verify {razorpayOrderId, razorpayPaymentId, razorpaySignature}` → `record PaymentConfirmation(String orderNumber, String status)`.
  - Not the caller's order → 404.
  - `razorpayOrderId` ≠ the order's id → 400.
  - Bad signature → 400 `"we couldn't confirm that payment — if you were charged, it will be refunded automatically"`.
  - Then `PaymentService.confirm(orderId, paymentId, null, CHECKOUT)`.
- Produces: `POST /api/webhooks/razorpay`.
  - The raw body is read as `byte[]` (max 64 KB, else 413).
  - Header `X-Razorpay-Signature` is checked with `webhookValid`; failure → 400 and nothing is stored.
  - Header `X-Razorpay-Event-Id`: `insert into webhook_events … on conflict do nothing`. A duplicate → 200 with no processing.
  - Events:
    - `payment.captured` and `order.paid` → find the order by `payload.payment.entity.order_id`, then `PaymentService.confirm(orderId, payment.id, payment.amount, WEBHOOK)`.
    - `payment.failed` → upsert the `payments` row with FAILED; the order stays pending so the shopper can retry.
    - Unknown events → 200.
  - Processing errors → 500, so Razorpay retries, and `processed_at` stays null.
  - It needs no session, no CSRF and no proxy secret (Plan 1 already exempts `/api/webhooks/**` from both).
- Produces: `PaymentService.confirm(UUID orderId, String razorpayPaymentId, Long amountPaise, Source source): ConfirmResult`, with `ConfirmResult ∈ {PAID, ALREADY_PAID, REFUNDED, NEEDS_ATTENTION}`. Algorithm:
  ```
  tx:
    lock order row (select … for update)
    if status == PAID:
        if razorpay_payment_id == paymentId -> upsert payment row (mark CAPTURED if source=WEBHOOK); return ALREADY_PAID
        else -> second payment for a paid order: record payment, schedule refund(paymentId, amount, "duplicate payment"); return REFUNDED
    if amountPaise != null && amountPaise != total -> status = NEEDS_ATTENTION, record payment; return NEEDS_ATTENTION
    if status in (PENDING_PAYMENT, EXPIRED, CANCELLED):
        if InventoryService.claimForPaidOrder(orderId):
            status = PAID, paid_at = now, razorpay_payment_id = paymentId
            upsert payment (AUTHORIZED for CHECKOUT, CAPTURED for WEBHOOK; signature_verified = true)
            products.sold_count += qty for each item
            CartService.clear(user)            -- same tx
            after commit: OrderEmails.sendConfirmed(orderId), CatalogService.evictAll()
            return PAID
        else:
            status = NEEDS_ATTENTION, record payment, release this order's reservations
            after commit: refund(paymentId, total, "sold out before payment completed") -> on success tx: insert refunds row, status = REFUNDED; OrderEmails.sendRefunded(orderId, reason)
            return REFUNDED
    if status in (REFUNDED, NEEDS_ATTENTION) -> record payment only; return current state
  ```
  - Refund calls happen **after** the transaction commits, never inside it.
  - If a refund call fails, the order stays `NEEDS_ATTENTION` and an ERROR log names the order number (no customer data). Plan 4's admin surfaces it.
- Produces (profile `e2e` only): `POST /api/test/payments/{number}/simulate` → `{razorpayOrderId, razorpayPaymentId, razorpaySignature}`, signed with the configured key secret. This lets the e2e test pay without the Razorpay modal.

- [ ] **Step 1: Write failing tests:**
  - `PaymentFlowTest`:
    - `verifyMarksPaidDecrementsStockClearsCart`: place an order for `{avocado M ×2}`, then verify with a correct signature (computed in the test with `test_key_secret`) → status `PAID`, avocado M stock 8 and available 8, `sold_count` +2, the server cart is empty, and one "order confirmed" email is captured.
    - `badSignature400AndNotPaid`.
    - `verifyOthersOrder404`.
    - `paidExactlyOnceWhicheverArrivesFirst` *(Review Focus 3)*:
      - Case A: verify, then the webhook `payment.captured` for the same payment.
      - Case B: the webhook first, then verify.
      - In both: status PAID, stock decremented once (8), one confirmation email, and the payment row ends CAPTURED.
    - `secondPaymentForPaidOrderIsRefunded`: after PAID, a webhook for a different payment id on the same Razorpay order → `FakeRazorpayClient.refunds` has that payment, and the order stays PAID.
    - `latePaymentWithStockStillFreeIsAccepted`: advance the clock 16 minutes (reservation lapsed), then verify → PAID.
    - `latePaymentWithStockGoneIsRefunded` *(Review Focus 5)*: the reservation lapses, another user's order then takes all stock of that size, then the first order is verified → the fake records a refund for the full total, the order is `REFUNDED` with a `refunds` row, an "order refunded" email is captured, and stock is unchanged by the late order.
    - `amountMismatchNeedsAttention` *(Review Focus 5)*: a webhook with `amount = total - 100` → `NEEDS_ATTENTION`, not paid, and stock unchanged.
    - `refundFailureLeavesNeedsAttention`.
  - `RazorpayWebhookTest`:
    - `forgedWebhookRejected` *(Review Focus 3)*: wrong signature → 400, and no `webhook_events` row.
    - `replayedWebhookIsIgnored` *(Review Focus 3)*: the same event id twice → the second is 200 with no state change; spy on `PaymentService` to confirm it was called once.
    - `paymentFailedRecordedOrderStillPending`.
    - `unknownEventIs200`.
    - `oversizeBody413`.
    - `noProxySecretNeeded`: a request without `X-Daze-Proxy-Secret` but with a valid signature → 200.
  - `TestPaymentControllerProfileTest.notRegisteredOutsideE2eProfile`.
- [ ] **Step 2:** Run `mvn -q test -Dtest='PaymentFlowTest,RazorpayWebhookTest,TestPaymentControllerProfileTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the algorithm. Webhook JSON is parsed with `JsonMapper.readTree`, and only the fields named above are read.
- [ ] **Step 4:** Run them, then the full suite. Expected: PASS.
- [ ] **Step 5: Commit** `feat(payments): verify callback, signed webhook, idempotent confirmation, late-payment refunds`.

---

### Task 7: Order history API and receipt PDF

**Files:**
- Create: `order/OrderQueryService.java`, `order/OrderController.java`, `order/ReceiptRenderer.java`, `order/dto/OrderSummary.java`, `order/dto/OrderDetail.java`
- Create: `resources/fonts/NotoSans-Regular.ttf`, `NotoSans-Bold.ttf`, `OFL.txt` (from `github.com/notofonts/notofonts.github.io`, `fonts/NotoSans/hinted/ttf/`)
- Modify: `pom.xml` (`com.github.librepdf:openpdf:3.0.5`)
- Test: `order/OrderApiTest.java`, `order/ReceiptRendererTest.java`

**Interfaces:**
- Produces: `record OrderSummary(String number, String status, String statusLabel, Instant createdAt, long total, int itemCount, String firstImage)`.
  - Labels: PENDING_PAYMENT `"awaiting payment"`, PAID `"confirmed"`, REFUNDED `"refunded"`, NEEDS_ATTENTION `"we're looking into it"`.
- Produces: `record OrderDetail(String number, String status, String statusLabel, Instant createdAt, Instant paidAt, List<Item> items, long subtotal, long shipping, long total, String shippingMethod, String packagingName, Address shipTo, boolean receiptAvailable, boolean canRetryPayment)`, where `record Item(String slug, String name, String size, String image, int qty, long unitPrice, long lineTotal)`.
  - `canRetryPayment` = PENDING_PAYMENT and not expired.
- Produces endpoints (authenticated):
  - `GET /api/account/orders` → `List<OrderSummary>`, newest first. It excludes `EXPIRED` and `CANCELLED` (never paid, nothing to show).
  - `GET /api/account/orders/{number}` → `OrderDetail`. Another user's order or a malformed number → 404.
  - `GET /api/account/orders/{number}/receipt.pdf` → only for PAID or REFUNDED, else 404. The response is `Content-Type: application/pdf` with `Content-Disposition: attachment; filename="daze-receipt-DZ-10001.pdf"` and `Cache-Control: private, no-store`.
- Produces: `ReceiptRenderer.render(OrderDetail order, BusinessSettings business, String contactEmail): byte[]`. OpenPDF, A4, Noto Sans embedded, containing:
  - a header `"Dazé"` with `™`
  - `business.legalName()` and `registeredAddress` when set
  - the title `"receipt"`, plus the order number, the order date (Asia/Kolkata, `27 Nov 2026`) and the payment reference (the Razorpay payment id)
  - "ship to" and "packed for" blocks
  - an item table (item, size, qty, price, total)
  - subtotal, shipping and total lines, with `"prices are inclusive of all charges"`
  - the footer `"thank you for shopping with dazé · hey.shopdaze@gmail.com"`
  - When `gstEnabled` is false (always in this plan), no GSTIN and no tax rows appear. When it's true, the renderer throws `UnsupportedOperationException("GST invoices arrive with GST registration")`, so the switch can't silently produce an invalid invoice.

- [ ] **Step 1: Write failing tests:**
  - `OrderApiTest`:
    - `listShowsPaidOrdersNewestFirstAndHidesExpired`.
    - `detailMatchesOrder`: items, totals, `packagingName`, `shipTo`, `receiptAvailable=true` after payment.
    - `othersOrder404`.
    - `receiptPdfForPaidOrder`: 200, `application/pdf`, the body starts with `%PDF-`, plus the attachment filename.
    - `receiptNotAvailableWhilePending404`.
  - `ReceiptRendererTest`:
    - `containsOrderNumberRupeeAmountsAndNoTaxLine`: extract the text with OpenPDF's `PdfTextExtractor`. It contains `DZ-10001`, `₹2,647`, `Avocado Set`, `receipt`, and doesn't contain `GST` or `tax invoice`.
    - `gstEnabledIsRefused`.
- [ ] **Step 2:** Run `mvn -q test -Dtest='OrderApiTest,ReceiptRendererTest'`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces. Download the two fonts and OFL.txt with `curl -L` into `src/main/resources/fonts/`, and confirm `file` reports TrueType.
- [ ] **Step 4:** Run them, then `mvn -q verify`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(orders): order history api and pdf receipts`.

---

### Task 8: Frontend: bag sync and the checkout flow

Invoke the `frontend-design` skill before writing UI in this task and Task 9.

**Files:**
- Create: `src/lib/cart-sync.ts`, `src/lib/payments.ts`, `src/lib/orders.ts`
- Create: `src/components/checkout/{CheckoutFlow, BagReview, AddressStep, DeliveryStep, PackagingStep, OrderSummary, PayButton}.tsx`
- Modify: `src/app/checkout/page.tsx` (replace the placeholder), `src/components/auth/AuthForm.tsx` (sync after login), `src/lib/cart-store.ts` (add `replaceAll(items)`)
- Test: `src/lib/cart-sync.test.ts`, `src/lib/payments.test.ts`, `src/components/checkout/BagReview.test.tsx`, `src/components/checkout/PackagingStep.test.tsx`, `src/components/checkout/PayButton.test.tsx`

**Interfaces:**
- Consumes: the Task 3 cart API, the Task 4 checkout API, the Task 6 verify endpoint, Plan 1's `useCart`, `apiFetch`, `useAuth`, `RequireAuth`, `AddressForm`, `Field`, `VerifyBanner` and `formatPaise`.
- Produces: `cart-sync.ts`:
  - `unionCarts(local: CartItem[], server: CartLineView[]): CartLineInput[]`: same slug+size → max qty (not the sum, so repeated syncs are idempotent), capped at 5.
  - `syncAfterLogin(): Promise<void>`: GET the server cart, union it with local, PUT the result, then `useCart.replaceAll` from the response.
  - `pushBagForCheckout(): Promise<CartView>`: PUT the local bag (server = local), then `replaceAll` from the response, so corrections such as clamps and dropped lines show in the drawer too.
- Produces: `payments.ts`:
  - `type PaymentResult = { razorpayOrderId; razorpayPaymentId; razorpaySignature }`
  - `launchPayment(session: CheckoutSession, opts: { onDismiss(): void }): Promise<PaymentResult>`.
  - With `process.env.NEXT_PUBLIC_PAYMENTS_MODE === "fake"` it calls `POST /api/test/payments/{number}/simulate` and resolves. That branch is dead-code-eliminated in normal builds.
  - Otherwise it loads `https://checkout.razorpay.com/v1/checkout.js` once (a `<script>` tag with a promise cache) and opens `new Razorpay({...})` with:
    - `key`, `amount`, `currency`, `order_id`, `name: "Dazé"`, `description: "order {number}"`, `prefill` and `theme: { color: "#C2457E" }`
    - `handler` → resolve
    - `modal.ondismiss` → `opts.onDismiss`
    - `rzp.on("payment.failed")` → reject with `ApiError`-like `{ detail: "payment didn't go through — no money was taken. try again or use another method." }`
- Produces: `/checkout` (client, `RequireAuth`), a single page in this order:
  1. **Bag review.** `pushBagForCheckout()` runs on mount. Problem lines show inline ("sold out", "only 1 left — we've set it to 1", "no longer available — remove"). Pay stays disabled until `checkoutReady`.
  2. **Address.** A radio list of saved addresses with the default preselected, plus "use a new address", which shows `AddressForm` inline with a "save to my address book" checkbox (on by default).
  3. **Delivery.** Radio options from `POST /quote` with fees. Choosing an address re-quotes.
  4. **Packaging name.** `Field` labelled `"name for your packaging"`, defaulting to the first name, max 40, with a live preview using the Plan 1 `NameTag` look in static mode (shows exactly what we'll write on the parcel).
  5. **Summary and pay.** Subtotal, delivery, total and the `PayButton` (`"pay ₹2,647"`).
- If `me.emailVerified === false`, the page shows `VerifyBanner` above everything and the pay button reads "confirm your email to pay" (disabled).
- `PayButton` flow:
  - One `idempotencyKey` (`crypto.randomUUID()`) per checkout attempt, kept in `sessionStorage` under `daze_checkout_key` until success, so a reload or double click reuses it.
  - Then `POST /api/account/checkout` → `launchPayment` → `POST …/verify` → `useCart.clear()`, clear the key, `router.push("/orders/{number}?new=1")`.
  - On dismiss it shows "payment not completed — we're holding your sizes for 15 minutes", with the button re-enabled; a retry reuses the same order via `GET …/session`.
  - A 409 re-runs `pushBagForCheckout()` and shows the shortfalls. A 503 shows the API's detail.
- `AuthForm`: after a successful login or signup, call `syncAfterLogin()` before navigating. Failures are swallowed (never block login).

- [ ] **Step 1: Write failing tests:**
  - `cart-sync.test.ts`: `unionCarts` takes the max, not the sum (`local M×2` + `server M×3` → 3); caps at 5; keeps lines unique to either side.
  - `payments.test.ts`: with `NEXT_PUBLIC_PAYMENTS_MODE=fake` (via `vi.stubEnv` and a dynamic import), `launchPayment` POSTs to `/api/test/payments/DZ-10001/simulate` and resolves with its body. In real mode, it appends one script tag even when called twice.
  - `BagReview.test.tsx`: a line with `problem:"ONLY_N_LEFT", available:1` shows "only 1 left"; `checkoutReady=false` → the `onReadyChange(false)` callback.
  - `PackagingStep.test.tsx`: defaults to the first name; typing updates the tag preview; more than 40 characters can't be typed (`maxLength`).
  - `PayButton.test.tsx` (`launchPayment` mocked):
    - a successful flow posts the checkout once with an idempotency key, verifies, clears the cart and routes to `/orders/DZ-10001?new=1`
    - a double click sends one checkout request
    - dismissing shows the holding message
- [ ] **Step 2:** Run `cd frontend && npm test`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run `npm test && npm run lint && npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(checkout-ui): bag sync and checkout flow with razorpay`.

---

### Task 9: Frontend: order confirmation, order history, receipts, and e2e checkout

**Files:**
- Create: `src/app/orders/[number]/page.tsx`, `src/app/account/orders/page.tsx`
- Create: `src/components/orders/{OrderCard, OrderDetailView, PackedForTag}.tsx`
- Modify: `src/components/account/AccountNav.tsx` (add "orders" first), `playwright.config.ts` (storefront env `NEXT_PUBLIC_PAYMENTS_MODE=fake`), `.github/workflows/ci.yml` (nothing new beyond the env)
- Create: `frontend/e2e/checkout.spec.ts`
- Test: `src/components/orders/OrderDetailView.test.tsx`, `src/components/orders/OrderCard.test.tsx`

**Interfaces:**
- Consumes: the Task 7 order API, and Task 4's `GET …/session` for "complete payment".
- `/orders/[number]` (client, `RequireAuth`, the number read inside `<Suspense>`):
  - With `?new=1`, a celebratory header: `"thank you, {first name}!"`, `"order DZ-10001 is confirmed"`, and a static `PackedForTag` showing the order's packaging name (the hero's name tag, now with *their* name, the payoff of the brand signature).
  - Then `OrderDetailView`: items, delivery address, method, totals, and a "download receipt" link (`/api/account/orders/{number}/receipt.pdf`, plain `<a download>`, which works through the proxy because the session cookie is first-party).
  - `canRetryPayment` → a "complete payment" button that reuses `launchPayment` with `GET …/session`.
  - Status `REFUNDED` / `NEEDS_ATTENTION` → a blush note explaining it, with the contact email.
- `/account/orders`: a list of `OrderCard`s (number, date `27 nov 2026`, status label, total, first image), or the empty state "no orders yet — the menu's open", linking to `/shop`.
- `PackedForTag`: a static variant of Plan 1's `NameTag` (same paper-tag styling) that takes `name: string`. Extract the shared tag markup so `NameTag` and `PackedForTag` render one component.

- [ ] **Step 1: Write failing tests:**
  - `OrderDetailView.test.tsx`: shows `DZ-10001`, the `₹2,647` total, `“Riya”` in the tag, and a receipt link with the right href when `receiptAvailable`; no receipt link and a "complete payment" button when `canRetryPayment`.
  - `OrderCard.test.tsx`: shows the status label and links to `/orders/DZ-10001`.
- [ ] **Step 2:** Run `npm test`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run `npm test && npm run lint && npm run build`. Expected: PASS.
- [ ] **Step 5: Write** `e2e/checkout.spec.ts`, test `bag to paid order with receipt`:
  1. Sign up and verify the email (Plan 1 helpers).
  2. Add avocado set M and cherry berry top S.
  3. Open the bag and click checkout. The `/checkout` bag review shows both lines, and the total includes `₹99` delivery.
  4. Add a new address (Mumbai, Maharashtra, 400050) and choose express (`₹199`).
  5. Set the packaging name to "Riya", then pay. Fake mode simulates and verifies.
  6. The URL is `/orders/DZ-\d+`, "thank you" and "Riya" are visible, and the bag badge shows 0.
  7. `/account/orders` lists the order as "confirmed".
  8. `request.get(receiptHref)` returns `application/pdf`.

  Sold-out and race cases are covered by the backend tests (`AvailabilityTest`, `lastUnitGoesToOneShopper`); e2e stays a single happy path so it can run repeatedly on one database.
- [ ] **Step 6:** Run `npx playwright test`. Expected: all Plan 1 specs plus `checkout.spec.ts` pass.
- [ ] **Step 7: Commit** `feat(orders-ui): confirmation, order history, receipts; e2e checkout`.

---

## Self-review notes

**Spec coverage:**
- §7 cart and checkout: login required, the checkout steps, the packaging name, the payment flow (steps 1–6 including idempotent webhook and auto-refund) and the confirmation email.
- §13: the 15-minute stock hold and payments arriving after expiry.
- §3: GST-ready fields and a receipt that isn't a tax invoice.
- §8: amounts computed on the server, signatures checked in constant time, no card data, ownership checks, rate limits.
- §2: order history.

**Deferred to later plans:**
- Delhivery live rates and serviceability (Plan 3 swaps the `ShippingQuoter`).
- Admin views of orders, refunds and `NEEDS_ATTENTION` (Plan 4).
- CSP entries for Razorpay (Plan 6).

**Before going live with real money,** the developer must:
- turn on **auto-capture** in the Razorpay dashboard
- add the webhook URL `https://<api-host>/api/webhooks/razorpay` with the events `payment.captured`, `order.paid` and `payment.failed`, and set its secret as `RAZORPAY_WEBHOOK_SECRET`

These steps go in the README (Plan 6 runbook).
