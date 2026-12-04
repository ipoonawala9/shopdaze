import { act, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { reopenConsent } from "@/lib/consent";
import { CookieBanner } from "./CookieBanner";

describe("CookieBanner", () => {
  afterEach(() => {
    document.cookie = "daze_consent=; Max-Age=0; Path=/";
    vi.unstubAllGlobals();
  });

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

  it("cookieChoicesReopensTheBanner", async () => {
    document.cookie = "daze_consent=all; path=/";
    render(<CookieBanner />);
    expect(screen.queryByRole("button", { name: "accept all" })).not.toBeInTheDocument();
    act(() => reopenConsent());
    expect(await screen.findByRole("button", { name: "accept all" })).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "accept all" }));
    expect(screen.queryByRole("button", { name: "accept all" })).not.toBeInTheDocument();
  });

  it("choosingEssentialForgets", async () => {
    document.cookie = "XSRF-TOKEN=t; Path=/";
    const fetchMock = vi.fn<(url: string, init?: RequestInit) => Promise<Response>>(async () => new Response(null, { status: 204 }));
    vi.stubGlobal("fetch", fetchMock);
    document.cookie = "daze_consent=all; path=/";
    localStorage.setItem("daze_recent", JSON.stringify(["avocado-set"]));
    render(<CookieBanner />);
    act(() => reopenConsent());
    await userEvent.click(await screen.findByRole("button", { name: "essential only" }));
    expect(document.cookie).toContain("daze_consent=essential");
    await vi.waitFor(() => expect(fetchMock.mock.calls.some(([u]) => u === "/api/events/forget")).toBe(true));
    expect(localStorage.getItem("daze_recent")).toBeNull();
  });
});
