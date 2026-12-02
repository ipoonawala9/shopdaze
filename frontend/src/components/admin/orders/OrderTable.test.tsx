import { screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";

const nav = vi.hoisted(() => ({ query: "" }));
vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/orders", useSearchParams: () => new URLSearchParams(nav.query) };
});

import type { AdminOrderRow } from "@/lib/admin/types";
import { json, renderAdmin, routeFetch } from "@/test/admin";
import { OrdersScreen } from "./OrderTable";

const row: AdminOrderRow = {
  number: "DZ-10042", createdAt: "2026-12-01T10:15:30Z", status: "PAID", label: "confirmed", kind: "SALE", customerName: "Riya Sharma",
  email: "riya@example.com", totalPaise: 127400, itemCount: 1, shipmentStatus: null,
  refundPending: false,
};

describe("OrdersScreen", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("toPackRowsShowAPendingRefund", async () => {
    nav.query = "";
    routeFetch({
      "GET /api/admin/orders/to-pack": () => json(200, [row, { ...row, number: "DZ-10043", refundPending: true }]),
    });
    renderAdmin(<OrdersScreen />);
    expect(await screen.findByRole("link", { name: "DZ-10043" })).toBeInTheDocument();
    expect(screen.getAllByText("refund pending — don't ship")).toHaveLength(1);
  });

  it("pendingRefundsTabListsThem", async () => {
    nav.query = "tab=pending-refunds";
    routeFetch({
      "GET /api/admin/orders/to-pack": () => json(200, []),
      "GET /api/admin/orders?page=0&refund=PENDING": () => json(200, { items: [row], page: 0, size: 25, total: 1 }),
    });
    renderAdmin(<OrdersScreen />);
    expect(screen.getByRole("tab", { name: "pending refunds" })).toHaveAttribute("aria-selected", "true");
    expect(await screen.findByRole("link", { name: "DZ-10042" })).toBeInTheDocument();
  });
});
