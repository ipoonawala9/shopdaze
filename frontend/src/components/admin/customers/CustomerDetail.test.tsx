import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/customers/c-1" };
});

import type { AdminCustomerDetail } from "@/lib/admin/types";
import { json, renderAdmin, routeFetch, sent } from "@/test/admin";
import { CustomerDetail } from "./CustomerDetail";

const detail = (status = "ACTIVE"): AdminCustomerDetail => ({
  profile: {
    id: "c-1", fullName: "Meera Shah", email: "meera@example.com", phone: "9876543210", status, verified: true,
    createdAt: "2026-10-01T10:00:00Z", orderCount: 2, spentPaise: 450000,
  },
  addresses: [{ id: "a-1", name: "Meera Shah", phone: "9876543210", line1: "12 Linking Rd", line2: null, city: "Mumbai", state: "Maharashtra", pincode: "400050", isDefault: true }],
  orders: [],
});

describe("CustomerDetail", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("disableNeedsReason", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({
      "GET /api/admin/customers/c-1": () => json(200, detail()),
      "POST /api/admin/customers/c-1/disable": () => json(200, { ...detail("DISABLED").profile }),
    });
    renderAdmin(<CustomerDetail id="c-1" />);

    expect(await screen.findByText("viewing this record is logged")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "disable account" }));

    const dialog = screen.getByRole("dialog");
    const confirm = within(dialog).getByRole("button", { name: "disable account" });
    expect(confirm).toBeDisabled();
    await user.type(within(dialog).getByLabelText("reason"), "   ");
    expect(confirm).toBeDisabled();

    await user.type(within(dialog).getByLabelText("reason"), "chargeback fraud");
    expect(confirm).toBeEnabled();
    await user.click(confirm);

    expect(sent(fetchMock, "POST", "/api/admin/customers/c-1/disable")).toEqual([{ reason: "chargeback fraud" }]);
    expect(await screen.findByRole("button", { name: "enable account" })).toBeInTheDocument();
  });
});
