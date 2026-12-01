import { render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const requestHeaders = new Headers();
vi.mock("next/headers", () => ({ headers: async () => requestHeaders }));
vi.mock("next/navigation", () => ({
  notFound: () => {
    throw new Error("NEXT_NOT_FOUND");
  },
  usePathname: () => "/k7Qp-2vX_9mLr4Tz/login",
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
}));

import { ADMIN_GATE_HEADER, adminGateValue } from "@/lib/admin/gate";
import { AdminGate } from "./AdminGate";

const SECRET = "k7Qp-2vX_9mLr4Tz";
const PROXY_SECRET = "proxy-secret-for-tests-0123456789";

describe("AdminGate", () => {
  beforeEach(() => {
    vi.stubEnv("ADMIN_PATH", SECRET);
    vi.stubEnv("PROXY_SECRET", PROXY_SECRET);
    requestHeaders.delete(ADMIN_GATE_HEADER);
  });
  afterEach(() => vi.unstubAllEnvs());

  it("missingGateIsNotFound", async () => {
    await expect(AdminGate({ children: <p>inside</p> })).rejects.toThrow("NEXT_NOT_FOUND");
  });

  it("wrongGateIsNotFound", async () => {
    requestHeaders.set(ADMIN_GATE_HEADER, adminGateValue(SECRET, "some-other-secret-0123456789"));
    await expect(AdminGate({ children: <p>inside</p> })).rejects.toThrow("NEXT_NOT_FOUND");
    requestHeaders.set(ADMIN_GATE_HEADER, "x");
    await expect(AdminGate({ children: <p>inside</p> })).rejects.toThrow("NEXT_NOT_FOUND");
  });

  it("invalidAdminPathIsNotFound", async () => {
    vi.stubEnv("ADMIN_PATH", "short");
    requestHeaders.set(ADMIN_GATE_HEADER, adminGateValue("short", PROXY_SECRET));
    await expect(AdminGate({ children: <p>inside</p> })).rejects.toThrow("NEXT_NOT_FOUND");
  });

  it("rightGateRenders", async () => {
    requestHeaders.set(ADMIN_GATE_HEADER, adminGateValue(SECRET, PROXY_SECRET));
    render(await AdminGate({ children: <p>inside</p> }));
    expect(screen.getByText("inside")).toBeInTheDocument();
  });
});
