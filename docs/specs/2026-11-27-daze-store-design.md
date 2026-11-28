# Dazé Online Store: Design

Date: 27 November 2026
Status: Draft, awaiting approval

## 1. Intent and the why

Dazé ("Dazé by Disha") is a registered Indian clothing brand. It sells playful,
print-led co-ord sets, mini dresses, tops and pants, and currently sells through
Instagram (@shopdaze.in). It needs its own store where customers can browse,
search, sign up, pay and track delivery, and where the founder can run the
catalogue and orders herself from a secure admin dashboard.

This is a paid freelance build. The developer also wants it to be a strong
**Java / Spring Boot portfolio project**, which is why the backend is Java even
though Node would be lighter on the $7 server (see §4). Code quality, test
coverage and a clear security story are therefore goals in their own right.

**Success looks like:**
- A customer finds a product on Instagram, lands on the site, picks a size,
  pays with Razorpay and receives Delhivery tracking without anyone at Dazé
  touching a keyboard.
- Disha adds a new product with photos, sizes and stock from the admin dashboard
  in a few minutes, and processes orders through to a printed shipping label.
- The backend runs comfortably on Render's $7/month instance.

## 2. Goals, non-goals, anti-goals

### Goals
- Storefront: home, shop-all, shop-by-category, collection pages, product page,
  search, filter and sort, cart, checkout, order confirmation, order tracking.
- Customer accounts: signup, login, logout, email verification, forgot/reset
  password, saved addresses, order history, exchange requests, account deletion.
- Razorpay online payments (UPI, cards, netbanking, wallets).
- Delhivery: pincode serviceability, Standard vs Express shipping rates,
  shipment creation, label PDF, tracking.
- Recommendations: "you may also like", "complete the look", "customers also
  bought", personalised home row, recently viewed.
- Admin dashboard with full control of products, inventory, orders, customers,
  site content and admin users, protected to a high security standard.
- Content from the brand doc: About (signed "With love, Disha."), Contact,
  Privacy, Return & Exchange, Shipping, Terms of Service, cookie notice.
- Brand marks: ™ beside/above the logo; footer states Dazé is a registered
  company with its legal name.

### Non-goals (v1)
- Native mobile apps.
- Multi-currency or international shipping (India, INR only, per Terms).
- Returns/refund flows for customers (policy: no returns). Admin can still issue
  a manual Razorpay refund when needed.
- Coupon codes, gift cards, loyalty points, reviews/ratings, wishlists. The data
  model should not block adding them later.
- Social login (Google etc.).
- Live Instagram feed embed (needs Meta app review; we show static tiles that
  link to the profile).

### Anti-goals (would be a failure even if it "works")
- A customer is charged but no order exists, or an order is marked paid without
  a verified payment.
- Selling a size that is out of stock.
- Any admin endpoint reachable without an authenticated, 2FA-verified admin
  session, or any customer able to see another customer's data.
- The backend exceeding 512 MB and crashing during a sale.
- A generic, templated look. The site must feel like the brand: soft, playful,
  pink, editorial.

## 3. Constraints

- **Hosting:** frontend on Vercel (Cloudflare Pages as fallback); backend on
  Render Starter ($7/month, 512 MB RAM, 0.5 CPU, always on). One backend
  instance, so no distributed cache or session store is needed.
- **Monthly budget:** $7 total for the backend. Everything else must fit on
  free tiers:
  - Database: **Neon** Postgres free tier (0.5 GB storage; compute suspends
    when idle, roughly 0.5–1 s wake on first query).
  - Images: **Cloudinary** free tier (25 credits/month; on-the-fly resizing
    and WebP/AVIF).
  - Transactional email: **Resend** free tier (3,000/month, 100/day). Needs a
    verified sending domain.
- **Third-party accounts:** Razorpay and Delhivery keys arrive 28 Nov 2026. Build
  against Razorpay test mode and Delhivery staging until then.
- **Catalogue size:** 6 products at launch (Collection 1, "What's on the
  Menu?"), all at 25% off with the original price shown struck through.
- **Sizes:** XS, S, M, L (size chart in inches: bust/waist/hips 32/26/36,
  34/28/38, 36/30/40, 38/32/42).
- **Legal / tax:** Dazé is **not GST-registered** at launch. Prices are final
  INR prices with no tax line; the site never says "incl. GST". Orders get a
  plain invoice/receipt PDF (order number, legal name, items, shipping, total)
  with no GSTIN or tax breakdown. Products carry an HSN code field and order
  lines carry tax fields (zero for now), and an admin setting "GST enabled +
  GSTIN" exists but is off. Switching it on later turns the receipt into a
  proper tax invoice (CGST/SGST vs IGST by delivery state) without a data
  migration.
- **Domain:** none at launch of development; to be bought later. The app works
  on the Vercel subdomain. Until a domain exists, email goes out through the
  brand Gmail account over SMTP with an app password (Gmail limit ~500/day,
  delivered as genuine Gmail mail, so it doesn't hit DMARC spam filtering).
  Moving to Brevo on the custom domain is a configuration change behind the
  `EmailSender` interface.
- **Payments:** prepaid only (Razorpay). **No cash on delivery** in v1.
- **Launch:** next month (December 2026). Full scope in this doc ships at
  launch.

## 4. Approaches considered

| Approach | Trade-off | Decision |
|---|---|---|
| **A. Next.js storefront + admin on Vercel; Java 21 / Spring Boot 3 API on Render; recommender inside the API** | Spring Security gives a strong, well-known security base; good resume value. JVM baseline (~250–350 MB) leaves thin headroom on 512 MB, so it needs JVM tuning. | **Chosen** |
| B. Next.js + Node/TypeScript API on Render | Lightest on memory (~80 MB); one language end to end. Doesn't serve the developer's goal of a Java portfolio. | Rejected by the developer in favour of A |
| C. Next.js + Python FastAPI with scikit-learn | Strongest ML ecosystem. Python + ML libs is heavy for 512 MB; risk of OOM during checkout. | Rejected |
| D. Everything inside Next.js on Vercel | Breaks the agreed Render plan; serverless is a poor fit for payment/shipping webhooks and scheduled jobs. | Rejected |
| GraalVM native image for the Spring app | Cuts memory to ~100 MB, but Render's build machines can't compile it and some libraries break. | Rejected; plain JVM with tuning instead |

## 5. Architecture

```
Browser ──► Vercel (Next.js 15, App Router)
              │  pages, SSR/ISR for catalogue, admin UI
              │  rewrites /api/*  ──────────────────────────►  Render: Spring Boot API
              │                                                 ├─ Postgres (Neon)
              │                                                 ├─ Cloudinary (images)
              │                                                 ├─ Resend (email)
              │                                                 ├─ Razorpay (orders, webhooks, refunds)
              │                                                 └─ Delhivery (rates, shipments, tracking)
Razorpay / Delhivery webhooks ─────────────────────────────►  Render (direct)
```

**Same-origin through a proxy (my call).** The browser only ever talks to the
frontend domain. A Next.js route handler at `/api/[...path]` forwards requests to
the Render service, adding a shared proxy secret and the real client IP. The
backend rejects proxied routes without the secret, so the Render URL can't be
called directly and rate limits can't be bypassed by faking the client IP.
(This replaces plain rewrites, which can't attach the secret.) Session cookies
are then first-party (`SameSite=Lax`, `Secure`, `HttpOnly`), so CORS stays
closed and there are no third-party cookie problems. This works whether or not
the client has a custom domain. Webhooks go straight to Render.

### Backend (Spring Boot)
- Java 21, Spring Boot 3.x, Maven, virtual threads enabled.
- Spring Web, Spring Security, Spring Data JPA (Hibernate), Flyway migrations,
  Bean Validation, Spring Session JDBC (sessions stored in Postgres),
  Spring Scheduling for jobs, Bucket4j (in-memory rate limiting),
  Razorpay and Delhivery via Spring `RestClient` (Plan 2: the razorpay-java SDK was dropped — two
  endpoints plus HMAC checks don't justify OkHttp/org.json on a 512 MB box), Cloudinary Java SDK,
  Resend via REST, `java-otp`/similar for TOTP, Argon2 via Spring Security's
  `Argon2PasswordEncoder` (Bouncy Castle).
- Packaged as a Docker image. JVM flags for 512 MB:
  `-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -Xss512k -XX:ReservedCodeCacheSize=64m
  -XX:MaxMetaspaceSize=128m`, Hikari pool max 5. Target steady-state RSS ≤ 380 MB.
- Package-by-feature: `auth`, `user`, `catalog`, `search`, `cart`, `order`,
  `payment`, `shipping`, `recommendation`, `content`, `admin`, `audit`,
  `notification`, `common`.
- Health endpoint for Render; structured JSON logs with PII scrubbed.

### Frontend (Next.js)
- Next.js 15 App Router, TypeScript, Tailwind CSS, Framer Motion for scroll and
  page animations, Lenis for smooth scrolling.
- Catalogue pages use ISR (revalidated on product change via an on-demand
  revalidate call from the API), so browsing doesn't hit Render on every view.
- Cart, account, checkout and admin are client-rendered against the API.
- Admin lives in the same Next.js app under a secret path (see §8).

## 6. Data model (core tables)

- `users` (id, email unique, password_hash, full_name, phone, role
  CUSTOMER|ADMIN, email_verified_at, totp_secret_enc, mfa_enabled, status
  ACTIVE|DISABLED, failed_login_count, locked_until, created_at, deleted_at)
- `addresses` (user_id, name, phone, line1, line2, city, state, pincode,
  is_default)
- `auth_tokens` (user_id, type VERIFY_EMAIL|RESET_PASSWORD, token_hash, expires_at,
  used_at). Only the SHA-256 of the token is stored.
- `categories` (slug, name, sort_order, image): sets, tops, dresses, bottoms.
- `collections` (slug, name, description, banner): e.g. "what's on the menu?".
- `products` (slug, name, nickname e.g. "green set", description, fabric_care,
  size_fit, colour_label, colour_family[], category_id, mrp, sale_price, status
  DRAFT|ACTIVE|ARCHIVED, featured, created_at, search_vector)
- `product_collections`, `product_images` (cloudinary_public_id, alt, sort_order)
- `product_variants` (product_id, size, sku, stock, version for optimistic lock)
- `carts`, `cart_items` (server cart for logged-in users)
- `orders` (number e.g. DZ-10001, user_id, status, subtotal, discount,
  shipping_fee, total, shipping_method STANDARD|EXPRESS, packaging_name,
  address snapshot, razorpay_order_id, razorpay_payment_id, created_at)
- `order_items` (variant snapshot: name, size, price, qty)
- `payments` (provider ids, status, raw webhook payload, signature_verified)
- `shipments` (delhivery waybill, status, label_url, tracking events JSON,
  last_synced_at)
- `exchange_requests` (order_item_id, requested_size, reason, status, photos)
- `events` (anon_id, user_id, type VIEW|ADD_TO_CART|PURCHASE, product_id, ts)
- `product_similarity` (product_id, similar_product_id, score, kind
  SIMILAR|COMPLEMENT|ALSO_BOUGHT)
- `site_content` (key, json): announcement bar, hero slides, policy pages,
  about text, footer company details.
- `newsletter_subscribers` (email, consent_at)
- `audit_log` (admin_user_id, action, entity, entity_id, before/after JSON, ip,
  user_agent, ts). Append-only.
- `SPRING_SESSION` tables.

Money is stored as integer paise. Every price is computed on the server.

## 7. Feature behaviour

### Catalogue, search, filter, sort
- **Shop by category** page: big image tiles for sets, tops, dresses, bottoms,
  plus collection tiles.
- **Search:** Postgres full-text search (`tsvector` on name, nickname, colour,
  category, description) plus `pg_trgm` for typo tolerance ("lemonde set").
  Live suggestions in a search overlay after 2 characters, debounced.
- **Filters:** category, size (in stock only), colour family, price range,
  on sale. **Sort:** featured, newest, price low→high, price high→low,
  bestselling.
- Filter state lives in the URL so links are shareable.

### Product page
- Image gallery (swipe on mobile, zoom on desktop), price with MRP struck
  through and "25% off" badge, size selector with out-of-stock sizes disabled,
  size chart modal, pincode delivery check (Delhivery serviceability + estimated
  days), accordions for description / fabric & care / size & fit, add to cart.
- Recommendation rows below: "complete the look", "you may also like",
  "recently viewed".

### Cart and checkout
- Guest cart in `localStorage`; merged into the server cart on login.
- **Login is required at checkout (my call).** It keeps order history, tracking
  and exchanges tied to an account and simplifies security. Signup is
  inline in the checkout flow so it doesn't feel like a detour.
- Checkout steps: address (saved or new, pincode validated against Delhivery),
  shipping method (Standard/Express with live Delhivery rates), "name for your
  personalised packaging" (defaults to the account name), review, pay.
- **Payment flow:**
  1. API re-prices the cart, checks stock, creates the `orders` row
     (PENDING_PAYMENT) and a Razorpay Order for the exact total.
  2. Browser opens Razorpay Checkout.
  3. On success the browser posts the payment id + signature; the API verifies
     the HMAC signature with the key secret.
  4. The `payment.captured` webhook (signature verified with the webhook secret)
     is the source of truth and is handled idempotently. Whichever arrives first
     marks the order PAID.
  5. Stock is decremented atomically when the order is marked PAID, with an
     optimistic-lock check. If stock ran out in between, the order is flagged
     for admin and auto-refunded.
  6. A scheduled job expires PENDING_PAYMENT orders after 30 minutes.
- Confirmation email with order summary.

### Shipping (Delhivery)
- Standard = Delhivery Surface, Express = Delhivery Express. Rates come from
  the Delhivery charges API by pincode and package weight. Fallback flat rates
  (configurable in admin) if the API is unavailable.
- After payment the order shows in admin as "to pack". Admin clicks **create
  shipment**, which registers the shipment with Delhivery, stores the waybill,
  and fetches the label PDF to print. Admin can also schedule a pickup.
- Tracking: a scheduled job polls Delhivery tracking every 2 hours for active
  shipments, plus a webhook endpoint if Delhivery enables push. Status emails at
  shipped / out for delivery / delivered.
- Public order tracking page (order number + email) and in-account tracking.

### Exchanges (my call; the policy currently says "email us")
- In account → orders, a **request exchange** button appears for 48 hours after
  delivery. Customer picks the new size and a reason and can attach photos. The
  request shows in admin and emails hey.shopdaze@gmail.com. Admin approves or
  rejects. Policy text stays as written (customer arranges return shipping).

### Recommendations
- **Content-based "you may also like":** each product becomes a feature vector:
  category (one-hot), colour family (multi-hot), pattern tags (stripe, check,
  print, solid), price band, plus TF-IDF over description words. Similarity is
  cosine. Recomputed on any product create/update and nightly.
- **"Complete the look":** complement rules by category (top ↔ bottoms,
  dress → nothing or accessories later), ranked by colour harmony and the
  content score. Admin can pin manual pairings, which override the rules.
- **"Customers also bought":** item–item co-occurrence from paid orders and
  add-to-cart events, normalised (Jaccard). Blended into the final score with
  a weight that grows with data volume, so it fades in naturally as orders
  accumulate.
- **Personalised home row ("picked for you"):** for signed-in or returning
  users, average the vectors of recently viewed and purchased products and rank
  unseen products by similarity. New visitors get bestsellers.
- **Recently viewed:** client-side `localStorage`.
- Event collection via a small `/api/events` endpoint (anonymous id cookie,
  rate-limited, no PII). Respects cookie consent: without analytics consent only
  in-session signals are used.
- All computation runs in-process in Java. The result is a small
  `product_similarity` table, so it stays tiny in memory at any realistic
  catalogue size.

### ML pipeline (trained model)
At launch there is no interaction history to train on, so the content-based
model above serves recommendations from day one. The pipeline that learns from
real behaviour is built and running from launch, and takes over as data arrives:

1. **Collect:** `events` (view, add to cart, purchase) with weights
   1 / 3 / 5, keyed by user id or anonymous id.
2. **Train (nightly scheduled job):** an implicit-feedback matrix factorisation
   model (ALS, written in plain Java on the interaction matrix) producing user
   and product embeddings, plus the item–item co-occurrence model.
3. **Evaluate offline:** hold out each user's latest interactions and compute
   precision@k and recall@k for the new model against the content-only
   baseline. Metrics are stored in `model_runs` and shown in the admin.
4. **Publish only if better:** the new scores replace the old ones only when
   they beat the baseline and a minimum-data threshold is met (e.g. 200 users
   with ≥ 3 interactions). Otherwise the content model keeps serving.
5. **Serve:** final score = weighted blend of content, co-occurrence and ALS
   scores, with the learned weights growing as data grows.

Memory stays small: at hundreds of products and thousands of users the
matrices are a few MB, and training runs at night when traffic is low.

### Admin dashboard
- **Overview:** revenue today/7d/30d, orders by status, low-stock alerts, top
  products, conversion funnel from events.
- **Products:** create/edit/archive, drag-to-reorder images (upload straight to
  Cloudinary with signed upload params), variants and stock per size, MRP and
  sale price, categories/collections, publish/draft, manual "complete the look"
  pairings.
- **Orders:** list/filter/search, detail view, status changes, create Delhivery
  shipment, print label, refund via Razorpay (full or partial), notes.
- **Exchanges:** queue with approve/reject.
- **Customers:** list, view orders, disable account. Personal data is shown
  only to admins and every view of a customer record is audit-logged.
- **Content:** announcement bar, hero slides, category images, policy pages,
  about, footer company details, shipping fallback rates.
- **Admins:** invite admin (email invite, must set password + TOTP on first
  login), revoke, reset 2FA.
- **Audit log:** searchable, read-only.

## 8. Security

### Admin protection
- Admin UI lives at a secret path set by environment variable
  (`/{ADMIN_PATH}`, e.g. 24 random characters). Unknown paths return the normal
  404, so the admin isn't discoverable. This is defence in depth, not the
  primary control.
- Separate admin login endpoint with its own strict rate limit (5 attempts/15
  min per IP and per account), exponential lockout, and a generic error message.
- **Mandatory TOTP 2FA** for every admin (authenticator app), with one-time
  recovery codes (hashed). The TOTP secret is encrypted at rest with AES-GCM
  using a key held only in Render env vars.
- Admin sessions: 30-min idle timeout, 8-hour absolute, session id rotated at
  login and after 2FA, bound to a "MFA verified" flag checked on every
  `/api/admin/**` request by Spring Security (`hasRole('ADMIN')` +
  MFA authority).
- Step-up re-authentication (password or TOTP) for sensitive actions: refunds,
  creating/removing admins, changing content that affects payments.
- Optional IP allowlist for `/api/admin/**` via env var (off by default because
  the founder may log in from mobile data).
- Every admin write is recorded in `audit_log`. New-device admin logins trigger
  an email alert.
- `X-Robots-Tag: noindex` and `robots.txt` disallow on admin routes.

### Customer accounts and data
- Passwords: Argon2id; minimum 10 characters; checked against the Have I Been
  Pwned k-anonymity range API (only a 5-character hash prefix is sent).
- Email verification on signup; unverified users can browse and add to cart but
  must verify before the first payment.
- **Forgot password:** always responds "if that email exists, we've sent a
  link" (no account enumeration). The token is 32 random bytes, stored only as a
  hash, valid for 30 minutes, single use. Resetting invalidates all other
  sessions and sends a "your password was changed" email.
- Login rate limiting and lockout; session rotation at login; logout
  invalidates the server session.
- Ownership checks on every customer resource (orders, addresses, exchanges)
  done in the service layer, never trusted from the client. Tested.
- Card data never touches our servers (Razorpay Checkout). We store only
  Razorpay ids.
- PII minimisation: logs never contain emails, phones or addresses. Neon
  encrypts at rest; TLS everywhere.
- Account deletion in settings: anonymises the user while keeping order
  records the business must retain for tax.
- Cookie consent banner: essential cookies always on; analytics and
  recommendation-tracking cookies only after consent. Default is decline.

### Platform hardening (OWASP Top 10)
- CSRF protection on all state-changing requests (Spring Security cookie-to-
  header token); webhooks excluded and verified by signature instead.
- Strict security headers: CSP (allowing Razorpay, Cloudinary), HSTS,
  `X-Content-Type-Options`, `Referrer-Policy`, `Permissions-Policy`,
  `frame-ancestors 'none'`.
- Bean Validation on every request DTO; JPA parameterised queries only; React
  output escaping; no raw HTML from admin content except a sanitised rich-text
  subset (OWASP Java HTML Sanitizer).
- File uploads: images only, size-limited, uploaded directly to Cloudinary via
  signed params; nothing is stored on the Render disk.
- Secrets only in environment variables; no secrets in the repo; `.env.example`
  documents them.
- Dependency scanning (GitHub Dependabot + OWASP dependency-check in CI).
- Global rate limits on auth, search suggestions, events and checkout.
- Webhook replay protection (event id deduplication).

## 9. Visual design and animation

Direction: blend Kivy's editorial, lowercase minimalism with Casual Threat's
soft-pink boutique feel, in Dazé's own palette taken from the logo.

- **Palette:** bubblegum pink from the logo (≈ `#E58BB0`), deep pink accent
  (≈ `#C2457E`), cream/off-white background, near-black text. Product colours
  (green, yellow, red, peach) do the rest.
- **Type:** a soft, rounded display face for headings to echo the bubble logo,
  a clean grotesk for body, and lowercase navigation and labels like Kivy.
- **Layout:** announcement bar (e.g. "25% off collection 1 · free packaging
  personalised with your name"), transparent header over a full-bleed photo
  hero with "shop now", "the drop" product grid, shop-by-category tiles, about
  block with Disha's sign-off, Instagram tiles, "join the club" newsletter,
  footer with policies, contact, ™ and company details.
- **Logo:** the supplied "DAZÉ by Disha" artwork with a small ™ mark above it.
- **Animations:** fade-and-rise reveal on scroll, product card hover swaps to
  the second photo, smooth scrolling, slide-in cart drawer, search overlay,
  gentle page transitions. All respect `prefers-reduced-motion`.
- Mobile first: most traffic comes from Instagram on phones.

## 10. Assets

- Logo: `IMG_7629.PNG` (Drive). Size chart: `IMG_7627.PNG`.
- About 45 product/lifestyle photos across the two Drive folders, including
  HEIC files that need converting. The builder maps photos to the 6 products by
  looking at them, then asks the developer to confirm the mapping.
- Photos are compressed and uploaded to Cloudinary; originals (some 28 MB)
  are never served directly.

## 11. Testing and delivery

- Backend: JUnit 5, Spring Boot tests, Testcontainers Postgres for repository
  and integration tests; tests for every security rule (admin access without
  MFA, cross-customer access, CSRF, rate limits, reset token reuse), payment
  signature verification and webhook idempotency.
- Frontend: component tests for key UI; Playwright end-to-end for browse →
  cart → checkout (Razorpay test mode) and admin login with TOTP.
- Load check: a short k6 run against the Render instance to confirm memory stays
  under budget.
- Repo: one git repo with `backend/` and `frontend/`, GitHub Actions running
  tests and dependency scans. README covering local setup, env vars and deploy
  steps for Vercel, Render, Neon, Cloudinary and Resend.

## 12. Decided by the developer

- Stack: Next.js on Vercel (or Cloudflare) + **Java / Spring Boot** on Render.
- Backend budget: $7/month (Render Starter).
- Razorpay and Delhivery as payment and shipping providers; keys arrive
  28 Nov 2026.
- ™ mark above the logo; site states Dazé is a registered company.

## 13. Builder's calls (marked so the developer can check them)

- Same-origin `/api` proxy through Vercel rewrites.
- Neon, Cloudinary and Resend free tiers for database, images and email.
- Login required at checkout.
- In-account exchange request form.
- Server-side sessions (Spring Session JDBC) over JWTs, for instant revocation.
- Categories: sets, tops, dresses, bottoms.
- Library choices within the stack, folder structure, exact animation details.
- **Shipping price:** the brand doc says charges depend on method and location
  and are shown at checkout, so the customer pays Delhivery's live rate. Admin
  settings add an optional markup and an optional free-shipping threshold, both
  off by default. Each product gets a shipping weight (default 400 g) and a
  package size preset (admin-editable) so live rates can be calculated.
- **Stock is held at checkout:** when the Razorpay order is created, the
  ordered sizes are reserved for 15 minutes (`stock_reservations`), and the
  reservation is released when the order expires. If a payment arrives after
  expiry, it's accepted when stock is still free, otherwise it's auto-refunded
  and the customer is emailed. This removes the "charge then refund" race in
  normal use.
- **Exchange fulfilment:** exchanges are for a different size of the same
  product only (per the policy). When admin approves, the system creates a ₹0
  replacement order linked to the original, decrements stock for the new size,
  and the replacement ships through the normal Delhivery flow once admin marks
  the returned item received. Receiving the return restocks the old size.
- **Email provider and free-tier limits:** Brevo's free tier (300 emails/day)
  replaces Resend (100/day) as the default, behind an `EmailSender` interface so
  either works. Shipping emails are limited to shipped / delivered.
- **Keeping Neon's free compute in budget:** the catalogue is cached in memory
  (invalidated on admin edits); scheduled jobs first check an in-memory
  "anything active?" flag before querying, and tracking polls run only for
  shipments in transit. Database compute usage is reviewed after the first
  month.

## 14. Answered by the developer (27 Nov 2026)

- Not GST-registered: plain receipts, GST-ready data model (see §3).
- Domain later: Gmail SMTP for email in the meantime (see §3).
- Launch next month with full scope, including the trained ML pipeline.
- No cash on delivery.

## 15. Still needed (not blocking development)

- Exact legal name and registration type for the footer (e.g. "Dazé
  [Legal Name] Pvt Ltd, CIN …" or Udyam number).
- Pickup/warehouse address for Delhivery.
- Confirmation of the photo-to-product mapping.
- A Google app password for hey.shopdaze@gmail.com (needs 2-step verification
  on that account).
