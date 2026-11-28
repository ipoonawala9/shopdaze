import { apiFetch } from "./api";
import type { CheckoutSession } from "./orders";

export type PaymentResult = { razorpayOrderId: string; razorpayPaymentId: string; razorpaySignature: string };

/** The shopper closed the Razorpay window. The order stays open while its 15-minute hold lasts. */
export class PaymentDismissed extends Error {
  constructor() {
    super("payment not completed");
    this.name = "PaymentDismissed";
  }
}

/** Razorpay reported a failed attempt (declined card, cancelled UPI…). No money was taken. */
export class PaymentFailed extends Error {
  constructor(message = "payment didn't go through — no money was taken. try again or use another method.") {
    super(message);
    this.name = "PaymentFailed";
  }
}

const CHECKOUT_JS = "https://checkout.razorpay.com/v1/checkout.js";

type RazorpayResponse = { razorpay_order_id: string; razorpay_payment_id: string; razorpay_signature: string };
type RazorpayInstance = { open(): void; on(event: string, cb: () => void): void };
type RazorpayCtor = new (options: Record<string, unknown>) => RazorpayInstance;

let scriptPromise: Promise<void> | null = null;

/** Loads Razorpay Checkout once per page. */
export function loadRazorpay(): Promise<void> {
  if ((window as unknown as { Razorpay?: RazorpayCtor }).Razorpay) return Promise.resolve();
  if (!scriptPromise) {
    scriptPromise = new Promise<void>((resolve, reject) => {
      const script = document.createElement("script");
      script.src = CHECKOUT_JS;
      script.async = true;
      script.onload = () => resolve();
      script.onerror = () => {
        scriptPromise = null;
        script.remove();
        reject(new PaymentFailed("couldn't load the payment window — check your connection and try again"));
      };
      document.head.appendChild(script);
    });
  }
  return scriptPromise;
}

/** Opens Razorpay for a checkout session and resolves with the signed result for the server to verify. */
export async function launchPayment(session: CheckoutSession, opts: { onDismiss(): void }): Promise<PaymentResult> {
  if (process.env.NEXT_PUBLIC_PAYMENTS_MODE === "fake") {
    // End-to-end tests only: the backend's e2e profile signs a payment without the Razorpay modal.
    return apiFetch<PaymentResult>(`/api/test/payments/${session.orderNumber}/simulate`, { method: "POST" });
  }
  await loadRazorpay();
  const Razorpay = (window as unknown as { Razorpay: RazorpayCtor }).Razorpay;
  return new Promise<PaymentResult>((resolve, reject) => {
    const rzp = new Razorpay({
      key: session.keyId,
      amount: session.amount,
      currency: session.currency,
      order_id: session.razorpayOrderId,
      name: "Dazé",
      description: `order ${session.orderNumber}`,
      prefill: session.prefill,
      theme: { color: "#C2457E" },
      handler: (r: RazorpayResponse) =>
        resolve({ razorpayOrderId: r.razorpay_order_id, razorpayPaymentId: r.razorpay_payment_id, razorpaySignature: r.razorpay_signature }),
      modal: {
        ondismiss: () => {
          opts.onDismiss();
          reject(new PaymentDismissed());
        },
      },
    });
    rzp.on("payment.failed", () => reject(new PaymentFailed()));
    rzp.open();
  });
}
