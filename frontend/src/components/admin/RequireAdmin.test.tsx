import { screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const nav = vi.hoisted(() => ({ replace: vi.fn() }));
vi.mock("next/navigation", () => {
  const router = { replace: nav.replace, push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz" };
});

import { BASE, json, problem, renderAdmin, routeFetch } from "@/test/admin";
import { RequireAdmin } from "./RequireAdmin";

const me = { id: "a-1", email: "founder@example.com", fullName: "Founder", recoveryCodesLeft: 10 };

describe("RequireAdmin", () => {
  beforeEach(() => nav.replace.mockReset());
  afterEach(() => vi.unstubAllGlobals());

  it("showsTheConsoleToAnAdmin", async () => {
    routeFetch({ "GET /api/admin/me": () => json(200, me) });
    renderAdmin(<RequireAdmin><p>console</p></RequireAdmin>);
    expect(await screen.findByText("console")).toBeInTheDocument();
    expect(nav.replace).not.toHaveBeenCalled();
  });

  it.each([401, 403])("sends a customer, pending or signed-out session (%s) to sign in", async (status) => {
    routeFetch({ "GET /api/admin/me": () => problem(status, status === 401 ? "sign in" : "forbidden") });
    renderAdmin(<RequireAdmin><p>console</p></RequireAdmin>);
    await waitFor(() => expect(nav.replace).toHaveBeenCalledWith(`${BASE}/login`));
    expect(screen.queryByText("console")).not.toBeInTheDocument();
    expect(screen.queryByText(/couldn't reach/)).not.toBeInTheDocument();
  });

  it("saysSoWhenTheServerIsUnreachable", async () => {
    routeFetch({ "GET /api/admin/me": () => problem(502, "the shop is temporarily unavailable") });
    renderAdmin(<RequireAdmin><p>console</p></RequireAdmin>);
    expect(await screen.findByRole("alert")).toHaveTextContent(/couldn't reach the shop's server/);
    expect(nav.replace).not.toHaveBeenCalled();
  });
});
