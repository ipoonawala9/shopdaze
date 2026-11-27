import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { PriceTag } from "./PriceTag";

describe("PriceTag", () => {
  it("shows the sale price, the struck-through MRP and the discount", () => {
    const { container } = render(<PriceTag mrp={169900} salePrice={127400} discountPercent={25} />);
    expect(screen.getByText("₹1,274")).toBeInTheDocument();
    expect(container.querySelector("s")).toHaveTextContent("₹1,699");
    expect(screen.getByText("25% off")).toBeInTheDocument();
  });

  it("shows a single price when there is no discount", () => {
    const { container } = render(<PriceTag mrp={99900} salePrice={99900} discountPercent={0} />);
    expect(container.querySelector("s")).toBeNull();
    expect(screen.queryByText(/off/)).not.toBeInTheDocument();
  });
});
