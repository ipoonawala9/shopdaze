import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it } from "vitest";
import { useCart } from "@/lib/cart-store";
import { CartDrawer } from "./CartDrawer";

describe("CartDrawer", () => {
  beforeEach(() => {
    useCart.getState().clear();
    useCart.getState().add({ slug: "avocado-set", name: "Avocado Set", size: "M", salePrice: 127400, mrp: 169900, image: "/products/avocado-set/1.webp" }, 2);
    useCart.getState().add({ slug: "cherry-berry-top", name: "Cherry Berry Top", size: "S", salePrice: 89900, mrp: 119900, image: "/products/cherry-berry-top/1.webp" });
  });

  it("lists lines with the subtotal and lets you change quantity", async () => {
    render(<CartDrawer open onClose={() => {}} />);
    expect(screen.getByText("Avocado Set")).toBeInTheDocument();
    expect(screen.getByText("₹3,447")).toBeInTheDocument();
    expect(screen.getByText(/shipping calculated at checkout/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "increase Cherry Berry Top quantity" }));
    expect(useCart.getState().items.find((i) => i.slug === "cherry-berry-top")?.qty).toBe(2);
    expect(screen.getByText("₹4,346")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /checkout/ })).toHaveAttribute("href", "/checkout");
  });

  it("shows an empty state", () => {
    useCart.getState().clear();
    render(<CartDrawer open onClose={() => {}} />);
    expect(screen.getByText(/your bag is empty/)).toBeInTheDocument();
  });
});
