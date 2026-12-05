import { expect, test } from "@playwright/test";
import { freshIdentity, tokenFromLatestEmail, uniqueEmail } from "./support/helpers";

const PASSWORD = "summer-in-goa-2026";
const NEW_PASSWORD = "monsoon-in-kerala-2027";

test.beforeEach(async ({ page }) => freshIdentity(page));

async function signup(page: import("@playwright/test").Page, email: string) {
  await page.goto("/signup");
  await page.getByLabel("full name").fill("Riya Test");
  await page.getByLabel("email", { exact: true }).fill(email);
  await page.getByLabel("mobile number", { exact: true }).fill("9284830809");
  await page.getByLabel("password", { exact: true }).fill(PASSWORD);
  await page.getByRole("button", { name: "create account" }).click();
  await expect(page).toHaveURL(/\/account$/);
}

test("signup, logout, login", async ({ page }) => {
  const email = uniqueEmail();
  await signup(page, email);
  await page.getByRole("button", { name: "log out" }).click();
  await expect(page).toHaveURL(/\/$/);
  await page.goto("/account");
  await expect(page).toHaveURL(/\/login\?next=%2Faccount/);
  await page.getByLabel("email", { exact: true }).fill(email);
  await page.getByLabel("password", { exact: true }).fill(PASSWORD);
  await page.getByRole("button", { name: "log in" }).click();
  await expect(page).toHaveURL(/\/account$/);
  await expect(page.getByLabel("full name")).toHaveValue("Riya Test");
});

test("forgot and reset password", async ({ page, request }) => {
  const email = uniqueEmail();
  await signup(page, email);
  await page.getByRole("button", { name: "log out" }).click();
  await expect(page).toHaveURL(/\/$/); // logout redirects home; navigating sooner races that redirect

  await page.goto("/forgot-password");
  await page.getByLabel("email", { exact: true }).fill(email);
  await page.getByRole("button", { name: "send reset link" }).click();
  await expect(page.getByText(/we've sent a reset link/)).toBeVisible();

  const token = await tokenFromLatestEmail(request, email, "reset");
  await page.goto(`/reset-password?token=${token}`);
  await page.getByLabel("new password", { exact: true }).fill(NEW_PASSWORD);
  await page.getByLabel("confirm new password").fill(NEW_PASSWORD);
  await page.getByRole("button", { name: "update password" }).click();
  await expect(page.getByText(/password updated/)).toBeVisible();

  await page.goto("/login");
  await page.getByLabel("email", { exact: true }).fill(email);
  await page.getByLabel("password", { exact: true }).fill(PASSWORD);
  await page.getByRole("button", { name: "log in" }).click();
  await expect(page.getByText("invalid email or password")).toBeVisible();
  await page.getByLabel("password", { exact: true }).fill(NEW_PASSWORD);
  await page.getByRole("button", { name: "log in" }).click();
  await expect(page).toHaveURL(/\/account$/);
});

test("verify email", async ({ page, request }) => {
  const email = uniqueEmail();
  await signup(page, email);
  await expect(page.getByText(/please confirm your email/)).toBeVisible();
  const token = await tokenFromLatestEmail(request, email, "verify");
  await page.goto(`/verify-email?token=${token}`);
  await expect(page.getByText(/your email is confirmed/)).toBeVisible();
  await page.goto("/account");
  await expect(page.getByLabel("full name")).toBeVisible();
  await expect(page.getByText(/please confirm your email/)).toHaveCount(0);
});
