import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { OrderCard } from "./OrderCard";

describe("OrderCard", () => {
  it("shows the status and links to the order", () => {
    render(<OrderCard order={{ number: "DZ-10001", status: "PAID", statusLabel: "confirmed", createdAt: "2026-11-27T10:00:00Z", total: 264700, itemCount: 2, firstImage: null, kind: "SALE" }} />);
    expect(screen.getByRole("link")).toHaveAttribute("href", "/orders/DZ-10001");
    expect(screen.getByText("confirmed")).toBeInTheDocument();
    expect(screen.getByText("₹2,647")).toBeInTheDocument();
    expect(screen.getByText(/27 nov 2026/i)).toBeInTheDocument();
  });
});
