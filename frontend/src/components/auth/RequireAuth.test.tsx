import { render } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

const replace = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ replace, push: vi.fn() }), usePathname: () => "/account" }));

import { safeNext } from "@/lib/auth";
import { AuthContext } from "./AuthProvider";
import { RequireAuth } from "./RequireAuth";

describe("RequireAuth", () => {
  it("sends signed-out visitors to login with a return path", () => {
    render(
      <AuthContext.Provider value={{ me: null, loading: false, refresh: async () => {}, logout: async () => {} }}>
        <RequireAuth><p>secret</p></RequireAuth>
      </AuthContext.Provider>,
    );
    expect(replace).toHaveBeenCalledWith("/login?next=%2Faccount");
  });

  it("only allows same-site return paths", () => {
    expect(safeNext("//evil.com")).toBe("/account");
    expect(safeNext("https://evil.com")).toBe("/account");
    expect(safeNext("/\\evil.com")).toBe("/account");
    expect(safeNext(null)).toBe("/account");
    expect(safeNext("/shop/sets?sort=newest")).toBe("/shop/sets?sort=newest");
  });
});
