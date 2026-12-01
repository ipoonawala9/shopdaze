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

export type TrackingEvent = { at: string | null; status: string; location: string; detail: string };
export type Tracking = {
  status: "MANIFESTED" | "IN_TRANSIT" | "OUT_FOR_DELIVERY" | "DELIVERED" | "RTO" | "LOST";
  statusLabel: string; waybill: string; shippedAt: string | null; deliveredAt: string | null; events: TrackingEvent[];
};
export type TrackingView = { orderNumber: string; statusLabel: string; placedAt: string; deliveryCity: string; tracking: Tracking | null };

export type OrderSummary = {
  number: string; status: string; statusLabel: string; createdAt: string; total: number; itemCount: number; firstImage: string | null;
  kind: OrderKind;
};
export type OrderKind = "SALE" | "EXCHANGE";
export type ExchangeStatus = "REQUESTED" | "APPROVED" | "REJECTED" | "RECEIVED" | "CANCELLED";
/** Exchange state for one order line: whether a request can be made now, and the latest request. */
export type ItemExchangeState = {
  eligible: boolean; deadline: string | null; status: ExchangeStatus | null; requestedSize: string | null; qty: number | null; note: string | null;
};
export type OrderItem = {
  id: string; slug: string; name: string; size: string; image: string | null; qty: number; unitPrice: number; lineTotal: number;
  exchange: ItemExchangeState | null;
};
export type OrderDetail = {
  number: string; status: string; statusLabel: string; createdAt: string; paidAt: string | null;
  items: OrderItem[];
  subtotal: number; shipping: number; total: number; shippingMethod: ShippingMethod; packagingName: string;
  shipTo: { name: string; phone: string; line1: string; line2: string | null; city: string; state: string; pincode: string };
  receiptAvailable: boolean; canRetryPayment: boolean; paymentReference: string | null; tracking: Tracking | null;
  kind: OrderKind;
};

/** A signed slot for posting one image straight to Cloudinary (from the API). */
export type UploadTicket = {
  uploadUrl: string; apiKey: string; timestamp: number; folder: string; allowedFormats: string; signature: string; maxBytes: number;
};
/** What Cloudinary answered for an upload; forwarded to the API, which checks its signature. */
export type UploadedImage = { publicId: string; version: number; format: string; signature: string };
