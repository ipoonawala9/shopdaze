import { afterEach, describe, expect, it } from "vitest";
import { recentlyViewed } from "./recently-viewed";

function setConsentCookie(v: string | null) {
  document.cookie = v === null ? "daze_consent=; Max-Age=0; Path=/" : `daze_consent=${v}; Path=/`;
}

describe("recentlyViewed", () => {
  afterEach(() => {
    setConsentCookie(null);
    localStorage.clear();
    sessionStorage.clear();
  });

  it("newestFirstNoDuplicatesMax12", () => {
    setConsentCookie("all");
    for (let i = 1; i <= 14; i++) recentlyViewed.push(`piece-${i}`);
    recentlyViewed.push("piece-5");
    const list = recentlyViewed.list();
    expect(list).toHaveLength(12);
    expect(list[0]).toBe("piece-5");
    expect(list[1]).toBe("piece-14");
    expect(new Set(list).size).toBe(12);
    expect(list).not.toContain("piece-1");
  });

  it("recentlyViewedIsSessionOnlyWithoutConsent", () => {
    setConsentCookie(null);
    recentlyViewed.push("avocado-set");
    setConsentCookie("essential");
    recentlyViewed.push("lemonade-set");
    expect(localStorage.getItem("daze_recent")).toBeNull();
    expect(JSON.parse(sessionStorage.getItem("daze_recent") ?? "[]")).toEqual(["lemonade-set", "avocado-set"]);
    expect(recentlyViewed.list()).toEqual(["lemonade-set", "avocado-set"]);
  });

  it("essentialClearsTheLocalCopy", () => {
    setConsentCookie("all");
    recentlyViewed.push("avocado-set");
    expect(localStorage.getItem("daze_recent")).not.toBeNull();
    recentlyViewed.clearLocal();
    expect(localStorage.getItem("daze_recent")).toBeNull();
  });

  it("ignores broken storage", () => {
    setConsentCookie("all");
    localStorage.setItem("daze_recent", "{not json");
    expect(recentlyViewed.list()).toEqual([]);
    recentlyViewed.push("avocado-set");
    expect(recentlyViewed.list()).toEqual(["avocado-set"]);
  });
});
