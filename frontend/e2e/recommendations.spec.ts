import { expect, type Page, test } from "@playwright/test";
import { freshIdentity } from "./support/helpers";

test.beforeEach(async ({ page }) => freshIdentity(page)); // "essential only" unless a test says otherwise

const row = (page: Page, title: string) => page.getByRole("region", { name: title });

async function view(page: Page, slug: string) {
  await page.goto(`/products/${slug}`);
  await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
}

test("essential-only shoppers aren't tracked", async ({ page }) => {
  const sent: string[] = [];
  page.on("request", (r) => {
    if (r.method() === "POST" && new URL(r.url()).pathname === "/api/events") sent.push(r.url());
  });
  await view(page, "lemonade-set");
  await view(page, "avocado-set");

  // recently viewed still works, for this tab only
  await expect(row(page, "recently viewed").locator('a[href="/products/lemonade-set"]').first()).toBeVisible();
  expect(sent).toEqual([]);
  const cookies = await page.context().cookies();
  expect(cookies.find((c) => c.name === "daze_aid")).toBeUndefined();
  expect(await page.evaluate(() => localStorage.getItem("daze_recent"))).toBeNull();
});

test("accepted shoppers see recently viewed and picked for you", async ({ page }) => {
  await page.context().addCookies([{ name: "daze_consent", value: "all", url: "http://localhost:3001" }]);
  const tracked = page.waitForResponse((r) => new URL(r.url()).pathname === "/api/events" && r.request().method() === "POST");
  await view(page, "cherry-berry-top");
  expect((await tracked).status()).toBe(204);
  await view(page, "lemonade-set");
  await expect(row(page, "recently viewed").locator('a[href="/products/cherry-berry-top"]').first()).toBeVisible();
  const aid = (await page.context().cookies()).find((c) => c.name === "daze_aid");
  expect(aid?.httpOnly).toBe(true);

  await page.goto("/");
  const picked = row(page, "picked for you");
  await expect(picked).toBeVisible();
  await expect(picked.locator("a[href^='/products/']").first()).toBeVisible();
  await expect(picked.locator('a[href="/products/cherry-berry-top"]')).toHaveCount(0);
  await expect(picked.locator('a[href="/products/lemonade-set"]')).toHaveCount(0);

  // withdrawing consent from the footer forgets this browser
  // the footer can render before it hydrates, so keep clicking until the banner opens
  const essential = page.getByRole("button", { name: "essential only" });
  await expect(async () => {
    await page.getByRole("button", { name: "cookie choices" }).click();
    await expect(essential).toBeVisible({ timeout: 1000 });
  }).toPass({ timeout: 15000 });
  const forgot = page.waitForResponse((r) => new URL(r.url()).pathname === "/api/events/forget");
  await page.getByRole("button", { name: "essential only" }).click();
  expect((await forgot).status()).toBe(204);
  await expect.poll(async () => (await page.context().cookies()).find((c) => c.name === "daze_aid")).toBeUndefined();
});

test("product page shows complete the look", async ({ page }) => {
  await view(page, "cherry-berry-top");
  await expect(row(page, "complete the look").locator('a[href="/products/pina-colada-pants"]').first()).toBeVisible();
  await expect(row(page, "you may also like")).toBeVisible();

  await view(page, "avocado-set");
  await expect(row(page, "you may also like")).toBeVisible();
  await expect(row(page, "complete the look")).toHaveCount(0);
});
