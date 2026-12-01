import { NextRequest } from "next/server";
import { getRewrittenUrl, isRewrite, unstable_doesMiddlewareMatch } from "next/experimental/testing/server";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ADMIN_GATE_HEADER, adminGateValue } from "@/lib/admin/gate";
import { config, proxy } from "./proxy";

const SECRET = "k7Qp-2vX_9mLr4Tz";
const PROXY_SECRET = "proxy-secret-for-tests-0123456789";
const matches = (url: string) => unstable_doesMiddlewareMatch({ config, url });
/** What the rewritten request carries for a header (NextResponse encodes request overrides on the response). */
const forwarded = (res: Response, name: string) =>
  (res.headers.get("x-middleware-override-headers") ?? "").split(",").includes(name)
    ? res.headers.get(`x-middleware-request-${name}`)
    : undefined;

describe("proxy", () => {
  beforeEach(() => {
    vi.stubEnv("ADMIN_PATH", SECRET);
    vi.stubEnv("PROXY_SECRET", PROXY_SECRET);
  });
  afterEach(() => vi.unstubAllEnvs());

  it("rewrites the secret path with the console headers and the gate", () => {
    const res = proxy(new NextRequest(`https://daze.in/${SECRET}/orders?tab=to-pack`));
    expect(isRewrite(res)).toBe(true);
    expect(getRewrittenUrl(res)).toBe("https://daze.in/admin-console/orders?tab=to-pack");
    expect(res.headers.get("X-Robots-Tag")).toBe("noindex, nofollow");
    expect(res.headers.get("Cache-Control")).toBe("no-store");
    expect(res.headers.get("Referrer-Policy")).toBe("no-referrer");
    expect(forwarded(res, ADMIN_GATE_HEADER)).toBe(adminGateValue(SECRET, PROXY_SECRET));
  });

  it("sends the internal path to a page that doesn't exist", () => {
    const res = proxy(new NextRequest("https://daze.in/admin-console/login"));
    expect(getRewrittenUrl(res)).toBe("https://daze.in/_daze-not-found");
    expect(res.headers.get("X-Robots-Tag")).toBeNull();
    expect(forwarded(res, ADMIN_GATE_HEADER)).toBeUndefined();
  });

  it("hides the console when there's no proxy secret to sign the gate with", () => {
    vi.stubEnv("PROXY_SECRET", "");
    const res = proxy(new NextRequest(`https://daze.in/${SECRET}/login`));
    expect(getRewrittenUrl(res)).toBe("https://daze.in/_daze-not-found");
  });

  it("strips a gate header sent by the client", () => {
    const forged = { [ADMIN_GATE_HEADER]: adminGateValue(SECRET, PROXY_SECRET) };
    const shop = proxy(new NextRequest("https://daze.in/shop/dresses", { headers: forged }));
    expect(isRewrite(shop)).toBe(false);
    expect(forwarded(shop, ADMIN_GATE_HEADER)).toBeUndefined();
    expect(shop.headers.get("x-middleware-override-headers")).not.toBeNull();

    const hidden = proxy(new NextRequest("https://daze.in/admin-console/login", { headers: forged }));
    expect(forwarded(hidden, ADMIN_GATE_HEADER)).toBeUndefined();
    expect(hidden.headers.get("x-middleware-override-headers")).not.toBeNull();
  });

  it("leaves the storefront alone", () => {
    const res = proxy(new NextRequest("https://daze.in/shop/dresses"));
    expect(isRewrite(res)).toBe(false);
    expect(res.headers.get("x-middleware-override-headers")).toBeNull();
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
    expect(matches(`/${SECRET}/invite/abc_DEF-123`)).toBe(true);
    // A secret that merely starts like a skipped folder still reaches the proxy.
    expect(matches("/apiary-0123456789abc")).toBe(true);
    expect(matches("/internals-0123456789ab/login")).toBe(true);
  });

  it("always runs on the internal path, file-like or not", () => {
    expect(matches("/admin-console")).toBe(true);
    expect(matches("/admin-console/login")).toBe(true);
    expect(matches("/admin-console/invite/x.txt")).toBe(true);
    expect(matches("/admin-console/setup/x.y")).toBe(true);
    expect(matches("/admin-console/login.rsc")).toBe(true);
  });
});
