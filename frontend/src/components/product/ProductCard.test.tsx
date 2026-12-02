import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import type { ProductCardData } from "@/lib/types";
import { ProductCard } from "./ProductCard";

const avocado: ProductCardData = {
  slug: "avocado-set", name: "Avocado Set", colourLabel: "Green / White", mrp: 169900, salePrice: 127400,
  discountPercent: 25, image: "/products/avocado-set/1.webp", hoverImage: "/products/avocado-set/2.webp", soldOut: false, photos: ["/products/avocado-set/1.webp", "/products/avocado-set/2.webp"],
};

describe("ProductCard", () => {
  it("nameIsTheOnlyAccessibleLink", () => {
    render(<ProductCard product={avocado} />);
    const link = screen.getByRole("link"); // getByRole skips aria-hidden ones and fails on two
    expect(link).toHaveAttribute("href", "/products/avocado-set");
    expect(link).toHaveTextContent("Avocado Set");
  });

  it("marks sold-out products", () => {
    render(<ProductCard product={{ ...avocado, soldOut: true }} />);
    expect(screen.getByText("sold out")).toBeInTheDocument();
  });
});
