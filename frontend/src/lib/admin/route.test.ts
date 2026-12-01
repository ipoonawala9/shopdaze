import { describe, expect, it } from "vitest";
import { isValidAdminPath, resolveAdminRoute } from "./route";

const SECRET = "k7Qp-2vX_9mLr4Tz";

describe("resolveAdminRoute", () => {
  it("adminPathRewrites", () => {
    expect(resolveAdminRoute(`/${SECRET}`, SECRET)).toEqual({ kind: "admin", target: "/admin-console" });
  });

  it("nestedPathRewrites", () => {
    expect(resolveAdminRoute(`/${SECRET}/orders/DZ-1042`, SECRET)).toEqual({ kind: "admin", target: "/admin-console/orders/DZ-1042" });
    expect(resolveAdminRoute(`/${SECRET}/invite/abc`, SECRET)).toEqual({ kind: "admin", target: "/admin-console/invite/abc" });
    // A longer segment that only starts with the secret is not the console.
    expect(resolveAdminRoute(`/${SECRET}x/orders`, SECRET)).toEqual({ kind: "pass" });
  });

  it("internalPathHidden", () => {
    expect(resolveAdminRoute("/admin-console", SECRET)).toEqual({ kind: "hidden" });
    expect(resolveAdminRoute("/admin-console/login", SECRET)).toEqual({ kind: "hidden" });
    expect(resolveAdminRoute("/admin-console/orders/DZ-1", SECRET)).toEqual({ kind: "hidden" });
    // Encoded or differently cased spellings of the internal path stay hidden too.
    expect(resolveAdminRoute("/%61dmin-console/login", SECRET)).toEqual({ kind: "hidden" });
    expect(resolveAdminRoute("/Admin-Console", SECRET)).toEqual({ kind: "hidden" });
  });

  it("unsetPathHidesEverything", () => {
    expect(resolveAdminRoute("/admin-console/login", undefined)).toEqual({ kind: "hidden" });
    expect(resolveAdminRoute("/admin-console", "")).toEqual({ kind: "hidden" });
    expect(resolveAdminRoute("/shop", undefined)).toEqual({ kind: "pass" });
  });

  it("shortPathHidesEverything", () => {
    expect(resolveAdminRoute("/short", "short")).toEqual({ kind: "pass" });
    expect(resolveAdminRoute("/short/login", "short")).toEqual({ kind: "pass" });
    expect(resolveAdminRoute("/admin-console/login", "short")).toEqual({ kind: "hidden" });
    const bad = "has/slash/0123456789";
    expect(resolveAdminRoute(`/${bad}`, bad)).toEqual({ kind: "pass" });
    expect(resolveAdminRoute("/" + "a".repeat(65), "a".repeat(65))).toEqual({ kind: "pass" });
  });

  it("storefrontPasses", () => {
    for (const p of ["/", "/shop", "/shop/dresses", "/products/avocado-set", "/account/orders", "/login"]) {
      expect(resolveAdminRoute(p, SECRET)).toEqual({ kind: "pass" });
    }
  });

  it("refusesAPathThatShadowsTheInternalOne", () => {
    expect(isValidAdminPath("admin-console-0123456789")).toBe(false);
    expect(isValidAdminPath("Admin-Console_abcdefghij")).toBe(false);
    expect(resolveAdminRoute("/admin-console-0123456789/login", "admin-console-0123456789")).toEqual({ kind: "hidden" });
    expect(isValidAdminPath(SECRET)).toBe(true);
  });
});
