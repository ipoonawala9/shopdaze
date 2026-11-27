import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import ErrorPage from "./error";

describe("error page", () => {
  it("explains the problem in the brand's voice and lets the shopper retry", async () => {
    const reset = vi.fn();
    vi.spyOn(console, "error").mockImplementation(() => {});
    render(<ErrorPage error={new Error("api 400 for /api/products")} reset={reset} />);
    expect(screen.getByRole("heading", { name: /something went wrong/ })).toBeInTheDocument();
    expect(screen.queryByText(/api 400/)).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "try again" }));
    expect(reset).toHaveBeenCalled();
    expect(screen.getByRole("link", { name: "go to the shop" })).toHaveAttribute("href", "/shop");
  });
});
