import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { CartView } from "@/lib/orders";
import { BagReview } from "./BagReview";

const cart: CartView = {
  lines: [
    { slug: "pina-colada-pants", name: "Pina Colada Pants", size: "M", image: null, unitPrice: 97400, mrp: 129900, qty: 3, available: 1, problem: "ONLY_N_LEFT" },
    { slug: "avocado-set", name: "Avocado Set", size: "S", image: null, unitPrice: 127400, mrp: 169900, qty: 1, available: 10, problem: null },
  ],
  subtotal: 419600, count: 4, checkoutReady: false,
};

describe("BagReview", () => {
  it("explains problem lines and reports that checkout isn't ready", () => {
    const onReadyChange = vi.fn();
    render(<BagReview cart={cart} onReadyChange={onReadyChange} onFix={() => {}} />);
    expect(screen.getByText(/only 1 left/)).toBeInTheDocument();
    expect(screen.getByText("Avocado Set")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "fix my bag" })).toBeInTheDocument();
    expect(onReadyChange).toHaveBeenCalledWith(false);
  });
});
