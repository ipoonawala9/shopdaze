import { expect, test } from "@playwright/test";
import { freshIdentity, uniqueEmail } from "./support/helpers";

test.beforeEach(async ({ page }) => freshIdentity(page));

test("signup with a UAE number and an address from a pincode", async ({ page }) => {
  await page.goto("/signup");
  await page.getByLabel("full name").fill("Riya Test");
  await page.getByLabel("email", { exact: true }).fill(uniqueEmail());
  await page.getByLabel("country code").selectOption("AE");
  await page.getByLabel("mobile number", { exact: true }).fill("50 123 4567");
  await page.getByLabel("password", { exact: true }).fill("summer-in-goa-2026");
  await page.getByRole("button", { name: /add your delivery address/ }).click();
  await page.getByLabel("recipient's mobile number").fill("9284830809");
  await page.getByLabel("address line 1").fill("12, Rose Villa");
  await page.getByLabel("pincode", { exact: true }).fill("411037");
  await expect(page.getByLabel("city")).toHaveValue("Pune");
  await expect(page.getByLabel("state")).toHaveValue("Maharashtra");
  await page.getByRole("button", { name: "create account" }).click();
  await expect(page).toHaveURL(/\/account$/);

  await page.goto("/account");
  await expect(page.getByLabel("country code")).toHaveValue("AE");
  await expect(page.getByLabel(/mobile number/)).toHaveValue("501234567");
  await page.goto("/account/addresses");
  await expect(page.getByText("12, Rose Villa")).toBeVisible();
  await expect(page.getByText(/Pune, Maharashtra 411037/)).toBeVisible();
});
