# When something goes wrong

Each section says what you'd notice, then what to do. Setup is in [deploy.md](deploy.md); console how-tos
are in [admin-setup.md](admin-setup.md).

## The site is down

**You notice:** the shop doesn't load, or every page says something went wrong.

1. Open `https://<render-host>/api/health`.
   - **No answer, or not "UP":** the API is the problem. Go to Render → daze-api → **Events** and **Logs**.
     - "refusing to start in production" means a setting is wrong, and the log lists which ones. Fix them under
       **Environment** and redeploy.
     - Out-of-memory messages: see [memory](#the-api-keeps-restarting).
     - It broke right after a deploy: **Events → the last good deploy → Rollback**.
   - **"UP", but the shop still fails:** the storefront is the problem. Go to Vercel → the project →
     **Deployments**, open the last good one, then **⋯ → Promote to Production**.
2. Check that `PROXY_SECRET` is identical on Render and Vercel. A mismatch makes every page fail while the
   API looks healthy.

A rollback doesn't undo database changes. So far every database change has only added tables and columns
or widened a rule, so an older version still runs against a newer database. Before rolling back across a
release that removed something, check its notes.

## The API keeps restarting

**You notice:** Render shows repeated restarts, or memory near 512 MB in **Metrics**.

1. Check Metrics → Memory for when it climbs: steadily (a leak) or in spikes (a burst of traffic, or the
   03:15 suggestions run).
2. A short-term fix is Render's next plan up (1 GB). The memory check in [deploy.md § 9](deploy.md#9-load-check)
   shows normal use at about 360 MB.

## The database is full or slow

**You notice:** Neon emails about storage, or pages get slow, especially the first one after a quiet spell.

- **The first page after a quiet spell is slow:** that's Neon waking up (about a second). It's normal on
  the free tier.
- **Storage near 0.5 GB:**
  1. Check Neon → **Monitoring**.
  2. Browsing events are deleted after 180 days by the nightly run. Check that it's running: in the console,
     **suggestions** should show a run every night.
  3. If it isn't enough, Neon's paid plan lifts the limit.

## A payment was taken but there's no order

**You notice:** a customer was charged, but the console shows no paid order.

1. Find the payment in the Razorpay dashboard and note its order id.
2. Check **Settings → Webhooks** in Razorpay for failed deliveries. If deliveries failed, check that the URL
   is the Render host and that the secret matches `RAZORPAY_WEBHOOK_SECRET`.
3. Razorpay retries failed webhooks for 24 hours, and the order turns paid when one gets through. A payment
   that arrives after the order expired is accepted if stock is still free, and refunded automatically with
   an email to the customer if it isn't.

## A refund or a shipment "didn't confirm"

See [admin-setup.md → Refunds that didn't confirm](admin-setup.md#refunds-that-didnt-confirm) and
[Shipments that "didn't confirm"](admin-setup.md#shipments-that-didnt-confirm).

## A secret leaked

**You notice:** a key shows up somewhere public, or a provider warns you.

Change it at the provider, put the new value in Render or Vercel, and redeploy. What each change does:

| Secret | What changing it does |
|---|---|
| `DATABASE_PASSWORD` | Reset it in Neon, then update Render. Nothing else. |
| `PROXY_SECRET` | Update **both** Render and Vercel together. The shop fails until both match. |
| `RAZORPAY_KEY_SECRET` | Regenerate the keys in Razorpay and update both key values. Checkouts in progress may fail once. |
| `RAZORPAY_WEBHOOK_SECRET` | Edit the webhook in Razorpay and update Render. |
| `DELHIVERY_TOKEN`, `DELHIVERY_WEBHOOK_TOKEN` | See [delhivery-setup.md](delhivery-setup.md). A new webhook token changes the webhook URL. |
| `CLOUDINARY_API_SECRET` | Regenerate it in Cloudinary and update Render. Uploaded photos are unaffected. |
| `SPRING_MAIL_PASSWORD` | Revoke the app password in Google and make a new one. |
| `ADMIN_PATH` | Update both sides. The console moves to the new address. Bookmarks break, sign-ins don't. |
| `ADMIN_TOTP_KEY` | **Don't change it.** It locks every admin out, and each would have to re-enrol. It only matters together with a database leak. See [admin-setup.md](admin-setup.md#never-rotate-admin_totp_key). |

After any leak, check the console's **audit log** for admin activity you don't recognise.

## Restoring the database

Neon keeps a short history of the database on the free tier (about a day; the paid plan keeps longer).

1. Neon → **Branches → Create branch** from a point in time before the problem.
2. Check the data on that branch with Neon's SQL editor.
3. To switch over, point `DATABASE_URL` on Render at the branch's host and redeploy. Orders placed after
   that point in time are not on the branch, so cross-check Razorpay for payments made since then.

## Dependabot opened a pull request, or flagged a vulnerability

Each Monday, Dependabot opens pull requests for library updates. CI runs the full test suite on each one.

- **Green:** merge it.
- **Red:** leave it and look at the failure.

A **security** alert (GitHub → Security) is more urgent. Merge its pull request, or upgrade the library by
hand, and redeploy. The weekly `dependency-scan` workflow also lists known vulnerabilities under
**Security → Code scanning**.
