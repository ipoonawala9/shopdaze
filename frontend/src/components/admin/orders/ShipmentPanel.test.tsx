import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

// One router for the whole file: a new object per render would make adminFetch (and every effect using it) change each render.
vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/orders/DZ-1042" };
});

import { problem, renderAdmin, routeFetch } from "@/test/admin";
import { ShipmentPanel } from "./ShipmentPanel";

const DIDNT_CONFIRM = "delhivery didn't confirm this shipment — check Delhivery One for DZ-1042 before trying again";

describe("ShipmentPanel", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("actionsFollowStatus", async () => {
    const user = userEvent.setup();
    routeFetch({ "POST /api/admin/orders/DZ-1042/shipment": () => problem(503, DIDNT_CONFIRM) });

    // Nothing shipped yet: create one, or record a waybill made in Delhivery One.
    const none = renderAdmin(<ShipmentPanel number="DZ-1042" orderStatus="PAID" shipment={null} onChanged={vi.fn()} />);
    const create = screen.getByRole("button", { name: "create shipment" });
    expect(screen.getByRole("button", { name: "record an existing waybill" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "print label" })).not.toBeInTheDocument();
    await user.click(create);
    expect(await screen.findByRole("alert")).toHaveTextContent(DIDNT_CONFIRM);
    none.unmount();

    // A failed attempt shows why and offers the same two actions.
    const failed = renderAdmin(<ShipmentPanel number="DZ-1042" orderStatus="PAID" onChanged={vi.fn()}
      shipment={{ orderNumber: "DZ-1042", status: "FAILED", waybill: null, failureReason: "pincode not serviceable", events: [] }} />);
    expect(screen.getByText("pincode not serviceable")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "create shipment" })).toBeInTheDocument();
    failed.unmount();

    // Manifested: the label and cancelling.
    const manifested = renderAdmin(<ShipmentPanel number="DZ-1042" orderStatus="PAID" onChanged={vi.fn()}
      shipment={{ orderNumber: "DZ-1042", status: "MANIFESTED", waybill: "1234567890", failureReason: null, events: [] }} />);
    expect(screen.getByText("1234567890")).toBeInTheDocument();
    const label = screen.getByRole("link", { name: /print label/ });
    expect(label).toHaveAttribute("href", "/api/admin/orders/DZ-1042/shipment/label");
    expect(label).toHaveAttribute("target", "_blank");
    expect(screen.getByRole("button", { name: "mark cancelled" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "create shipment" })).not.toBeInTheDocument();
    manifested.unmount();

    // On its way: status and tracking, no actions.
    renderAdmin(<ShipmentPanel number="DZ-1042" orderStatus="PAID" onChanged={vi.fn()}
      shipment={{ orderNumber: "DZ-1042", status: "IN_TRANSIT", waybill: "1234567890", failureReason: null,
        events: [{ at: "2026-12-02T06:30:00Z", status: "In Transit", location: "Mumbai hub", detail: "shipment received at facility" }] }} />);
    expect(screen.getByText("in transit")).toBeInTheDocument();
    expect(screen.getByText(/Mumbai hub/)).toBeInTheDocument();
    for (const name of ["create shipment", "mark cancelled", "record an existing waybill"]) {
      expect(screen.queryByRole("button", { name })).not.toBeInTheDocument();
    }
    await waitFor(() => expect(screen.queryByRole("link", { name: /print label/ })).not.toBeInTheDocument());
  });

  it("aPendingRefundHoldsTheShipment", () => {
    renderAdmin(<ShipmentPanel number="DZ-1042" orderStatus="PAID" shipment={null} refundPending onChanged={vi.fn()} />);
    expect(screen.getByText("a refund is pending — settle it before shipping.")).toBeInTheDocument();
    for (const name of ["create shipment", "record an existing waybill"]) {
      expect(screen.queryByRole("button", { name })).not.toBeInTheDocument();
    }
  });

  it("aRefundedOrderWaitingForPickupMustBeCancelled", async () => {
    const user = userEvent.setup();
    renderAdmin(<ShipmentPanel number="DZ-1042" orderStatus="REFUNDED" onChanged={vi.fn()}
      shipment={{ orderNumber: "DZ-1042", status: "MANIFESTED", waybill: "1234567890", failureReason: null, events: [] }} />);
    expect(screen.getByText("refunded — cancel this shipment with the courier, then mark it cancelled")).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /print label/ })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "mark cancelled" }));
    expect(screen.queryByText(/ship it again/)).not.toBeInTheDocument();
  });
});
