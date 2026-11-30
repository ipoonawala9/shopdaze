import { expect, test } from "@playwright/test";
import { buyOne, freshIdentity, signupVerified, testPost } from "./support/helpers";

test.beforeEach(async ({ page }) => freshIdentity(page));

test("paid order ships, is tracked, and can be exchanged", async ({ page, request }) => {
  const email = await signupVerified(page, request);

  // Product page: pincode delivery check.
  await page.goto("/products/avocado-set");
  await page.getByLabel("check delivery to your pincode").fill("400050");
  await page.getByRole("button", { name: "check", exact: true }).click();
  await expect(page.getByText("delivers to 400050")).toBeVisible();

  const number = await buyOne(page, "avocado-set", "M");

  // The shop ships it and Delhivery picks it up.
  await testPost(page, `/api/test/orders/${number}/ship`);
  await testPost(page, `/api/test/orders/${number}/tracking`, { status: "IN_TRANSIT" });
  await page.goto(`/orders/${number}`);
  await expect(page.getByText("on its way").locator("visible=true").first()).toBeVisible();
  await expect(page.getByText(/delhivery awb E2E\d+/).locator("visible=true")).toBeVisible();

  // Delivered: the exchange window opens.
  await testPost(page, `/api/test/orders/${number}/tracking`, { status: "DELIVERED" });
  await page.reload();
  await expect(page.getByText("delivered", { exact: true }).locator("visible=true").first()).toBeVisible();
  await page.getByRole("button", { name: "request a size exchange" }).click();
  const dialog = page.getByRole("dialog", { name: "request a size exchange" });
  await dialog.getByText("L", { exact: true }).click();
  await dialog.getByLabel("what's not right about the fit?").fill("a little tight at the waist");
  await dialog.getByRole("button", { name: "send request" }).click();
  await expect(page.getByText("exchange requested: M → L · we'll review it shortly")).toBeVisible();

  // Anyone with the order number and email can track it.
  await page.context().clearCookies();
  await freshIdentity(page);
  await page.goto("/track");
  await page.getByLabel("order number").fill(number.toLowerCase());
  await page.getByLabel("email used at checkout").fill(email);
  await page.getByRole("button", { name: "track", exact: true }).click();
  await expect(page.getByText("delivered", { exact: true }).locator("visible=true").first()).toBeVisible();

  // The shop approves; the customer sees the ₹0 replacement waiting for their return.
  await testPost(page, `/api/test/exchanges/latest/approve?email=${encodeURIComponent(email)}`);
  await page.goto("/login");
  await page.getByLabel("email", { exact: true }).fill(email);
  await page.getByLabel("password", { exact: true }).fill("summer-in-goa-2026");
  await page.getByRole("button", { name: "log in", exact: true }).click();
  await expect(page).toHaveURL(/\/account$/);
  await page.goto("/account/orders");
  await expect(page.getByText("waiting for your return").locator("visible=true")).toBeVisible();
});
