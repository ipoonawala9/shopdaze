# Deploying Dazé

The store has three parts:
- **The API** (Spring Boot), on **Render**.
- **The storefront and console** (Next.js), on **Vercel**.
- **The database** (Postgres), on **Neon**.

Shoppers only ever talk to Vercel. Vercel's server passes `/api` calls on to Render with a shared secret.

Do the steps in this order. Each one needs values from the one before. Every variable is explained in
[`.env.example`](../.env.example).

## 1. Neon (database)

1. Create a project at neon.tech. Pick the **AWS Singapore** region, the same as Render, so each query
   doesn't cross a sea. Name the database `daze`.
2. Open **Connect**. Turn **Connection pooling off**: the API keeps its own small pool of 5 connections,
   and its login sessions don't work through Neon's pooler.
3. Copy the host, user and password. The JDBC address looks like this:

   ```
   DATABASE_URL=jdbc:postgresql://ep-xxxx.ap-southeast-1.aws.neon.tech/daze?sslmode=require
   DATABASE_USERNAME=<user>
   DATABASE_PASSWORD=<password>
   ```

You don't need to create any tables. The API builds and upgrades them itself every time it starts.

The free tier gives 0.5 GB of storage. Browsing events are deleted after 180 days to stay inside it. Usage
is under **Monitoring** in Neon.

## 2. Render (API)

1. Render → **New → Blueprint** → connect the GitHub repo. Render reads [`render.yaml`](../render.yaml)
   and creates **daze-api** on the Starter plan ($7/month, 512 MB, always on) in Singapore.
2. Render asks for every value marked `sync: false`. The API won't start until all of them are real, so have
   these ready first: the Gmail app password (step 5) and the Razorpay keys (step 6, step 1 only). Generate
   the secrets on your own computer:

   ```bash
   openssl rand -hex 32        # PROXY_SECRET (the same value goes on Vercel too)
   openssl rand -hex 12        # ADMIN_PATH (the same value goes on Vercel too)
   openssl rand -base64 32     # ADMIN_TOTP_KEY (never change it later; see admin-setup.md)
   openssl rand -hex 24        # RAZORPAY_WEBHOOK_SECRET (paste the same value into Razorpay in step 6)
   ```

   Never reuse a value from this repository's code or README: they're public, and the API refuses them.

   - `FRONTEND_URL`: the Vercel address from step 3. Vercel names it after the project, so put
     `https://<project-name>.vercel.app` in now and correct it after step 3 if it differs. It must start
     with `https://`.
   - `SPRING_MAIL_PASSWORD`: the Gmail app password (step 5).
   - Razorpay (step 6), Delhivery ([delhivery-setup.md](delhivery-setup.md)), Cloudinary
     ([admin-setup.md](admin-setup.md#cloudinary)), and `ADMIN_BOOTSTRAP_EMAIL`
     ([admin-setup.md](admin-setup.md#the-first-admin)).
3. Deploy. `SPRING_PROFILES_ACTIVE=prod` is set by the blueprint. With it, the API **refuses to start**
   if a setting is still the development one, and the log names the variable to fix. Examples: email set to
   `log`, insecure cookies, a localhost database, a short `PROXY_SECRET`, an `http://` storefront address,
   or a blank Razorpay key. Test Razorpay keys are allowed but logged as a warning.
4. When the deploy shows **Live**, open `https://<render-host>/api/health`. It should say `{"status":"UP"}`.

## 3. Vercel (storefront and console)

1. Vercel → **Add New → Project** → import the repo.
   - **Root Directory**: `frontend`. Leave "include files outside the root directory" on.
   - **Framework**: Next.js (detected).
   - **Settings → Functions → Region**: Singapore (`sin1`), next to the API.
2. Environment variables (Production):

   | Variable | Value |
   |---|---|
   | `API_ORIGIN` | `https://<render-host>` |
   | `PROXY_SECRET` | the same value as on Render |
   | `ADMIN_PATH` | the same value as on Render |
   | `CLIENT_IP_HEADER` | `x-forwarded-for` |
   | `NEXT_PUBLIC_SITE_URL` | the Vercel address |

   Leave `ENABLE_TEST_ROUTES` and `NEXT_PUBLIC_PAYMENTS_MODE` **unset**. They're for automated tests only.
3. Deploy, then put the Vercel address into `FRONTEND_URL` on Render and redeploy the API. Email links and
   the console's cache refresh use it.

## 4. Cloudinary (photos and videos)

Follow [admin-setup.md → Cloudinary](admin-setup.md#cloudinary). Check SHA-1 signatures and fixed folder
mode before the first upload.

## 5. Email

Until there's a domain, email goes out from **hey.shopdaze@gmail.com** over Gmail:

1. Turn on 2-step verification on that Google account.
2. Google Account → Security → **App passwords** → create one called "Dazé".
3. Put it in `SPRING_MAIL_PASSWORD` on Render. The blueprint already fills in the host, port and username.

Gmail allows roughly 500 emails a day. Once a domain exists, Brevo on that domain is a settings change; see
step 10.

## 6. Razorpay (payments)

1. Razorpay dashboard → **Settings → API Keys** → generate **live** keys. The founder does this; never share
   the login. Put the key id and secret on Render (`RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`).
2. **Settings → Webhooks → Add**:
   - URL: `https://<render-host>/api/webhooks/razorpay`. Use the Render host, not the storefront: the
     storefront deliberately refuses webhooks.
   - Secret: the `RAZORPAY_WEBHOOK_SECRET` you generated in step 2.
   - Events: `payment.captured`, `payment.failed`, `order.paid`.
3. Redeploy the API, then place a real order of the cheapest piece and refund it from the console. This is
   on the [launch checklist](launch-checklist.md).

## 7. Courier

Delhivery today: [delhivery-setup.md](delhivery-setup.md) covers the token, pickup address, webhook and its
own go-live checklist. Blue Dart replaces it once Plan 4d lands, and gets its own setup doc then.

## 8. The first admin

[admin-setup.md → The first admin](admin-setup.md#the-first-admin): set `ADMIN_BOOTSTRAP_EMAIL`, deploy,
open the invite link the API emails to that address, enrol the authenticator, and store the recovery codes
somewhere safe and offline.

## 9. Load check

With the site live, run a short browsing load from your own computer and watch the API's memory:

```bash
brew install k6
k6 run -e BASE_URL=https://<vercel-address> scripts/k6/storefront.js
```

While it runs, open Render → daze-api → **Metrics → Memory**.

**What passing looks like:**
- k6 ends with both thresholds green: under 1% failed requests and 95% of requests under 800 ms. A few 429s
  are expected; they're the rate limits doing their job.
- Render's memory stays under about 460 MB.

The script leaves out search suggestions and "picked for you": from one computer, their per-address limits
would turn most of those calls into cheap 429s.

Locally, `bash scripts/memory-check.sh` runs the same check against the Docker image with Render's 512 MB
cap. Before launch it peaked at about 360 MB.

## 10. Later: a custom domain

When the domain is bought:

1. Add it in Vercel → Domains, and point the DNS where Vercel says.
2. Change `FRONTEND_URL` on Render and `NEXT_PUBLIC_SITE_URL` on Vercel to the new address.
3. Email: verify the domain in Brevo, then change `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`,
   `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD` and `DAZE_EMAIL_FROM` on Render to Brevo's SMTP values.
4. Razorpay: update the website address in the account settings. The webhook URL stays on the Render host.
5. Once the domain has served HTTPS for a while, it can be submitted to the HSTS preload list. That's
   optional, and hard to undo.

## Updating the site

Pushing to `main` on GitHub deploys both parts.

- **Render** waits for the GitHub checks (CI) to pass on the push before it deploys the API (`render.yaml`
  sets that). A push that fails CI never reaches the API.
- **Vercel** builds the storefront straight away. To make it wait too, turn on Vercel → the project →
  Settings → **Deployment Checks**, and require the `ci` checks before promoting to production. Until then,
  CI doesn't stop a storefront change from going live.

To undo a bad deploy, see [runbook.md](runbook.md#the-site-is-down).
