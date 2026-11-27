import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { SizeSelector } from "./SizeSelector";

const sizes = [
  { size: "XS", inStock: true }, { size: "S", inStock: false }, { size: "M", inStock: true }, { size: "L", inStock: true },
] as const;

describe("SizeSelector", () => {
  it("disables out-of-stock sizes", async () => {
    const onChange = vi.fn();
    render(<SizeSelector sizes={[...sizes]} value={null} onChange={onChange} />);
    const small = screen.getByRole("radio", { name: /^S/ });
    expect(small).toHaveAttribute("aria-disabled", "true");
    await userEvent.click(small);
    expect(onChange).not.toHaveBeenCalled();
  });

  it("selects an available size", async () => {
    const onChange = vi.fn();
    render(<SizeSelector sizes={[...sizes]} value={null} onChange={onChange} />);
    await userEvent.click(screen.getByRole("radio", { name: "M" }));
    expect(onChange).toHaveBeenCalledWith("M");
  });
});
