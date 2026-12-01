import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { TrackForm } from "./TrackForm";

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });

function stubApi(trackResponse: Response) {
  document.cookie = "XSRF-TOKEN=test-token";
  const fetchMock = vi.fn().mockImplementation((url: string) => Promise.resolve(url === "/api/track" ? trackResponse : json({})));
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

async function submit(number: string, email: string) {
  await userEvent.type(screen.getByLabelText("order number"), number);
  await userEvent.type(screen.getByLabelText("email used at checkout"), email);
  await userEvent.click(screen.getByRole("button", { name: "track" }));
}

describe("TrackForm", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("sends a trimmed, upper-cased order number", async () => {
    const fetchMock = stubApi(json({ orderNumber: "DZ-10001", statusLabel: "confirmed", placedAt: "2026-11-27T10:00:00Z", deliveryCity: "Mumbai", tracking: null }));
    render(<TrackForm />);
    await submit(" dz-10001 ", "riya@example.com");
    const call = fetchMock.mock.calls.find((c) => c[0] === "/api/track")!;
    expect(JSON.parse(call[1].body)).toEqual({ orderNumber: "DZ-10001", email: "riya@example.com" });
  });

  it("shows the API's message when nothing matches", async () => {
    stubApi(json({ detail: "we couldn't find an order with those details" }, 404));
    render(<TrackForm />);
    await submit("DZ-10001", "wrong@example.com");
    expect(await screen.findByText("we couldn't find an order with those details")).toBeInTheDocument();
  });

  it("says it's packed soon when there's no tracking yet", async () => {
    stubApi(json({ orderNumber: "DZ-10001", statusLabel: "confirmed", placedAt: "2026-11-27T10:00:00Z", deliveryCity: "Mumbai", tracking: null }));
    render(<TrackForm />);
    await submit("DZ-10001", "riya@example.com");
    expect(await screen.findByText("packed soon — we'll email tracking once it ships")).toBeInTheDocument();
    expect(screen.getByText("DZ-10001")).toBeInTheDocument();
  });

  it("asks to wait when rate limited", async () => {
    stubApi(json({ detail: "too many requests" }, 429));
    render(<TrackForm />);
    await submit("DZ-10001", "riya@example.com");
    expect(await screen.findByText("too many tries — wait a few minutes")).toBeInTheDocument();
  });
});
