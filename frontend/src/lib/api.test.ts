import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError, apiFetch } from "./api";

function jsonResponse(status: number, body: unknown, contentType = "application/json") {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": contentType } });
}

describe("apiFetch", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("sends the CSRF cookie value as X-XSRF-TOKEN on POST", async () => {
    document.cookie = "XSRF-TOKEN=abc-123; path=/";
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(200, { ok: true }));
    vi.stubGlobal("fetch", fetchMock);

    await apiFetch("/api/auth/login", { json: { email: "a@b.com" } });

    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe("/api/auth/login");
    expect(init.method).toBe("POST");
    expect(new Headers(init.headers).get("X-XSRF-TOKEN")).toBe("abc-123");
    expect(new Headers(init.headers).get("Content-Type")).toBe("application/json");
    expect(init.body).toBe(JSON.stringify({ email: "a@b.com" }));
    expect(init.credentials).toBe("same-origin");
  });

  it("fetches /api/csrf first when the cookie is missing", async () => {
    const fetchMock = vi.fn().mockImplementation(async (url: string) => {
      if (url === "/api/csrf") {
        document.cookie = "XSRF-TOKEN=fresh-token; path=/";
        return new Response(null, { status: 204 });
      }
      return jsonResponse(200, {});
    });
    vi.stubGlobal("fetch", fetchMock);

    await apiFetch("/api/newsletter", { json: { email: "a@b.com" } });

    expect(fetchMock.mock.calls[0][0]).toBe("/api/csrf");
    expect(new Headers(fetchMock.mock.calls[1][1].headers).get("X-XSRF-TOKEN")).toBe("fresh-token");
  });

  it("does not add CSRF to GET requests", async () => {
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(200, []));
    vi.stubGlobal("fetch", fetchMock);
    await apiFetch("/api/categories");
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(new Headers(fetchMock.mock.calls[0][1].headers).get("X-XSRF-TOKEN")).toBeNull();
  });

  it("throws ApiError with field errors from a problem response", async () => {
    document.cookie = "XSRF-TOKEN=t; path=/";
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        jsonResponse(400, { detail: "please check the highlighted fields", errors: { password: "too short" } }, "application/problem+json"),
      ),
    );
    const err = (await apiFetch("/api/auth/signup", { json: {} }).catch((e: unknown) => e)) as ApiError;
    expect(err).toBeInstanceOf(ApiError);
    expect(err.status).toBe(400);
    expect(err.detail).toBe("please check the highlighted fields");
    expect(err.errors).toEqual({ password: "too short" });
  });

  it("returns undefined for 204", async () => {
    document.cookie = "XSRF-TOKEN=t; path=/";
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(null, { status: 204 })));
    await expect(apiFetch("/api/auth/logout", { method: "POST" })).resolves.toBeUndefined();
  });
});
