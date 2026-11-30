import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import type { ItemExchangeState, OrderItem } from "@/lib/orders";
import { ItemExchange } from "./ItemExchange";

const none: ItemExchangeState = { eligible: false, deadline: null, status: null, requestedSize: null, qty: null, note: null };

const base: OrderItem = {
  id: "11111111-1111-1111-1111-111111111111", slug: "avocado-set", name: "Avocado Set", size: "M", image: null, qty: 1,
  unitPrice: 127400, lineTotal: 127400,
  exchange: none,
};

describe("ItemExchange", () => {
  it("offers an exchange with its deadline while eligible", () => {
    render(<ItemExchange orderNumber="DZ-10001" item={{ ...base, exchange: { ...none, eligible: true, deadline: "2026-12-03T13:10:00Z" } }} onRequested={() => {}} />);
    expect(screen.getByRole("button", { name: "request a size exchange" })).toBeInTheDocument();
    expect(screen.getByText("until 3 dec, 6:40 pm")).toBeInTheDocument();
  });

  it("shows a pending request", () => {
    render(<ItemExchange orderNumber="DZ-10001" item={{ ...base, exchange: { ...none, status: "REQUESTED", requestedSize: "L", qty: 1 } }} onRequested={() => {}} />);
    expect(screen.getByText("exchange requested: M → L · we'll review it shortly")).toBeInTheDocument();
    expect(screen.queryByRole("button")).not.toBeInTheDocument();
  });

  it("shows why a request was declined", () => {
    render(<ItemExchange orderNumber="DZ-10001" item={{ ...base, exchange: { ...none, status: "REJECTED", requestedSize: "L", qty: 1, note: "the item shows signs of wear" } }} onRequested={() => {}} />);
    expect(screen.getByText("exchange declined: the item shows signs of wear")).toBeInTheDocument();
  });

  it("shows nothing when there's nothing to do", () => {
    const { container } = render(<ItemExchange orderNumber="DZ-10001" item={base} onRequested={() => {}} />);
    expect(container).toBeEmptyDOMElement();
  });
});
