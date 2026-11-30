import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { OrderItem } from "@/lib/orders";
import { ExchangeDialog } from "./ExchangeDialog";

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });

const item: OrderItem = {
  id: "11111111-1111-1111-1111-111111111111", slug: "avocado-set", name: "Avocado Set", size: "M", image: null, qty: 1,
  unitPrice: 127400, lineTotal: 127400,
  exchange: { eligible: true, deadline: "2026-12-03T13:10:00Z", status: null, requestedSize: null, qty: null, note: null },
};

function stubApi(response: Response) {
  document.cookie = "XSRF-TOKEN=test-token";
  const fetchMock = vi.fn().mockImplementation((url: string) => Promise.resolve(url.endsWith("/exchanges") ? response : json({})));
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

describe("ExchangeDialog", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("doesn't offer the size they already have", () => {
    render(<ExchangeDialog open onClose={() => {}} orderNumber="DZ-10001" item={item} onRequested={() => {}} />);
    const sizes = screen.getAllByRole("radio").map((r) => r.getAttribute("aria-label"));
    expect(sizes).toEqual(["XS", "S", "L"]);
    expect(screen.queryByLabelText("how many")).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: /exchange policy/ })).toHaveAttribute("href", "/policies/returns-exchanges");
  });

  it("uses visible, focusable size controls (keyboard focus shows)", () => {
    render(<ExchangeDialog open onClose={() => {}} orderNumber="DZ-10001" item={item} onRequested={() => {}} />);
    const l = screen.getByRole("radio", { name: "L" });
    expect(l.tagName).toBe("BUTTON");
    expect(l).not.toHaveClass("sr-only");
  });

  it("needs a size and a reason before sending", async () => {
    render(<ExchangeDialog open onClose={() => {}} orderNumber="DZ-10001" item={item} onRequested={() => {}} />);
    const send = screen.getByRole("button", { name: "send request" });
    expect(send).toBeDisabled();
    await userEvent.click(screen.getByRole("radio", { name: "L" }));
    expect(send).toBeDisabled();
    await userEvent.type(screen.getByLabelText("what's not right about the fit?"), "too tight");
    expect(send).toBeEnabled();
  });

  it("sends the request and reports back", async () => {
    const fetchMock = stubApi(json({ id: "x", status: "REQUESTED" }, 201));
    const onRequested = vi.fn();
    const onClose = vi.fn();
    render(<ExchangeDialog open onClose={onClose} orderNumber="DZ-10001" item={{ ...item, qty: 2 }} onRequested={onRequested} />);
    await userEvent.click(screen.getByRole("radio", { name: "L" }));
    await userEvent.selectOptions(screen.getByLabelText("how many"), "1");
    await userEvent.type(screen.getByLabelText("what's not right about the fit?"), "too tight at the waist");
    await userEvent.click(screen.getByRole("button", { name: "send request" }));
    const call = fetchMock.mock.calls.find((c) => String(c[0]).endsWith("/exchanges"))!;
    expect(call[0]).toBe("/api/account/orders/DZ-10001/exchanges");
    expect(JSON.parse(call[1].body)).toEqual({ itemId: item.id, size: "L", qty: 1, reason: "too tight at the waist" });
    expect(onRequested).toHaveBeenCalled();
    expect(onClose).toHaveBeenCalled();
  });

  it("shows the API's message when it's refused", async () => {
    stubApi(json({ detail: "the 48-hour exchange window for this order has closed" }, 410));
    render(<ExchangeDialog open onClose={() => {}} orderNumber="DZ-10001" item={item} onRequested={() => {}} />);
    await userEvent.click(screen.getByRole("radio", { name: "L" }));
    await userEvent.type(screen.getByLabelText("what's not right about the fit?"), "too tight");
    await userEvent.click(screen.getByRole("button", { name: "send request" }));
    expect(await screen.findByText("the 48-hour exchange window for this order has closed")).toBeInTheDocument();
  });
});
