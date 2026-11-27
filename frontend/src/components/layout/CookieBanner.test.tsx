import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it } from "vitest";
import { CookieBanner } from "./CookieBanner";

describe("CookieBanner", () => {
  it("shows until a choice is made, then remembers it", async () => {
    render(<CookieBanner />);
    const essential = await screen.findByRole("button", { name: "essential only" });
    expect(screen.getByRole("button", { name: "accept all" })).toBeInTheDocument();
    await userEvent.click(essential);
    expect(document.cookie).toContain("daze_consent=essential");
    expect(screen.queryByRole("button", { name: "accept all" })).not.toBeInTheDocument();
  });

  it("stays hidden when consent already exists", () => {
    document.cookie = "daze_consent=all; path=/";
    render(<CookieBanner />);
    expect(screen.queryByRole("button", { name: "accept all" })).not.toBeInTheDocument();
  });
});
