import { expect, type Page, test } from "@playwright/test";
import { freshIdentity, signupVerified } from "./support/helpers";

test.beforeEach(async ({ page }) => freshIdentity(page));

/** Collects CSP violations the page reports, from the event and from the console. */
async function watchCsp(page: Page): Promise<() => Promise<string[]>> {
  const consoleHits: string[] = [];
  page.on("console", (m) => {
    if (m.text().includes("Content Security Policy")) consoleHits.push(m.text());
  });
  await page.addInitScript(() => {
    const w = window as unknown as { __csp: string[] };
    w.__csp = [];
    document.addEventListener("securitypolicyviolation", (e) => w.__csp.push(`${e.violatedDirective} ${e.blockedURI}`));
  });
  return async () => [...consoleHits, ...(await page.evaluate(() => (window as unknown as { __csp?: string[] }).__csp ?? []))];
}

test("pages carry the CSP", async ({ page }) => {
  const res = await page.goto("/");
  const headers = res!.headers();
  expect(headers["content-security-policy"]).toContain("frame-ancestors 'none'");
  expect(headers["strict-transport-security"]).toContain("max-age=63072000");
});

test("no CSP violations on a shopping walk", async ({ page, request }) => {
  const violations = await watchCsp(page);
  const seen: string[] = [];
  const visit = async (path: string) => {
    await page.goto(path);
    await page.waitForLoadState("networkidle");
    seen.push(...(await violations()));
  };

  await visit("/");
  await visit("/shop");
  await visit("/products/cherry-berry-top");
  await page.getByRole("radio", { name: "S", exact: true }).click();
  await page.getByRole("button", { name: "add to bag" }).click();
  await expect(page.getByRole("dialog", { name: /your bag/ })).toBeVisible();
  seen.push(...(await violations()));

  await signupVerified(page, request);
  await visit("/checkout");
  await expect(page.getByRole("heading", { name: /your bag/ })).toBeVisible();
  await visit("/e2e-admin-0123456789abcdef");

  expect(seen).toEqual([]);
});

test("the watcher catches a blocked host", async ({ page }) => {
  const violations = await watchCsp(page);
  await page.goto("/");
  await page.evaluate(() => {
    const img = document.createElement("img");
    img.src = "https://example.org/pixel.png";
    document.body.append(img);
  });
  await expect.poll(violations).toEqual(expect.arrayContaining([expect.stringContaining("img-src")]));
});
