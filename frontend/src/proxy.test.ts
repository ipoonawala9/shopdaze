import { NextRequest } from "next/server";
import { getRewrittenUrl, isRewrite, unstable_doesMiddlewareMatch } from "next/experimental/testing/server";
import { afterEach, describe, expect, it, vi } from "vitest";
import { config, proxy } from "./proxy";

const SECRET = "k7Qp-2vX_9mLr4Tz";
const matches = (url: string) => unstable_doesMiddlewareMatch({ config, url });

describe("proxy", () => {
  afterEach(() => vi.unstubAllEnvs());

  it("rewrites the secret path with the console headers", () => {
    vi.stubEnv("ADMIN_PATH", SECRET);
    const res = proxy(new NextRequest(`https://daze.in/${SECRET}/orders?tab=to-pack`));
    expect(isRewrite(res)).toBe(true);
    expect(getRewrittenUrl(res)).toBe("https://daze.in/admin-console/orders?tab=to-pack");
    expect(res.headers.get("X-Robots-Tag")).toBe("noindex, nofollow");
    expect(res.headers.get("Cache-Control")).toBe("no-store");
    expect(res.headers.get("Referrer-Policy")).toBe("no-referrer");
  });

  it("sends the internal path to a page that doesn't exist", () => {
    vi.stubEnv("ADMIN_PATH", SECRET);
    const res = proxy(new NextRequest("https://daze.in/admin-console/login"));
    expect(getRewrittenUrl(res)).toBe("https://daze.in/_daze-not-found");
    expect(res.headers.get("X-Robots-Tag")).toBeNull();
  });

  it("leaves the storefront alone", () => {
    vi.stubEnv("ADMIN_PATH", SECRET);
    expect(isRewrite(proxy(new NextRequest("https://daze.in/shop/dresses")))).toBe(false);
  });

  it("skips the API, the revalidation hook, Next's files and static files", () => {
    expect(matches("/api/admin/me")).toBe(false);
    expect(matches("/api")).toBe(false);
    expect(matches("/internal/revalidate")).toBe(false);
    expect(matches("/_next/static/chunks/main.js")).toBe(false);
    expect(matches("/brand/logo.webp")).toBe(false);
    expect(matches("/favicon.ico")).toBe(false);
    expect(matches("/")).toBe(true);
    expect(matches("/shop/dresses")).toBe(true);
    expect(matches("/admin-console")).toBe(true);
    expect(matches(`/${SECRET}/invite/abc_DEF-123`)).toBe(true);
    // A secret that merely starts like a skipped folder still reaches the proxy.
    expect(matches("/apiary-0123456789abc")).toBe(true);
    expect(matches("/internals-0123456789ab/login")).toBe(true);
  });
});
