import { expect, test } from "@playwright/test";
import { freshIdentity, signupVerified } from "./support/helpers";

test.beforeEach(async ({ page }) => freshIdentity(page));

async function addToBag(page: import("@playwright/test").Page, slug: string, size: string) {
  await page.goto(`/products/${slug}`);
  await page.getByRole("radio", { name: size, exact: true }).click();
  await page.getByRole("button", { name: "add to bag" }).click();
  await expect(page.getByRole("dialog", { name: /your bag/ })).toBeVisible();
}

test("bag to paid order with receipt", async ({ page, request }) => {
  await signupVerified(page, request);
  await addToBag(page, "avocado-set", "M");
  await addToBag(page, "cherry-berry-top", "S");
  await page.getByRole("dialog", { name: /your bag/ }).getByRole("link", { name: "checkout" }).click();

  await expect(page).toHaveURL(/\/checkout$/);
  const bag = page.locator("section", { has: page.getByRole("heading", { name: /your bag/ }) });
  await expect(bag.getByText("Avocado Set")).toBeVisible();
  await expect(bag.getByText("Cherry Berry Top")).toBeVisible();

  // First checkout: no saved address yet, so the form is open.
  await page.getByLabel("full name").fill("Riya Sharma");
  await page.getByLabel("mobile number").fill("9284830809");
  await page.getByLabel("address line 1").fill("12, Rose Villa, Hill Road");
  await page.getByLabel("pincode", { exact: true }).fill("400050");
  await expect(page.getByLabel("city")).toHaveValue("Mumbai"); // filled in from the pincode
  await expect(page.getByLabel("state")).toHaveValue("Maharashtra");
  await page.getByRole("button", { name: "save address" }).click();

  const summary = page.locator("aside", { has: page.getByRole("heading", { name: "summary" }) });
  await expect(summary.getByText("₹99")).toBeVisible();
  await page.locator("label", { hasText: "express" }).click();
  await expect(summary.getByText("₹199")).toBeVisible();

  await page.getByLabel("name for your packaging").fill("Riya");
  await expect(page.getByTestId("tag-name")).toHaveText("Riya");
  await page.getByRole("button", { name: "pay ₹2,372" }).click();

  await expect(page).toHaveURL(/\/orders\/DZ-\d+\?new=1$/);
  await expect(page.getByText(/thank you/)).toBeVisible();
  // Next.js keeps the checkout page mounted but hidden, so look only at what's visible.
  await expect(page.getByTestId("tag-name").locator("visible=true")).toHaveText("Riya");
  await expect(page.getByRole("button", { name: "bag, 0 items" })).toBeVisible();

  const receipt = page.getByRole("link", { name: "download receipt" });
  const href = await receipt.getAttribute("href");
  const pdf = await page.request.get(href!);
  expect(pdf.ok()).toBeTruthy();
  expect(pdf.headers()["content-type"]).toContain("application/pdf");

  await page.goto("/account/orders");
  await expect(page.getByText("confirmed").first()).toBeVisible();
});
