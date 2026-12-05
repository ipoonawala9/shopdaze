import path from "node:path";
import { expect, test } from "@playwright/test";
import { buyOne, freshIdentity, signupVerified, testPost } from "./support/helpers";
import { nextTotp } from "./support/totp";

// Must match playwright.config.ts (the same secret path is set on the API and the storefront).
const ADMIN = "/e2e-admin-0123456789abcdef";
const PASSWORD = "a-long-admin-passphrase-2026";

test("admin console stays hidden", async ({ page }) => {
  await freshIdentity(page);
  for (const hidden of ["/admin-console", "/admin-console/invite/x.txt", "/admin-console.rsc"]) {
    const res = await page.request.get(hidden, { maxRedirects: 0 });
    expect(res.status(), hidden).toBe(404);
    expect(await res.text(), hidden).not.toContain("e2e-admin-0123456789abcdef");
  }
  await page.goto("/admin-console");
  await expect(page.getByRole("heading", { name: "this page isn't on the menu" })).toBeVisible();

  // Logged out, the admin API says so through the proxy.
  expect((await page.request.get("/api/admin/me")).status()).toBe(401);
});

test("invite, enrol, build a product, ship and refund an order", async ({ page, browser }) => {
  test.setTimeout(240_000);
  const ts = Date.now();
  const adminEmail = `admin-${ts}@e2e.test`;
  const name = `e2e top ${ts}`;
  const slug = `e2e-top-${ts}`;
  const usedSteps = new Set<number>();
  await freshIdentity(page);

  // The invite, as the founder's email link would carry it.
  const invite = await testPost(page, "/api/test/admin/invite", { email: adminEmail });
  const { token } = await invite.json();
  await page.goto(`${ADMIN}/invite/${token}`);
  await page.getByLabel("your name").fill("Asha Admin");
  await page.getByLabel("choose a password").fill(PASSWORD);
  await page.getByRole("button", { name: "next" }).click();
  const keyText = await page.getByText("can't scan? enter this key:").locator("xpath=following-sibling::code").innerText();
  const secret = keyText.replace(/\s/g, "");
  await page.getByLabel("6-digit code from the app").fill(await nextTotp(secret, usedSteps));
  await page.getByRole("button", { name: "turn on 2-step verification" }).click();
  await page.getByLabel("i've saved these somewhere safe").check();
  await page.getByRole("button", { name: "continue" }).click();
  await expect(page.getByRole("heading", { name: "overview" })).toBeVisible();

  // A product: details, stock, a photo, publish.
  await page.goto(`${ADMIN}/products`);
  await page.getByRole("link", { name: "new product" }).click();
  await page.getByLabel("name", { exact: true }).fill(name);
  await page.getByLabel("category").selectOption({ label: "tops" });
  await page.getByLabel("MRP (₹)").fill("2000");
  await page.getByLabel("sale price (₹)").fill("1500");
  await page.getByRole("button", { name: "create product" }).click();
  await expect(page.getByRole("heading", { name })).toBeVisible();

  const sizeM = page.getByRole("group", { name: "size M" });
  await sizeM.getByLabel("new stock for M").fill("3");
  await sizeM.getByRole("button", { name: "save M" }).click();
  await expect(sizeM.getByText("saved")).toBeVisible();

  await page.getByLabel("add photos or videos").setInputFiles(path.join(__dirname, "fixtures", "photo.png"));
  await page.getByLabel("description for photo.png").fill("e2e photo");
  await page.getByRole("button", { name: "add photo.png" }).click();
  await expect(page.getByRole("listitem", { name: "e2e photo" })).toBeVisible();

  // A cached list page that will include the product: it isn't there while the product is a draft.
  const listing = await page.context().newPage();
  await listing.goto("/shop/tops");
  await expect(listing.getByRole("heading", { name: "tops" }).first()).toBeVisible();
  await expect(listing.getByText(name)).toHaveCount(0);

  await page.getByRole("button", { name: "publish", exact: true }).click();
  await page.getByRole("dialog").getByRole("button", { name: "publish", exact: true }).click();
  await expect(page.getByText("live", { exact: true }).first()).toBeVisible();

  // The shop shows it straight away: the API asked the storefront to refresh its cached lists.
  await listing.goto("/shop/tops");
  await expect(listing.getByText(name).first()).toBeVisible({ timeout: 5_000 });
  await listing.close();
  const shop = await page.context().newPage();
  await shop.goto(`/products/${slug}`);
  await expect(shop.getByRole("heading", { name })).toBeVisible();
  await expect(shop.getByText("₹1,500").first()).toBeVisible();
  await shop.close();

  // A shopper buys it.
  const shopperContext = await browser.newContext({ baseURL: "http://localhost:3001" });
  const shopper = await shopperContext.newPage();
  await freshIdentity(shopper);
  await signupVerified(shopper, shopper.request);
  const number = await buyOne(shopper, slug, "M");
  await shopperContext.close();

  // Pack and ship it.
  await page.goto(`${ADMIN}/orders`);
  await expect(page.getByRole("tab", { name: /to pack/, selected: true })).toBeVisible();
  await expect(page.getByRole("link", { name: number })).toBeVisible();
  await page.getByRole("link", { name: number }).click();
  await page.getByRole("button", { name: "create shipment" }).click();
  await expect(page.getByText(/E2E\d{10}/)).toBeVisible();

  // Shipped, so it has left the packing list.
  await page.goto(`${ADMIN}/orders`);
  // A fresh database has no other order to pack, so the list may be empty.
  await expect(page.getByRole("table", { name: "orders" }).or(page.getByText(/nothing to pack/))).toBeVisible();
  await expect(page.getByRole("link", { name: number })).toHaveCount(0);
  await page.goto(`${ADMIN}/orders/${number}`);

  // A partial refund needs the password again.
  await page.getByRole("button", { name: "refund", exact: true }).click();
  const refund = page.getByRole("dialog", { name: /refund/ });
  await refund.getByLabel("amount (₹)").fill("100");
  await refund.getByLabel("reason").fill("e2e partial");
  await refund.getByRole("button", { name: /^refund ₹100$/ }).click();
  const stepUp = page.getByRole("dialog", { name: "confirm it's you" });
  await stepUp.getByLabel(/your password or a code/).fill(PASSWORD);
  await stepUp.getByRole("button", { name: "confirm" }).click();
  const row = page.getByRole("listitem").filter({ hasText: "e2e partial" });
  await expect(row.getByText("₹100", { exact: true })).toBeVisible();
  await expect(row.getByText("succeeded")).toBeVisible();
  await expect(page.getByRole("heading", { name: number }).locator("..").getByText("paid", { exact: true })).toBeVisible();

  // Sign out and back in with the authenticator.
  await page.getByRole("button", { name: "sign out" }).first().click();
  await expect(page).toHaveURL(new RegExp(`${ADMIN}/login$`));
  await page.getByLabel("email").fill(adminEmail);
  await page.getByLabel("password").fill(PASSWORD);
  await page.getByRole("button", { name: "sign in" }).click();
  await expect(page).toHaveURL(new RegExp(`${ADMIN}/verify$`));
  await page.getByLabel("6-digit code").fill(await nextTotp(secret, usedSteps));
  await page.getByRole("button", { name: "verify" }).click();
  await expect(page.getByRole("heading", { name: "overview" })).toBeVisible();

  // Take it off the shop again, so runs don't pile up there.
  await page.goto(`${ADMIN}/products?q=${encodeURIComponent(name)}`);
  await page.getByRole("link", { name }).first().click();
  await page.getByRole("button", { name: "archive", exact: true }).click();
  await page.getByRole("dialog").getByRole("button", { name: "archive", exact: true }).click();
  await expect(page.getByText("archived", { exact: true }).first()).toBeVisible();

  // The audit log recorded the product.
  await page.goto(`${ADMIN}/audit?entity=product`);
  await expect(page.getByRole("table", { name: "audit log" }).getByText("product created").first()).toBeVisible();
});
