import { apiFetch } from "./api";
import type { ShippingOption } from "./orders";

export type DeliveryCheck = { pincode: string; serviceable: boolean; options: ShippingOption[] };

export const PINCODE = /^[1-9]\d{5}$/;

/** "Can Dazé deliver here, and for how much?" for the product page. */
export function checkDelivery(pincode: string, slug?: string): Promise<DeliveryCheck> {
  const params = new URLSearchParams({ pincode });
  if (slug) params.set("slug", slug);
  return apiFetch<DeliveryCheck>(`/api/shipping/check?${params.toString()}`);
}
