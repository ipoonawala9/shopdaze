import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { JoinTheClub } from "./JoinTheClub";

describe("JoinTheClub", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("subscribes the email and confirms", async () => {
    document.cookie = "XSRF-TOKEN=t; path=/";
    const fetchMock = vi.fn().mockResolvedValue(new Response(JSON.stringify({ message: "you're in!" }), { status: 202, headers: { "content-type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);
    render(<JoinTheClub />);
    await userEvent.type(screen.getByLabelText("email address"), "riya@example.com");
    await userEvent.click(screen.getByRole("button", { name: "join" }));
    expect(await screen.findByText(/you're in!/)).toBeInTheDocument();
    expect(fetchMock.mock.calls[0][0]).toBe("/api/newsletter");
    expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({ email: "riya@example.com" });
  });
});
