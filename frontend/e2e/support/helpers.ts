import { type APIRequestContext, expect, type Page } from "@playwright/test";

/** Each test gets its own client IP (via x-forwarded-for) so per-IP rate limits don't leak between tests. */
export async function freshIdentity(page: Page) {
  const n = Math.floor(Math.random() * 60_000) + 1;
  await page.setExtraHTTPHeaders({ "x-forwarded-for": `198.51.${Math.floor(n / 255)}.${n % 255}` });
  await page.context().addCookies([{ name: "daze_consent", value: "essential", url: "http://localhost:3001" }]);
}

export const uniqueEmail = () => `shopper-${Date.now()}-${Math.floor(Math.random() * 1e6)}@e2e.test`;

/** Reads the last email the API "sent" to this address (e2e profile only) and returns the token in its link. */
export async function tokenFromLatestEmail(request: APIRequestContext, to: string, subjectIncludes: string): Promise<string> {
  let token = "";
  await expect(async () => {
    const res = await request.get(`/api/test/emails/latest?to=${encodeURIComponent(to)}`);
    expect(res.ok()).toBeTruthy();
    const email = await res.json();
    expect(email.subject).toContain(subjectIncludes);
    const match = /token=([A-Za-z0-9_-]+)/.exec(email.html);
    expect(match).not.toBeNull();
    token = match![1];
  }).toPass({ timeout: 10_000 });
  return token;
}

/** Signs up a new shopper and confirms their email through the test mailbox. Returns the email. */
export async function signupVerified(page: Page, request: APIRequestContext): Promise<string> {
  const email = uniqueEmail();
  await page.goto("/signup");
  await page.getByLabel("full name").fill("Riya Test");
  await page.getByLabel("email", { exact: true }).fill(email);
  await page.getByLabel("password", { exact: true }).fill("summer-in-goa-2026");
  await page.getByRole("button", { name: "create account" }).click();
  await expect(page).toHaveURL(/\/account$/);
  const token = await tokenFromLatestEmail(request, email, "verify");
  await page.goto(`/verify-email?token=${token}`);
  await expect(page.getByText(/your email is confirmed/)).toBeVisible();
  return email;
}
