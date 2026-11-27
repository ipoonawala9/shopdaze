import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import type { ProductCardData } from "@/lib/types";
import { ProductCard } from "./ProductCard";

const avocado: ProductCardData = {
  slug: "avocado-set", name: "Avocado Set", colourLabel: "Green / White", mrp: 169900, salePrice: 127400,
  discountPercent: 25, image: "/products/avocado-set/1.webp", hoverImage: "/products/avocado-set/2.webp", soldOut: false,
};

describe("ProductCard", () => {
  it("links to the product page", () => {
    render(<ProductCard product={avocado} />);
    expect(screen.getByRole("link")).toHaveAttribute("href", "/products/avocado-set");
    expect(screen.getByText("Avocado Set")).toBeInTheDocument();
  });

  it("marks sold-out products", () => {
    render(<ProductCard product={{ ...avocado, soldOut: true }} />);
    expect(screen.getByText("sold out")).toBeInTheDocument();
  });
});
