import { afterEach, describe, expect, it, vi } from "vitest";
import type { CheckoutSession } from "./orders";

const session: CheckoutSession = {
  orderNumber: "DZ-10001", razorpayOrderId: "order_A", amount: 264700, currency: "INR", keyId: "rzp_test_x",
  businessName: "Dazé", prefill: { name: "Riya", email: "r@example.com", contact: "9284830809" }, expiresAt: "2026-11-28T10:00:00Z",
};

describe("launchPayment", () => {
  afterEach(() => {
    vi.unstubAllEnvs();
    vi.unstubAllGlobals();
    vi.resetModules();
    document.head.querySelectorAll("script").forEach((s) => s.remove());
  });

  it("uses the e2e simulator in fake mode", async () => {
    vi.stubEnv("NEXT_PUBLIC_PAYMENTS_MODE", "fake");
    document.cookie = "XSRF-TOKEN=t; path=/";
    const signed = { razorpayOrderId: "order_A", razorpayPaymentId: "pay_1", razorpaySignature: "sig" };
    const fetchMock = vi.fn().mockResolvedValue(new Response(JSON.stringify(signed), { status: 200, headers: { "content-type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);
    const { launchPayment } = await import("./payments");
    await expect(launchPayment(session, { onDismiss: () => {} })).resolves.toEqual(signed);
    expect(fetchMock.mock.calls[0][0]).toBe("/api/test/payments/DZ-10001/simulate");
  });

  it("loads Razorpay Checkout once even when asked twice", async () => {
    const { loadRazorpay } = await import("./payments");
    void loadRazorpay();
    void loadRazorpay();
    const scripts = document.head.querySelectorAll('script[src="https://checkout.razorpay.com/v1/checkout.js"]');
    expect(scripts).toHaveLength(1);
  });
});
