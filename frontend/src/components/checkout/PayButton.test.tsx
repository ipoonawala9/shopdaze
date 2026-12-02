import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const push = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ push }) }));
const launchPayment = vi.fn();
vi.mock("@/lib/payments", async (orig) => ({ ...(await orig<typeof import("@/lib/payments")>()), launchPayment: (...a: unknown[]) => launchPayment(...a) }));

import { useCart } from "@/lib/cart-store";
import { PaymentDismissed } from "@/lib/payments";
import { PayButton } from "./PayButton";

const session = { orderNumber: "DZ-10001", razorpayOrderId: "order_A", amount: 264700, currency: "INR", keyId: "k", businessName: "Dazé", prefill: { name: "R", email: "r@x.com", contact: "9" }, expiresAt: "x" };
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });

describe("PayButton", () => {
  beforeEach(() => {
    launchPayment.mockReset();
    push.mockReset();
    document.cookie = "XSRF-TOKEN=t; path=/";
    sessionStorage.clear();
    useCart.getState().clear();
    useCart.getState().add({ slug: "avocado-set", name: "Avocado Set", size: "M", salePrice: 127400, mrp: 169900, image: null });
  });
  afterEach(() => vi.unstubAllGlobals());

  const onTotalChanged = async () => null;
  const payload = () => ({ addressId: "a1", shippingMethod: "STANDARD" as const, packagingName: "Riya" });

  it("places the order once, pays, verifies, clears the bag and opens the order", async () => {
    const fetchMock = vi.fn().mockImplementation(async (url: string) =>
      url.endsWith("/verify") ? json(200, { orderNumber: "DZ-10001", status: "PAID" }) : json(200, session));
    vi.stubGlobal("fetch", fetchMock);
    launchPayment.mockResolvedValue({ razorpayOrderId: "order_A", razorpayPaymentId: "pay_1", razorpaySignature: "s" });
    render(<PayButton total={264700} payload={payload} disabled={false} onCartProblem={() => {}} onTotalChanged={onTotalChanged} />);
    const button = screen.getByRole("button", { name: "pay ₹2,647" });
    await userEvent.dblClick(button);
    await vi.waitFor(() => expect(push).toHaveBeenCalledWith("/orders/DZ-10001?new=1"));
    const checkoutCalls = fetchMock.mock.calls.filter(([u]) => u === "/api/account/checkout");
    expect(checkoutCalls).toHaveLength(1);
    expect(JSON.parse(checkoutCalls[0][1].body).idempotencyKey).toMatch(/^[0-9a-f-]{36}$/);
    expect(useCart.getState().items).toEqual([]);
    expect(sessionStorage.getItem("daze_checkout_attempt")).toBeNull();
  });

  it("starts a fresh attempt when the delivery details change after closing Razorpay", async () => {
    const fetchMock = vi.fn().mockResolvedValue(json(200, session));
    vi.stubGlobal("fetch", fetchMock);
    launchPayment.mockRejectedValue(new PaymentDismissed());
    let method: "STANDARD" | "EXPRESS" = "STANDARD";
    render(<PayButton total={264700} payload={() => ({ addressId: "a1", shippingMethod: method, packagingName: "Riya" })} disabled={false} onCartProblem={() => {}} onTotalChanged={onTotalChanged} />);
    await userEvent.click(screen.getByRole("button", { name: "pay ₹2,647" }));
    await screen.findByText(/holding your sizes/);
    method = "EXPRESS";
    await userEvent.click(screen.getByRole("button", { name: "pay ₹2,647" }));
    await vi.waitFor(() => expect(fetchMock.mock.calls.filter(([u]) => u === "/api/account/checkout")).toHaveLength(2));
    const keys = fetchMock.mock.calls.filter(([u]) => u === "/api/account/checkout").map(([, init]) => JSON.parse(init.body).idempotencyKey);
    expect(keys[0]).not.toEqual(keys[1]);
  });

  it("never charges a total the shopper hasn't seen: shows it, then resumes the same order", async () => {
    const fetchMock = vi.fn().mockImplementation(async (url: string) =>
      url.endsWith("/verify") ? json(200, { orderNumber: "DZ-10001", status: "PAID" }) : json(200, { ...session, amount: 274700 }));
    vi.stubGlobal("fetch", fetchMock);
    launchPayment.mockRejectedValue(new PaymentDismissed());
    const onTotalChanged = vi.fn().mockResolvedValue(274700);
    const props = { payload, disabled: false, onCartProblem: () => {}, onTotalChanged };
    const { rerender } = render(<PayButton total={264700} {...props} />);
    await userEvent.click(screen.getByRole("button", { name: "pay ₹2,647" }));
    expect(await screen.findByText("the total changed to ₹2,747 — tap pay again")).toBeInTheDocument();
    expect(launchPayment).not.toHaveBeenCalled();
    expect(onTotalChanged).toHaveBeenCalledTimes(1); // the summary refreshes too

    rerender(<PayButton total={274700} {...props} />);
    await userEvent.click(screen.getByRole("button", { name: "pay ₹2,747" }));
    await vi.waitFor(() => expect(launchPayment).toHaveBeenCalledTimes(1));
    const keys = fetchMock.mock.calls.filter(([u]) => u === "/api/account/checkout").map(([, init]) => JSON.parse(init.body).idempotencyKey);
    expect(keys).toHaveLength(2);
    expect(keys[1]).toEqual(keys[0]);
  });

  it("pays an unpaid order's own total once the shopper has seen it, even if a fresh quote differs", async () => {
    // The order was placed at ₹2,747; the quote has since gone back to ₹2,647.
    vi.stubGlobal("fetch", vi.fn().mockImplementation(async () => json(200, { ...session, amount: 274700 })));
    launchPayment.mockRejectedValue(new PaymentDismissed());
    render(<PayButton total={264700} payload={payload} disabled={false} onCartProblem={() => {}} onTotalChanged={async () => 264700} />);
    await userEvent.click(screen.getByRole("button", { name: "pay ₹2,647" }));
    await screen.findByText("the total changed to ₹2,747 — tap pay again");
    expect(launchPayment).not.toHaveBeenCalled();
    await userEvent.click(screen.getByRole("button", { name: "pay ₹2,747" }));
    await vi.waitFor(() => expect(launchPayment).toHaveBeenCalledTimes(1));
  });

  it("stops and shows the new total when the server says the checkout changed", async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(json(409, { detail: "changed", code: "CHECKOUT_CHANGED" }))
      .mockImplementation(async () => json(200, { ...session, amount: 274700 }));
    vi.stubGlobal("fetch", fetchMock);
    launchPayment.mockRejectedValue(new PaymentDismissed());
    const props = { payload, disabled: false, onCartProblem: () => {}, onTotalChanged: vi.fn().mockResolvedValue(274700) };
    const { rerender } = render(<PayButton total={264700} {...props} />);
    await userEvent.click(screen.getByRole("button", { name: "pay ₹2,647" }));
    expect(await screen.findByText("the total changed to ₹2,747 — tap pay again")).toBeInTheDocument();
    expect(launchPayment).not.toHaveBeenCalled();
    expect(fetchMock).toHaveBeenCalledTimes(1); // not placed again by itself
    rerender(<PayButton total={274700} {...props} />);
    await userEvent.click(screen.getByRole("button", { name: "pay ₹2,747" }));
    await vi.waitFor(() => expect(launchPayment).toHaveBeenCalledTimes(1));
    const keys = fetchMock.mock.calls.map(([, init]) => JSON.parse(init.body).idempotencyKey);
    expect(keys).toHaveLength(2);
    expect(keys[0]).not.toEqual(keys[1]); // the server cancelled the outdated attempt
  });

  it("asks to check the total when the checkout changed but the quote can't be refreshed", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(409, { detail: "changed", code: "CHECKOUT_CHANGED" })));
    render(<PayButton total={264700} payload={payload} disabled={false} onCartProblem={() => {}} onTotalChanged={async () => null} />);
    await userEvent.click(screen.getByRole("button", { name: "pay ₹2,647" }));
    expect(await screen.findByText("your order changed — check the total and tap pay again")).toBeInTheDocument();
    expect(launchPayment).not.toHaveBeenCalled();
  });

  it("sends the shopper to their order instead of charging again when it's already paid", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(409, { detail: "this order is already paid", code: "ALREADY_PAID", orderNumber: "DZ-10001", status: "PAID" })));
    render(<PayButton total={264700} payload={payload} disabled={false} onCartProblem={() => {}} onTotalChanged={onTotalChanged} />);
    await userEvent.click(screen.getByRole("button", { name: "pay ₹2,647" }));
    await vi.waitFor(() => expect(push).toHaveBeenCalledWith("/orders/DZ-10001"));
    expect(launchPayment).not.toHaveBeenCalled();
    expect(useCart.getState().items).toEqual([]);
  });

  it("keeps the order and explains the hold when the shopper closes Razorpay", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(200, session)));
    launchPayment.mockRejectedValue(new PaymentDismissed());
    render(<PayButton total={264700} payload={payload} disabled={false} onCartProblem={() => {}} onTotalChanged={onTotalChanged} />);
    await userEvent.click(screen.getByRole("button", { name: "pay ₹2,647" }));
    expect(await screen.findByText(/we're holding your sizes for 15 minutes/)).toBeInTheDocument();
    expect(sessionStorage.getItem("daze_checkout_attempt")).not.toBeNull();
    expect(useCart.getState().items).toHaveLength(1);
  });
});
