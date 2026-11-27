import { render, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

vi.mock("next/navigation", () => ({ usePathname: () => "/", useRouter: () => ({ push: vi.fn() }) }));
import { Header } from "./Header";


describe("Header", () => {
  it("shows the lowercase navigation and the trademark mark", () => {
    render(<Header />);
    const nav = screen.getByRole("navigation", { name: "main" });
    for (const label of ["shop all", "sets", "tops", "dresses", "bottoms", "categories", "about"]) {
      expect(within(nav).getByRole("link", { name: label })).toBeInTheDocument();
    }
    expect(within(nav).getByRole("link", { name: "sets" })).toHaveAttribute("href", "/shop/sets");
    expect(screen.getAllByText("™").length).toBeGreaterThan(0);
    expect(screen.getByRole("button", { name: "search" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /bag/ })).toBeInTheDocument();
  });
});
