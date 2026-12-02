# Delhivery setup

How the shop talks to Delhivery, and what to do when the client's account is ready. Plan 6's runbook
links here.

## Environment variables (backend only)

| Variable | What it is |
|---|---|
| `DELHIVERY_TOKEN` | API token from Delhivery One → Settings → API Setup. It's shown once, for 5 minutes. Regenerating it kills the old one straight away. |
| `DELHIVERY_BASE_URL` | `https://staging-express.delhivery.com` (default) while testing. At go-live, `https://track.delhivery.com`. |
| `DELHIVERY_WEBHOOK_TOKEN` | A long random string you make up, e.g. `openssl rand -hex 24`. Leaving it blank turns the webhook off. |

**Without a token:**
- checkout uses the flat fees (₹99 standard / ₹199 express)
- shipments can't be created
- the tracking poll does nothing

## Settings to fill in

1. In Delhivery One, register the pickup warehouse. The exact name you give it is the `pickupLocation`.
2. Enter the pickup and return details in the admin console's **settings** screen (shipping). It asks for your password or a code first, and takes effect straight away. See [admin-setup.md](admin-setup.md).

Fallback, if the console isn't available: run this against the database (Neon SQL editor), then restart the API or wait 5 minutes for the settings cache to expire.

```sql
update site_settings
set value = value || '{
  "originPincode": "411001",
  "pickupLocation": "Daze Studio",
  "returnAddress": "Dazé\n4 Studio Lane\nPune, Maharashtra 411001"
}'::jsonb
where key = 'shipping';
```

What each setting does:
- **`originPincode`** turns on live rates. While it's null, checkout uses the flat fees.
- **`pickupLocation`** is required to create shipments and book pickups.
- **`returnAddress`** goes into the exchange-approved email. While it's null, the email asks the customer to reply for the address.
- **Package size** defaults to 30 × 25 × 5 cm (`packageLengthCm`, `packageBreadthCm`, `packageHeightCm`).

## Check the API shapes before going live

Delhivery's request and response formats are in the login-gated developer portal
(`ucp.delhivery.com/developer-portal/documents`), not the public help centre. The client is written
against the commonly used B2C endpoints.

1. Read the portal's pages for these APIs:
   - pincode serviceability
   - calculate shipping cost
   - package shipment creation
   - generate shipping label
   - pickup request creation
   - shipment tracking
2. Compare them with the constants in `backend/src/main/java/com/daze/shipping/HttpDelhiveryClient.java` and the fixtures in `backend/src/test/resources/delhivery/`. Fix anything that differs, in both places.
3. Run the read-only contract check against staging:

```bash
cd backend && DELHIVERY_TOKEN=… DELHIVERY_ORIGIN_PIN=411001 mvn -q test -Dtest=DelhiveryStagingCheck
```

## Webhook (tracking push)

Ask Delhivery to send scan pushes to:

```
https://<render-host>/api/webhooks/delhivery/<DELHIVERY_WEBHOOK_TOKEN>
```

The API doesn't trust the push itself. It reads which waybills changed, then fetches their tracking from
Delhivery. Without the webhook, the 2-hourly poll still keeps tracking up to date.

## When a shipment says "delhivery didn't confirm"

When Delhivery times out or errors while creating a shipment, Delhivery may still have created it. The
shipment is marked failed with that message.

Before trying again, search Delhivery One for the order number:
- **If it's there**, open the order in the admin console and use **record an existing waybill**, pasting the waybill from Delhivery One. Creating it again could make a second waybill or be refused as a duplicate.
- **If it isn't there**, create the shipment again.

## Go-live checklist

- [ ] Live token in `DELHIVERY_TOKEN`; `DELHIVERY_BASE_URL=https://track.delhivery.com`.
- [ ] Pickup warehouse registered. `originPincode`, `pickupLocation` and `returnAddress` set.
- [ ] Field names checked against the portal; `DelhiveryStagingCheck` passes.
- [ ] Express service confirmed for the account. If Delhivery returns no express rate for a pincode, checkout offers standard only.
- [ ] Webhook registered (optional; polling covers it).
- [ ] Flat fallback fees confirmed with the client (they apply whenever Delhivery is unreachable).
