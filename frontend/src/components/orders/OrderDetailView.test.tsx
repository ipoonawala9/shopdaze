import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import type { OrderDetail } from "@/lib/orders";
import { OrderDetailView } from "./OrderDetailView";

const paid: OrderDetail = {
  number: "DZ-10001", status: "PAID", statusLabel: "confirmed", createdAt: "2026-11-27T10:00:00Z", paidAt: "2026-11-27T10:05:00Z",
  items: [{ id: "11111111-1111-1111-1111-111111111111", slug: "avocado-set", name: "Avocado Set", size: "M", image: null, qty: 2,
    unitPrice: 127400, lineTotal: 254800, exchange: { eligible: false, deadline: null, status: null, requestedSize: null, qty: null, note: null } }],
  subtotal: 254800, shipping: 9900, total: 264700, shippingMethod: "STANDARD", packagingName: "Riya",
  shipTo: { name: "Riya Sharma", phone: "9284830809", line1: "12 Rose Villa", line2: null, city: "Mumbai", state: "Maharashtra", pincode: "400050" },
  receiptAvailable: true, canRetryPayment: false, paymentReference: "pay_1", tracking: null, kind: "SALE",
};

describe("OrderDetailView", () => {
  it("shows the order, the packed-for tag and the receipt link", () => {
    render(<OrderDetailView order={paid} />);
    expect(screen.getByText(/DZ-10001/)).toBeInTheDocument();
    expect(screen.getAllByText("₹2,647").length).toBeGreaterThan(0);
    expect(screen.getByTestId("tag-name")).toHaveTextContent("Riya");
    expect(screen.getByRole("link", { name: /download receipt/ })).toHaveAttribute("href", "/api/account/orders/DZ-10001/receipt.pdf");
    expect(screen.queryByRole("button", { name: /complete payment/ })).not.toBeInTheDocument();
  });

  it("offers to complete payment instead of a receipt while unpaid", () => {
    render(<OrderDetailView order={{ ...paid, status: "PENDING_PAYMENT", statusLabel: "awaiting payment", receiptAvailable: false, canRetryPayment: true }} onRetryPayment={() => {}} />);
    expect(screen.queryByRole("link", { name: /download receipt/ })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: /complete payment/ })).toBeInTheDocument();
  });

  it("shows the tracking timeline once shipped", () => {
    render(<OrderDetailView order={{ ...paid, statusLabel: "on its way", tracking: {
      status: "IN_TRANSIT", statusLabel: "on its way", waybill: "1234567890123", shippedAt: "2026-12-02T08:35:10Z", deliveredAt: null,
      events: [{ at: "2026-12-02T08:35:10Z", status: "In Transit", location: "Mumbai_Hub (Maharashtra)", detail: "Shipment forwarded" }],
    } }} />);
    expect(screen.getByText("delhivery awb 1234567890123")).toBeInTheDocument();
    expect(screen.getByText("Mumbai_Hub (Maharashtra)")).toBeInTheDocument();
    expect(screen.queryByText(/we'll email tracking once it ships/)).not.toBeInTheDocument();
  });
});
