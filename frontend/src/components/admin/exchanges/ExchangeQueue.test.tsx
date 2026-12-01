import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

// One router for the whole file: a new object per render would make adminFetch (and every effect using it) change each render.
vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/exchanges" };
});

import type { AdminExchangeRow } from "@/lib/admin/types";
import { json, renderAdmin, routeFetch, sent } from "@/test/admin";
import { ExchangeQueue } from "./ExchangeQueue";

const row = (overrides: Partial<AdminExchangeRow> = {}): AdminExchangeRow => ({
  id: "x-1", orderNumber: "DZ-1042", customerName: "asha rao", productName: "avocado set", fromSize: "S", toSize: "M", qty: 1,
  reason: "the top is tight at the shoulders", photoUrls: ["https://res.cloudinary.com/daze/image/upload/daze/exchanges/u/p1.jpg"],
  status: "REQUESTED", createdAt: "2026-12-01T10:00:00Z", replacementNumber: null, ...overrides,
});

describe("ExchangeQueue", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("rejectNeedsReason", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({
      "GET /api/admin/exchanges": () => json(200, { items: [row()], page: 0, size: 25, total: 1 }),
      "POST /api/admin/exchanges/x-1/reject": () => json(200, row({ status: "REJECTED" })),
    });
    renderAdmin(<ExchangeQueue />);

    const card = await screen.findByRole("article", { name: /avocado set/ });
    expect(within(card).getByRole("link", { name: "DZ-1042" })).toHaveAttribute("href", "/k7Qp-2vX_9mLr4Tz/orders/DZ-1042");
    expect(within(card).getByRole("link", { name: /photo 1/ })).toHaveAttribute("href", row().photoUrls[0]);
    expect(within(card).getByRole("button", { name: "approve" })).toBeInTheDocument();

    await user.click(within(card).getByRole("button", { name: "reject" }));
    const confirm = within(card).getByRole("button", { name: "reject exchange" });
    expect(confirm).toBeDisabled();
    await user.type(within(card).getByLabelText(/reason/), "no");
    expect(confirm).toBeDisabled();
    await user.type(within(card).getByLabelText(/reason/), "t unworn — tags removed");
    expect(confirm).toBeEnabled();
    await user.click(confirm);

    await waitFor(() => expect(sent(fetchMock, "POST", "/api/admin/exchanges/x-1/reject")).toEqual([{ reason: "not unworn — tags removed" }]));
    expect(await within(card).findByText("rejected")).toBeInTheDocument();
  });
});
