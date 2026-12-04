# Admin console setup

How to turn on the admin console, sign in the first admin, and what to do when something goes wrong.
Plan 6's runbook links here.

## Environment variables

| Variable | Where | What it is |
|---|---|---|
| `ADMIN_PATH` | API **and** storefront | The secret address of the console: `https://<site>/<ADMIN_PATH>`. 16–64 characters from `A-Z a-z 0-9 _ -`, and it can't start with `admin-console`. Generate one with `openssl rand -hex 12` (24 characters). **It must be identical on the API and the storefront.** Unset or invalid, the console is off and every admin URL is the normal 404. It's an extra layer, not the lock: every admin call still needs a verified admin session. |
| `ADMIN_TOTP_KEY` | API only | Base64 of 32 random bytes: `openssl rand -base64 32`. It encrypts every admin's authenticator secret. Left blank, the console is off. A non-blank value that isn't base64 of exactly 32 bytes stops the API from starting. |
| `PROXY_SECRET` | API **and** storefront | Already used by the API proxy. The console needs it too: the storefront signs a header with it, and the console refuses to load without that header. Same value on both sides, at least 32 characters. |
| `ADMIN_IP_ALLOWLIST` | API only | Optional. Comma-separated IPs or CIDRs (v4 and v6), e.g. `203.0.113.7,2001:db8::/32`. When set, `/api/admin` answers only those addresses. Blank means no restriction. Don't set it if the founder signs in from a phone on mobile data. |
| `ADMIN_BOOTSTRAP_EMAIL` | API only | The first admin's email. Only read at startup. See below. |
| `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` | API only | Product photos and videos. See below. |

### Never rotate `ADMIN_TOTP_KEY`

Changing it makes every stored authenticator secret impossible to decrypt, so no admin can sign in. If it
must change, every admin has to re-enrol (reset their 2-step verification) afterwards. Keep a copy of the
key somewhere safe, apart from the database.

## The first admin

1. Set `ADMIN_BOOTSTRAP_EMAIL` to the founder's email, plus the variables above, and deploy.
2. On startup, if no admin exists, the API emails that address an invite link: `https://<site>/<ADMIN_PATH>/invite/<token>`. The link works once and lasts 72 hours.
3. Open the link, choose a name and a password (10 characters or more), scan the QR code with an authenticator app (or type the key), enter the 6-digit code, and save the 10 recovery codes.
4. **Remove `ADMIN_BOOTSTRAP_EMAIL`** and redeploy. It's only for the very first admin.

More admins are invited from the console's **admins** screen (it asks for the password or a code first).

## If the phone is lost

- **A recovery code:** on the verify screen choose "use a recovery code instead". Each of the 10 codes works once. The console emails the admin when one is used. After signing in, regenerate the codes from the admins screen.
- **No codes either:** another admin resets 2-step verification from the admins screen. The locked-out admin gets an emailed link to set up again.
- **The only admin is locked out:** there's nobody left to reset them in the console, and the old account can't be deleted (the audit log refers to it and can't be changed). The developer instead retires the old account in the database, freeing its email:

  ```sql
  update users set email = 'locked-out-' || id || '@invalid', status = 'DISABLED', mfa_enabled = false
  where email = 'founder@example.com' and role = 'ADMIN';
  ```

  Then set `ADMIN_BOOTSTRAP_EMAIL` to the founder's email, restart the API, and follow "The first admin" from step 2: the API emails a new invite. The old account's history stays in the audit log.

## Refunds that didn't confirm

If Razorpay doesn't answer while the console is making a refund, the refund is recorded as **pending** and
the order shows a "settle" button. Don't refund again. Open the Razorpay dashboard, find the refund for the
payment, then click **settle** on the order and choose what happened. If it went through, paste its
`rfnd_…` id. While a refund is pending, the order can't be refunded again or shipped. The orders screen's
"pending refunds" tab lists them all. Settling asks for the password or a code first.

The shop's automatic refunds (a second payment for the same order, or a size that sold out) retry by
themselves when Razorpay sends its next webhook. If one stays pending, settle it the same way. Settling it
as failed frees the amount: refund it again from the order page, or, for a second payment on a paid order,
from the Razorpay dashboard.

## Shipments that "didn't confirm"

When Delhivery times out while a shipment is being created, it may still have made one. Search Delhivery
One for the order number. If it's there, use **record an existing waybill** on the order page. If it isn't,
create the shipment again. The full procedure, and the pickup and return address settings, are in
[delhivery-setup.md](delhivery-setup.md).

## Cloudinary

Photos and videos are uploaded straight from the browser to Cloudinary using a signature the API makes.
Set `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY` and `CLOUDINARY_API_SECRET` (Settings → API Keys in
Cloudinary). The secret stays on the API. Without all three, uploads stay off.

Check these on the Cloudinary account before go-live:
- **API signatures use SHA-1** (in the account's security settings). The API signs with SHA-1; an account set to SHA-256 will reject every upload.
- **Folder mode is fixed, not dynamic.** Uploads go to a `folder` such as `daze/products`, which is what fixed folder mode means. In dynamic mode the folder isn't part of the public id and the API's checks on returned ids would fail.

## Suggestions

**suggestions** in the console menu shows the nightly model runs (03:15 India time) and has a **run now**
button. Each product has a **complete the look** panel for hand-picked pairings, up to 4. Expect "kept the
current suggestions" until 200 shoppers have each looked at 3 or more pieces. How it all works, and what's
stored for how long, is in [recommendations.md](recommendations.md).

## What the console records

Every admin write, sign-in, customer view and order view is written to the audit log (the **audit log**
screen). It can't be edited or deleted. Customer names, emails and addresses appear only in the console and
in the customer's own views, never in application logs.
