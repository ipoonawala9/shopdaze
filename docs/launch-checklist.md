# Before customers arrive

Tick each box on the live site, not on a laptop. Setup steps are in [deploy.md](deploy.md).

## Accounts and keys

- [ ] Razorpay **live** keys on Render. The API log shows no "test key" warning at startup.
- [ ] Razorpay webhook added with the three events, and its recent deliveries show 200.
- [ ] Courier: live token, the pickup or warehouse address, and the webhook
      ([delhivery-setup.md → Go-live checklist](delhivery-setup.md#go-live-checklist)).
- [ ] Cloudinary: SHA-1 signatures and fixed folder mode. One photo uploaded from the console shows on the
      product page.
- [ ] Gmail app password set. An order confirmation and a password reset both arrive in the inbox, not spam.

## The shop

- [ ] Every product has its photos, sizes, stock, price and description, and is **live** in the console.
- [ ] Footer: legal name and registration (spec §15). Policies and contact details are correct.
- [ ] **One real order, end to end:**
  - pay for the cheapest piece with a real card or UPI
  - the confirmation email arrives
  - it shows in the console
  - create the shipment and print the label
  - refund it from the console
  - the refund email arrives
  - the money is back
- [ ] On a phone: home, a product, add to bag, checkout up to the payment window, sign up and sign in.

## The console

- [ ] The founder's admin account is enrolled with an authenticator app.
- [ ] Recovery codes are printed or saved offline, not on the same phone.
- [ ] `ADMIN_BOOTSTRAP_EMAIL` is removed from Render after enrolment. It's only read at startup, but it
      shouldn't linger.
- [ ] The console address (`ADMIN_PATH`) is known only to the people who need it.

## Safety nets

- [ ] GitHub → Actions: the latest `ci` and `dependency-scan` runs on `main` are green.
- [ ] Render deploys only after CI passes (the blueprint sets it). Vercel → Settings → Deployment Checks requires the `ci` checks.
- [ ] GitHub → Settings → Code security: Dependabot alerts and security updates are on.
- [ ] The k6 load check passed and Render's memory stayed under about 460 MB
      ([deploy.md § 9](deploy.md#9-load-check)).
- [ ] You know where the [runbook](runbook.md) is, and how Neon's restore works (about one day of history on
      the free tier).
- [ ] Render's notifications (deploy failed, service down) go to an inbox someone reads.
