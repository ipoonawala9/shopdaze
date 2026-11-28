import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState } from "react";
import { describe, expect, it } from "vitest";
import { PackagingStep } from "./PackagingStep";

function Harness() {
  const [name, setName] = useState("Riya");
  return <PackagingStep value={name} onChange={setName} />;
}

describe("PackagingStep", () => {
  it("previews the name on the paper tag as you type, up to 40 characters", async () => {
    render(<Harness />);
    const input = screen.getByLabelText("name for your packaging");
    expect(input).toHaveValue("Riya");
    expect(input).toHaveAttribute("maxLength", "40");
    expect(screen.getByTestId("tag-name")).toHaveTextContent("Riya");
    await userEvent.clear(input);
    await userEvent.type(input, "Meher");
    expect(screen.getByTestId("tag-name")).toHaveTextContent("Meher");
  });
});
