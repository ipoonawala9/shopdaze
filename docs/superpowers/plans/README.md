# Dazé build roadmap

Spec: `docs/specs/2026-11-27-daze-store-design.md`

The spec covers six subsystems. Each gets its own plan and ends in working,
tested software. Plans are written one at a time, just before they're built,
so each can use what the previous one actually produced.

| # | Plan | Delivers | Status |
|---|------|----------|--------|
| 1 | Foundation & storefront (done, merged) | Repo, CI, Spring Boot skeleton, security baseline, customer accounts (signup, login, verify, forgot/reset), catalogue + search API with Collection 1 seeded, policy content, Next.js storefront (home, shop, categories, collections, product page, search, filter/sort), local cart drawer, account pages, cookie consent | `2026-11-27-plan-1-foundation-storefront.md` |
| 2 | Checkout & payments (done, merged) | Server cart + sync, checkout flow, stock reservations, Razorpay orders/verification/webhooks, order lifecycle + expiry job, order emails, receipt PDF (GST-ready), order history | `2026-11-28-plan-2-checkout-payments.md` (decisions in `2026-11-28-plan-2-decisions.md`) |
| 3 | Shipping & exchanges (done, merged) | Delhivery serviceability, live Standard/Express rates, shipment creation, labels, pickup, tracking poll + webhook, tracking pages, shipping emails, exchange requests + ₹0 replacement orders | `2026-11-30-plan-3-shipping-exchanges.md` (decisions in `2026-11-30-plan-3-decisions.md`; setup in `docs/delhivery-setup.md`) |
| 4 | Admin dashboard (done, merged) | Admin auth with mandatory TOTP + recovery codes, secret admin path, step-up auth, audit log, products/variants/images (Cloudinary), orders, refunds, exchanges queue, customers, site content, settings, admin invites, overview metrics | `2026-12-01-plan-4-admin-dashboard.md` (decisions in `2026-12-01-plan-4-decisions.md`; setup in `docs/admin-setup.md`) |
| 4b | Storefront refresh (done, merged) | Menu with home, categories dropdown, collections and about; transparent header over the full-screen hero; collections page (new / discount / coming soon); home shows the featured collection's products; product-card photo carousel and a full-screen product gallery; signup phone country code and pincode → city/state autofill | `2026-12-02-plan-4b-storefront-refresh.md` (decisions in `2026-12-02-plan-4b-decisions.md`; pincode data in `docs/pincodes.md`) |
| 4c | OTP sign-in | Phone OTP login — provider waits on the client's answer from GoKwik (fallback: MSG91 SMS or email OTP) | waiting on GoKwik |
| 4d | Blue Dart | Replace Delhivery: serviceability, rate card pricing, waybills, labels, pickups, tracking | waiting on the client's Blue Dart API keys |
| 5 | Recommendations & ML (done, merged) | Event collection (consent-aware), content-based similarity, complete-the-look, co-occurrence, nightly ALS training + offline evaluation + guarded publish, personalised home row, recently viewed, admin model metrics | `2026-12-04-plan-5-recommendations.md` |
| 6 | Hardening & launch (done, merged) | Strict CSP, dependency scanning, k6 memory check on Render, deploy (Render + Cloudflare/Vercel + Neon + email), README/runbook, pre-launch security review | `2026-12-05-plan-6-hardening-launch.md` (decisions in `2026-12-05-plan-6-decisions.md`; deploy steps in `docs/deploy.md`) |
