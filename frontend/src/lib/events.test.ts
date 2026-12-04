import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { forgetBrowsing, track } from "./events";
import { recentlyViewed } from "./recently-viewed";

function setCookie(v: string | null) {
  document.cookie = v === null ? "daze_consent=; Max-Age=0; Path=/" : `daze_consent=${v}; Path=/`;
}

describe("events", () => {
  let fetchMock: ReturnType<typeof vi.fn>;
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; Path=/";
    fetchMock = vi.fn<(url: string, init?: RequestInit) => Promise<Response>>(async () => new Response(null, { status: 204 }));
    vi.stubGlobal("fetch", fetchMock);
  });
  afterEach(() => {
    setCookie(null);
    vi.unstubAllGlobals();
    localStorage.clear();
    sessionStorage.clear();
  });

  it("sendsOnlyWithConsent", async () => {
    setCookie(null);
    track("VIEW", "avocado-set");
    setCookie("essential");
    track("VIEW", "avocado-set");
    await Promise.resolve();
    expect(fetchMock).not.toHaveBeenCalled();

    setCookie("all");
    track("ADD_TO_CART", "avocado-set");
    await vi.waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(1));
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toBe("/api/events");
    expect(JSON.parse(String(init.body))).toEqual({ type: "ADD_TO_CART", slug: "avocado-set" });
  });

  it("neverThrows", async () => {
    setCookie("all");
    fetchMock.mockRejectedValue(new TypeError("offline"));
    expect(() => track("VIEW", "avocado-set")).not.toThrow();
    await vi.waitFor(() => expect(fetchMock).toHaveBeenCalled());
    await expect(forgetBrowsing()).resolves.toBeUndefined();
  });

  it("forgetting posts forget and clears the local recently viewed", async () => {
    setCookie("all");
    recentlyViewed.push("lemonade-set");
    await forgetBrowsing();
    expect(fetchMock.mock.calls.some(([u]) => u === "/api/events/forget")).toBe(true);
    expect(localStorage.getItem("daze_recent")).toBeNull();
  });
});
