import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

// One router for the whole file: a new object per render would make adminFetch (and every effect using it) change each render.
vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/orders/DZ-1042" };
});

import type { RefundView } from "@/lib/admin/types";
import { json, problem, renderAdmin, routeFetch, sent } from "@/test/admin";
import { RefundDialog, RefundList } from "./RefundDialog";

const UNCONFIRMED = "razorpay didn't confirm the refund — check the Razorpay dashboard, then settle it here";

describe("RefundDialog", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("defaultsToRefundable", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({
      "POST /api/admin/orders/DZ-1042/refunds": () =>
        json(201, { id: "r-1", amountPaise: 127450, status: "SUCCEEDED", kind: "MANUAL", reason: "out of stock", razorpayRefundId: "rfnd_1", createdAt: "2026-12-01T10:00:00Z" }),
    });
    const onRefunded = vi.fn();
    renderAdmin(<RefundDialog number="DZ-1042" refundablePaise={127450} canRestock onClose={vi.fn()} onRefunded={onRefunded} />);

    expect(screen.getByLabelText("amount (₹)")).toHaveValue("1274.50");
    expect(screen.getByText(/up to ₹1,274\.50/)).toBeInTheDocument();
    await user.type(screen.getByLabelText("reason"), "out of stock");
    const submit = screen.getByRole("button", { name: "refund ₹1,274.50" });
    await user.click(submit);

    await waitFor(() => expect(onRefunded).toHaveBeenCalledTimes(1));
    expect(sent(fetchMock, "POST", "/api/admin/orders/DZ-1042/refunds")).toEqual([{ amountPaise: 127450, reason: "out of stock", restock: false }]);
  });

  it("restockOnlyForFullRefund", async () => {
    const user = userEvent.setup();
    const { unmount } = renderAdmin(<RefundDialog number="DZ-1042" refundablePaise={200000} canRestock onClose={vi.fn()} onRefunded={vi.fn()} />);

    const restock = screen.getByRole("checkbox", { name: /put items back in stock/ });
    expect(restock).toBeEnabled();
    await user.click(restock);
    expect(restock).toBeChecked();

    const amount = screen.getByLabelText("amount (₹)");
    await user.clear(amount);
    await user.type(amount, "500");
    expect(restock).toBeDisabled();
    expect(restock).not.toBeChecked();

    await user.clear(amount);
    await user.type(amount, "2000");
    expect(restock).toBeEnabled();
    unmount();

    // After pickup the parcel comes back through a return instead.
    renderAdmin(<RefundDialog number="DZ-1042" refundablePaise={200000} canRestock={false} onClose={vi.fn()} onRefunded={vi.fn()} />);
    expect(screen.getByRole("checkbox", { name: /put items back in stock/ })).toBeDisabled();
  });

  it("networkErrorReloadsAndStaysLocked", async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn().mockRejectedValue(new TypeError("Failed to fetch"));
    vi.stubGlobal("fetch", fetchMock);
    const onRefunded = vi.fn();
    renderAdmin(<RefundDialog number="DZ-1042" refundablePaise={50000} canRestock onClose={vi.fn()} onRefunded={onRefunded} />);
    await user.type(screen.getByLabelText("reason"), "late");
    const submit = screen.getByRole("button", { name: "refund ₹500" });
    await user.click(submit);

    expect(await screen.findByRole("alert")).toHaveTextContent(/may or may not have gone through/);
    // The order reloads to show whatever the server recorded, and this dialog never sends a second refund.
    expect(onRefunded).toHaveBeenCalledTimes(1);
    expect(submit).toBeDisabled();
    await user.type(screen.getByLabelText("reason"), " again");
    expect(submit).toBeDisabled();
    await user.click(submit);
    expect(fetchMock.mock.calls.filter(([u]) => String(u).includes("/refunds"))).toHaveLength(1);
  });

  it("pendingShowsSettle", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({
      "POST /api/admin/orders/DZ-1042/refunds": () => problem(503, UNCONFIRMED),
      "POST /api/admin/refunds/r-9/settle": () =>
        json(200, { id: "r-9", amountPaise: 50000, status: "SUCCEEDED", kind: "MANUAL", reason: "late", razorpayRefundId: "rfnd_ABC", createdAt: "2026-12-01T10:00:00Z" }),
    });
    const onRefunded = vi.fn();
    const { unmount } = renderAdmin(<RefundDialog number="DZ-1042" refundablePaise={50000} canRestock onClose={vi.fn()} onRefunded={onRefunded} />);
    await user.type(screen.getByLabelText("reason"), "late");
    await user.click(screen.getByRole("button", { name: "refund ₹500" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(UNCONFIRMED);
    // The refund is recorded as pending, so the order reloads to show it.
    expect(onRefunded).toHaveBeenCalledTimes(1);
    unmount();

    const pending: RefundView = { id: "r-9", amountPaise: 50000, status: "PENDING", kind: "MANUAL", reason: "late", razorpayRefundId: null, createdAt: "2026-12-01T10:00:00Z" };
    const onSettled = vi.fn();
    renderAdmin(<RefundList refunds={[pending]} onSettled={onSettled} />);
    await user.click(screen.getByRole("button", { name: "settle" }));
    await user.click(screen.getByRole("radio", { name: /it went through/ }));
    const confirm = screen.getByRole("button", { name: "settle refund" });
    expect(confirm).toBeDisabled();
    await user.type(screen.getByLabelText(/razorpay refund id/), "rfnd_ABC");
    await user.click(confirm);

    await waitFor(() => expect(onSettled).toHaveBeenCalledTimes(1));
    expect(sent(fetchMock, "POST", "/api/admin/refunds/r-9/settle")).toEqual([{ outcome: "SUCCEEDED", razorpayRefundId: "rfnd_ABC" }]);
  });
});
