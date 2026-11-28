import type { Size } from "./types";

export type CartProblem = "UNAVAILABLE" | "SOLD_OUT" | "ONLY_N_LEFT" | null;

export type CartLineView = {
  slug: string; name: string; size: string; image: string | null; unitPrice: number; mrp: number; qty: number; available: number; problem: CartProblem;
};
export type CartView = { lines: CartLineView[]; subtotal: number; count: number; checkoutReady: boolean };
export type CartLineInput = { slug: string; size: Size | string; qty: number };

export type ShippingMethod = "STANDARD" | "EXPRESS";
export type ShippingOption = { method: ShippingMethod; label: string; feePaise: number; estimate: string };
export type CheckoutQuote = { cart: CartView; shippingOptions: ShippingOption[]; selectedMethod: ShippingMethod; shippingFee: number; total: number };

export type CheckoutSession = {
  orderNumber: string; razorpayOrderId: string; amount: number; currency: string; keyId: string; businessName: string;
  prefill: { name: string; email: string; contact: string }; expiresAt: string;
};
export type PaymentConfirmation = { orderNumber: string; status: string };
export type PlaceOrderPayload = { addressId: string; shippingMethod: ShippingMethod; packagingName: string };

export type OrderSummary = { number: string; status: string; statusLabel: string; createdAt: string; total: number; itemCount: number; firstImage: string | null };
export type OrderDetail = {
  number: string; status: string; statusLabel: string; createdAt: string; paidAt: string | null;
  items: { slug: string; name: string; size: string; image: string | null; qty: number; unitPrice: number; lineTotal: number }[];
  subtotal: number; shipping: number; total: number; shippingMethod: ShippingMethod; packagingName: string;
  shipTo: { name: string; phone: string; line1: string; line2: string | null; city: string; state: string; pincode: string };
  receiptAvailable: boolean; canRetryPayment: boolean; paymentReference: string | null;
};
