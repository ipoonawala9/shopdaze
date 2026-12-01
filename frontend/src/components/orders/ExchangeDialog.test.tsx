import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { OrderItem, UploadTicket } from "@/lib/orders";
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

  describe("photos", () => {
    const TICKET_URL = "/api/account/uploads/exchange-photo";
    const ticket: UploadTicket = {
      uploadUrl: "https://api.cloudinary.com/v1_1/daze-test/image/upload", apiKey: "key-1", timestamp: 1_700_000_000,
      folder: "daze/exchanges/u1", allowedFormats: "jpg,jpeg,png,webp,heic", signature: "sig-1", maxBytes: 10_485_760,
    };

    function stubPhotos(ticketResponse: Response) {
      document.cookie = "XSRF-TOKEN=test-token";
      vi.stubGlobal("URL", Object.assign(URL, { createObjectURL: vi.fn(() => "blob:preview"), revokeObjectURL: vi.fn() }));
      const fetchMock = vi.fn().mockImplementation((url: string) => {
        if (url === TICKET_URL) return Promise.resolve(ticketResponse);
        if (url === ticket.uploadUrl) {
          return Promise.resolve(json({ public_id: "daze/exchanges/u1/abc", version: 5, format: "jpg", signature: "up-sig", bytes: 3 }));
        }
        if (url.endsWith("/exchanges")) return Promise.resolve(json({ id: "x", status: "REQUESTED" }, 201));
        return Promise.resolve(json({}));
      });
      vi.stubGlobal("fetch", fetchMock);
      return fetchMock;
    }

    it("uploadsPhotoAndSendsIt", async () => {
      const fetchMock = stubPhotos(json(ticket));
      render(<ExchangeDialog open onClose={() => {}} orderNumber="DZ-10001" item={item} onRequested={() => {}} />);
      const input = await screen.findByLabelText("add photos (up to 3)");
      expect(input).toHaveAttribute("accept", "image/*");
      await userEvent.upload(input, new File(["pixels"], "fit.jpg", { type: "image/jpeg" }));
      expect(await screen.findByRole("button", { name: "remove photo 1" })).toBeInTheDocument();

      const up = fetchMock.mock.calls.find((c) => c[0] === ticket.uploadUrl)!;
      expect(up[1].method).toBe("POST");
      expect(up[1].credentials).toBe("omit");
      expect(up[1].headers).toBeUndefined();
      const form = up[1].body as FormData;
      expect(form.get("api_key")).toBe("key-1");
      expect(form.get("timestamp")).toBe("1700000000");
      expect(form.get("folder")).toBe("daze/exchanges/u1");
      expect(form.get("allowed_formats")).toBe("jpg,jpeg,png,webp,heic");
      expect(form.get("signature")).toBe("sig-1");
      expect((form.get("file") as File).name).toBe("fit.jpg");

      await userEvent.click(screen.getByRole("radio", { name: "L" }));
      await userEvent.type(screen.getByLabelText("what's not right about the fit?"), "too tight");
      await userEvent.click(screen.getByRole("button", { name: "send request" }));
      const call = fetchMock.mock.calls.find((c) => String(c[0]).endsWith("/exchanges"))!;
      expect(JSON.parse(call[1].body)).toEqual({
        itemId: item.id, size: "L", qty: 1, reason: "too tight",
        photos: [{ publicId: "daze/exchanges/u1/abc", version: 5, format: "jpg", signature: "up-sig" }],
      });
    });

    it("lets a photo be removed before sending", async () => {
      const fetchMock = stubPhotos(json(ticket));
      render(<ExchangeDialog open onClose={() => {}} orderNumber="DZ-10001" item={item} onRequested={() => {}} />);
      await userEvent.upload(await screen.findByLabelText("add photos (up to 3)"), new File(["p"], "a.png", { type: "image/png" }));
      await userEvent.click(await screen.findByRole("button", { name: "remove photo 1" }));
      expect(screen.queryByRole("button", { name: "remove photo 1" })).not.toBeInTheDocument();
      await userEvent.click(screen.getByRole("radio", { name: "L" }));
      await userEvent.type(screen.getByLabelText("what's not right about the fit?"), "too tight");
      await userEvent.click(screen.getByRole("button", { name: "send request" }));
      const call = fetchMock.mock.calls.find((c) => String(c[0]).endsWith("/exchanges"))!;
      expect(JSON.parse(call[1].body)).not.toHaveProperty("photos");
    });

    it("hidesPhotosWhenUnavailable", async () => {
      const fetchMock = stubPhotos(json({ detail: "photo uploads aren't set up yet" }, 503));
      render(<ExchangeDialog open onClose={() => {}} orderNumber="DZ-10001" item={item} onRequested={() => {}} />);
      await waitFor(() => expect(fetchMock.mock.calls.some((c) => c[0] === TICKET_URL)).toBe(true));
      await new Promise((r) => setTimeout(r, 50));
      expect(screen.queryByLabelText("add photos (up to 3)")).not.toBeInTheDocument();
      expect(screen.getByRole("button", { name: "send request" })).toBeInTheDocument();
    });

    it("refusesLargeFile", async () => {
      const fetchMock = stubPhotos(json(ticket));
      render(<ExchangeDialog open onClose={() => {}} orderNumber="DZ-10001" item={item} onRequested={() => {}} />);
      const big = new File(["x"], "huge.png", { type: "image/png" });
      Object.defineProperty(big, "size", { value: ticket.maxBytes + 1 });
      await userEvent.upload(await screen.findByLabelText("add photos (up to 3)"), big);
      expect(await screen.findByText("that photo is over 10 MB")).toBeInTheDocument();
      expect(fetchMock.mock.calls.some((c) => c[0] === ticket.uploadUrl)).toBe(false);
      expect(screen.queryByRole("button", { name: /remove photo/ })).not.toBeInTheDocument();
    });
  });
});
