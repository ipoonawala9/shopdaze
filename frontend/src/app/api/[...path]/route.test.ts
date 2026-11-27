// @vitest-environment node
import { NextRequest } from "next/server";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { GET, POST } from "./route";

const ctx = (path: string[]) => ({ params: Promise.resolve({ path }) });

describe("api proxy route", () => {
  beforeEach(() => {
    vi.stubEnv("API_ORIGIN", "http://backend.test");
    vi.stubEnv("PROXY_SECRET", "s3cret-s3cret-s3cret-s3cret-s3cret");
    vi.stubEnv("ENABLE_TEST_ROUTES", "");
  });
  afterEach(() => {
    vi.unstubAllEnvs();
    vi.unstubAllGlobals();
  });

  it("forwards with the proxy secret and the real client IP", async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response("{}", { status: 200, headers: { "content-type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);
    const req = new NextRequest("http://shop.test/api/products?category=sets", {
      headers: { "x-forwarded-for": "49.36.1.2, 10.0.0.1", cookie: "DAZE_SESSION=abc", "x-daze-proxy-secret": "spoofed" },
    });

    const res = await GET(req, ctx(["products"]));

    expect(res.status).toBe(200);
    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe("http://backend.test/api/products?category=sets");
    const h = new Headers(init.headers);
    expect(h.get("x-daze-proxy-secret")).toBe("s3cret-s3cret-s3cret-s3cret-s3cret");
    expect(h.get("x-daze-client-ip")).toBe("49.36.1.2");
    expect(h.get("cookie")).toBe("DAZE_SESSION=abc");
  });

  it("passes every Set-Cookie header back", async () => {
    const headers = new Headers({ "content-type": "application/json" });
    headers.append("set-cookie", "DAZE_SESSION=new; Path=/; HttpOnly");
    headers.append("set-cookie", "XSRF-TOKEN=tok; Path=/");
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response("{}", { status: 201, headers })));
    const req = new NextRequest("http://shop.test/api/auth/login", {
      method: "POST",
      body: JSON.stringify({ email: "a@b.com" }),
      headers: { "content-type": "application/json", "x-xsrf-token": "tok" },
    });

    const res = await POST(req, ctx(["auth", "login"]));

    expect(res.status).toBe(201);
    expect(res.headers.getSetCookie()).toEqual(["DAZE_SESSION=new; Path=/; HttpOnly", "XSRF-TOKEN=tok; Path=/"]);
  });

  it("never exposes webhooks through the storefront", async () => {
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    const res = await POST(new NextRequest("http://shop.test/api/webhooks/razorpay", { method: "POST" }), ctx(["webhooks", "razorpay"]));
    expect(res.status).toBe(404);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("hides test routes unless explicitly enabled", async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response("{}", { status: 200 }));
    vi.stubGlobal("fetch", fetchMock);
    const req = () => new NextRequest("http://shop.test/api/test/emails/latest?to=a@b.com");
    expect((await GET(req(), ctx(["test", "emails", "latest"]))).status).toBe(404);
    expect(fetchMock).not.toHaveBeenCalled();

    vi.stubEnv("ENABLE_TEST_ROUTES", "1");
    expect((await GET(req(), ctx(["test", "emails", "latest"]))).status).toBe(200);
  });

  it("rejects dot segments", async () => {
    vi.stubGlobal("fetch", vi.fn());
    const res = await GET(new NextRequest("http://shop.test/api/x"), ctx(["..", "admin"]));
    expect(res.status).toBe(404);
  });
});
