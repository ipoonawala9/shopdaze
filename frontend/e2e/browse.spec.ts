import { expect, test } from "@playwright/test";
import { freshIdentity } from "./support/helpers";

test.beforeEach(async ({ page }) => freshIdentity(page));

test("home to product to bag", async ({ page }) => {
  await page.goto("/");
  const drop = page.locator("section", { has: page.getByRole("heading", { name: "what's on the menu?" }) });
  await expect(drop.getByRole("link")).toHaveCount(7); // 6 products + "see it all"
  await drop.getByRole("link", { name: /avocado set/i }).click();
  await expect(page).toHaveURL(/\/products\/avocado-set$/);
  await expect(page.getByText("₹1,274").first()).toBeVisible();
  await expect(page.locator("s", { hasText: "₹1,699" }).first()).toBeVisible();
  await page.getByRole("radio", { name: "M" }).click();
  await page.getByRole("button", { name: "add to bag" }).click();
  const bag = page.getByRole("dialog", { name: /your bag/ });
  await expect(bag.getByText("Avocado Set")).toBeVisible();
  await expect(page.getByRole("button", { name: "bag, 1 item" })).toBeVisible();
});

test("filter and sort", async ({ page }) => {
  await page.goto("/");
  await page.getByRole("navigation", { name: "main" }).getByRole("link", { name: "dresses" }).click();
  await expect(page).toHaveURL(/\/shop\/dresses$/);
  // Next.js keeps the previous page mounted but hidden (for instant back), so only count what's visible.
  await expect(page.locator("main ul li a[href^='/products/']:visible")).toHaveCount(2);
  await page.getByRole("combobox").selectOption("price_asc");
  await expect(page).toHaveURL(/sort=price_asc/);
  const before = await page.locator("main ul li h3:visible").allTextContents();
  await page.reload();
  await expect(page.locator("main ul li h3:visible")).toHaveText(before);
});

test("search finds a typo", async ({ page }) => {
  await page.goto("/");
  await page.getByRole("button", { name: "search" }).click();
  await page.getByRole("searchbox").fill("lemonde");
  await expect(page.getByRole("dialog", { name: "search" }).getByRole("link").first()).toContainText(/lemonade set/i);
});

test("mobile layout has no sideways scroll", async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 812 });
  for (const path of ["/", "/shop", "/products/rosie-sip-mini-dress", "/collections/whats-on-the-menu"]) {
    await page.goto(path);
    await page.waitForLoadState("networkidle");
    const width = await page.evaluate(() => document.documentElement.scrollWidth);
    expect(width, path).toBeLessThanOrEqual(375);
  }
});
