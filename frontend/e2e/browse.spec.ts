import { expect, type Page, test } from "@playwright/test";
import { freshIdentity } from "./support/helpers";

test.beforeEach(async ({ page }) => freshIdentity(page));

const header = (page: Page) => page.getByRole("banner");

async function openCategories(page: Page) {
  await page.goto("/");
  await page.getByRole("button", { name: "categories" }).hover();
  await expect(page.getByRole("region", { name: "categories" })).toBeVisible();
}

test("menu opens categories and reaches dresses", async ({ page }) => {
  await openCategories(page);
  const panel = page.getByRole("region", { name: "categories" });
  // A slow hand on the way down from the word to the panel: it must not shut in between.
  const word = (await page.getByRole("button", { name: "categories" }).getByText("categories").or(page.getByRole("button", { name: "categories" })).first().boundingBox())!;
  const first = (await panel.getByRole("link", { name: "shop all" }).boundingBox())!;
  const x = word.x + 10;
  for (let y = word.y + word.height / 2; y < first.y + 4; y += 6) {
    await page.mouse.move(x, y);
    await page.waitForTimeout(70);
  }
  await expect(panel).toBeVisible();
  await page.mouse.move(640, 780);
  await expect(panel).toBeHidden();

  // The keyboard alone works too.
  const button = page.getByRole("button", { name: "categories" });
  await button.focus();
  await page.keyboard.press("Enter");
  await expect(panel).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(panel).toBeHidden();
  await expect(button).toBeFocused();
  await page.keyboard.press("Enter");
  await panel.getByRole("link", { name: "dresses" }).press("Enter");
  await expect(page).toHaveURL(/\/shop\/dresses$/);
  await expect(panel).toBeHidden();
});

test("header is see-through on home and solid on shop", async ({ page }) => {
  await page.goto("/");
  await expect(header(page)).toHaveAttribute("data-overlay", "true");
  await page.mouse.wheel(0, 600);
  await expect(header(page)).toHaveAttribute("data-overlay", "false");
  await page.goto("/shop");
  await expect(header(page)).toHaveAttribute("data-overlay", "false");
  await page.getByRole("navigation", { name: "main" }).getByRole("link", { name: "home" }).click();
  await expect(header(page)).toHaveAttribute("data-overlay", "true");
});

test("collections page lists christmas as coming soon", async ({ page }) => {
  await page.goto("/");
  await page.getByRole("navigation", { name: "main" }).getByRole("link", { name: "collections" }).click();
  await expect(page).toHaveURL(/\/collections$/);
  await expect(page.getByRole("link", { name: /what's on the menu\?/ }).first()).toBeVisible();
  const christmas = page.getByRole("link", { name: /christmas/ });
  await expect(christmas.getByText("coming soon").first()).toBeVisible();
  await christmas.click();
  await expect(page.getByRole("heading", { name: "christmas", level: 1 })).toBeVisible();
  await expect(page.getByRole("heading", { name: "be the first to know" })).toBeVisible();
  await expect(page.getByRole("combobox").locator("visible=true")).toHaveCount(0); // no filters or sort
});

test("browse photos on a card, then full screen", async ({ page }) => {
  await page.goto("/shop/sets");
  const card = page.locator("main ul li:visible").filter({ has: page.getByRole("heading", { name: "avocado set" }) });
  const strip = card.getByTestId("card-photos");
  await card.hover();
  await card.getByRole("button", { name: "next photo of Avocado Set" }).click();
  await expect.poll(() => strip.evaluate((el) => el.scrollLeft)).toBeGreaterThan(100);
  await expect(page).toHaveURL(/\/shop\/sets$/);
  await card.getByRole("button", { name: "next photo of Avocado Set" }).focus();
  await page.keyboard.press("Tab");
  await expect(card.getByRole("link", { name: /avocado set/i })).toBeFocused();
  await page.keyboard.press("Shift+Tab");
  await page.keyboard.press("Shift+Tab");
  await page.keyboard.press("Shift+Tab"); // before "previous" comes whatever precedes the card, never its photo strip
  expect(await page.evaluate(() => document.activeElement?.closest("[data-testid=card-photos]") === null)).toBe(true);
  expect(await page.evaluate(() => document.activeElement?.closest("a[aria-hidden]") === null)).toBe(true);
  await strip.click(); // the photo itself opens the product
  await expect(page).toHaveURL(/\/products\/avocado-set$/);

  await page.getByRole("button", { name: /^view .* full screen$/ }).locator("visible=true").first().click();
  const viewer = page.getByRole("dialog", { name: "Avocado Set" });
  await expect(viewer.getByText("1 / 6")).toBeVisible();
  const box = await viewer.boundingBox();
  expect(box).toMatchObject({ x: 0, y: 0, ...page.viewportSize() });
  await viewer.getByRole("button", { name: "next" }).click();
  await expect(viewer.getByText("2 / 6")).toBeVisible();
  await expect(viewer.getByRole("button", { name: "next" })).toBeFocused();
  await page.keyboard.press("ArrowLeft");
  await page.keyboard.press("ArrowLeft");
  await expect(viewer.getByText("6 / 6")).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(viewer).toBeHidden();
});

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
  await openCategories(page);
  await page.getByRole("region", { name: "categories" }).getByRole("link", { name: "dresses" }).click();
  await expect(page).toHaveURL(/\/shop\/dresses$/);
  // Next.js keeps the previous page mounted but hidden (for instant back), so only count what's visible.
  await expect(page.locator("main ul li h3:visible")).toHaveCount(2);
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
  for (const path of ["/", "/shop", "/products/rosie-sip-mini-dress", "/collections", "/collections/whats-on-the-menu", "/collections/christmas", "/signup"]) {
    await page.goto(path);
    await page.waitForLoadState("networkidle");
    const width = await page.evaluate(() => document.documentElement.scrollWidth);
    expect(width, path).toBeLessThanOrEqual(375);
  }
});
