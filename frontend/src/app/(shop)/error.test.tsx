import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { useMenu } from "@/lib/menu-store";
import ShopError from "./error";

describe("shop error page", () => {
  it("tellsTheHeaderThereIsNoHero", () => {
    vi.spyOn(console, "error").mockImplementation(() => {});
    const { unmount } = render(<ShopError error={new Error("api down")} reset={() => {}} />);
    expect(screen.getByRole("heading", { name: /something went wrong/ })).toBeInTheDocument();
    expect(useMenu.getState().plainTop).toBe(true);
    unmount();
    expect(useMenu.getState().plainTop).toBe(false);
  });
});
