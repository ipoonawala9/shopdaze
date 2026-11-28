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

  const payload = () => ({ addressId: "a1", shippingMethod: "STANDARD" as const, packagingName: "Riya" });

  it("places the order once, pays, verifies, clears the bag and opens the order", async () => {
    const fetchMock = vi.fn().mockImplementation(async (url: string) =>
      url.endsWith("/verify") ? json(200, { orderNumber: "DZ-10001", status: "PAID" }) : json(200, session));
    vi.stubGlobal("fetch", fetchMock);
    launchPayment.mockResolvedValue({ razorpayOrderId: "order_A", razorpayPaymentId: "pay_1", razorpaySignature: "s" });
    render(<PayButton total={264700} payload={payload} disabled={false} onCartProblem={() => {}} />);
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
    render(<PayButton total={264700} payload={() => ({ addressId: "a1", shippingMethod: method, packagingName: "Riya" })} disabled={false} onCartProblem={() => {}} />);
    await userEvent.click(screen.getByRole("button", { name: "pay ₹2,647" }));
    await screen.findByText(/holding your sizes/);
    method = "EXPRESS";
    await userEvent.click(screen.getByRole("button", { name: "pay ₹2,647" }));
    await vi.waitFor(() => expect(fetchMock.mock.calls.filter(([u]) => u === "/api/account/checkout")).toHaveLength(2));
    const keys = fetchMock.mock.calls.filter(([u]) => u === "/api/account/checkout").map(([, init]) => JSON.parse(init.body).idempotencyKey);
    expect(keys[0]).not.toEqual(keys[1]);
  });

  it("retries once with a fresh key when the server says the checkout changed", async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(json(409, { detail: "changed", code: "CHECKOUT_CHANGED" }))
      .mockResolvedValue(json(200, session));
    vi.stubGlobal("fetch", fetchMock);
    launchPayment.mockRejectedValue(new PaymentDismissed());
    render(<PayButton total={264700} payload={payload} disabled={false} onCartProblem={() => {}} />);
    await userEvent.click(screen.getByRole("button", { name: "pay ₹2,647" }));
    await vi.waitFor(() => expect(launchPayment).toHaveBeenCalled());
    const keys = fetchMock.mock.calls.filter(([u]) => u === "/api/account/checkout").map(([, init]) => JSON.parse(init.body).idempotencyKey);
    expect(keys).toHaveLength(2);
    expect(keys[0]).not.toEqual(keys[1]);
  });

  it("sends the shopper to their order instead of charging again when it's already paid", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(409, { detail: "this order is already paid", code: "ALREADY_PAID", orderNumber: "DZ-10001", status: "PAID" })));
    render(<PayButton total={264700} payload={payload} disabled={false} onCartProblem={() => {}} />);
    await userEvent.click(screen.getByRole("button", { name: "pay ₹2,647" }));
    await vi.waitFor(() => expect(push).toHaveBeenCalledWith("/orders/DZ-10001"));
    expect(launchPayment).not.toHaveBeenCalled();
    expect(useCart.getState().items).toEqual([]);
  });

  it("keeps the order and explains the hold when the shopper closes Razorpay", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(200, session)));
    launchPayment.mockRejectedValue(new PaymentDismissed());
    render(<PayButton total={264700} payload={payload} disabled={false} onCartProblem={() => {}} />);
    await userEvent.click(screen.getByRole("button", { name: "pay ₹2,647" }));
    expect(await screen.findByText(/we're holding your sizes for 15 minutes/)).toBeInTheDocument();
    expect(sessionStorage.getItem("daze_checkout_attempt")).not.toBeNull();
    expect(useCart.getState().items).toHaveLength(1);
  });
});
