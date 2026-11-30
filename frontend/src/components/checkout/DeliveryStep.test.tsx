import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { DeliveryStep } from "./DeliveryStep";

describe("DeliveryStep", () => {
  it("explains an undeliverable pincode instead of listing options", () => {
    render(<DeliveryStep options={[]} value="STANDARD" onChange={() => {}} undeliverable="190001" />);
    expect(screen.getByText("we can't deliver to 190001 yet — choose or add another address")).toBeInTheDocument();
    expect(screen.queryByRole("radio")).not.toBeInTheDocument();
  });
});
