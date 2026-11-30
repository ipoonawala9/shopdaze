import { render, screen, within } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import type { Tracking } from "@/lib/orders";
import { TrackingTimeline } from "./TrackingTimeline";

const delivered: Tracking = {
  status: "DELIVERED", statusLabel: "delivered", waybill: "1234567890123",
  shippedAt: "2026-12-01T12:30:00Z", deliveredAt: "2026-12-03T13:10:00Z",
  events: [
    { at: "2026-12-01T12:30:00Z", status: "Manifested", location: "Mumbai_Andheri (Maharashtra)", detail: "Consignment Manifested" },
    { at: "2026-12-03T13:10:00Z", status: "Delivered", location: "Pune_Kothrud (Maharashtra)", detail: "Delivered to consignee" },
    { at: "2026-12-02T08:00:00Z", status: "In Transit", location: "Mumbai_Hub (Maharashtra)", detail: "Shipment forwarded" },
  ],
};

describe("TrackingTimeline", () => {
  it("renders events newest first", () => {
    render(<TrackingTimeline tracking={delivered} />);
    const items = within(screen.getByRole("list", { name: "tracking updates" })).getAllByRole("listitem");
    expect(items.map((li) => li.textContent)).toEqual([
      expect.stringContaining("Delivered"),
      expect.stringContaining("In Transit"),
      expect.stringContaining("Manifested"),
    ]);
    expect(items[0]).toHaveTextContent("3 dec, 6:40 pm");
  });

  it("shows the waybill, status and delivered date", () => {
    render(<TrackingTimeline tracking={delivered} />);
    expect(screen.getByText("delhivery awb 1234567890123")).toBeInTheDocument();
    expect(screen.getByText("delivered", { selector: "span" })).toBeInTheDocument();
    expect(screen.getByText("delivered 3 dec, 6:40 pm")).toBeInTheDocument();
    expect(screen.getByText("shipped 1 dec, 6:00 pm")).toBeInTheDocument();
  });
});
