import { apiFetch } from "./api";
import { type CartItem, MAX_PER_LINE, useCart } from "./cart-store";
import type { CartLineInput, CartLineView, CartView } from "./orders";
import type { Size } from "./types";

/** Union of two bags: same product+size keeps the larger quantity (never the sum), capped at 5. */
export function unionCarts(local: CartItem[], server: CartLineView[]): CartLineInput[] {
  const out = new Map<string, CartLineInput>();
  const put = (slug: string, size: string, qty: number) => {
    const key = `${slug}|${size}`;
    const prev = out.get(key);
    out.set(key, { slug, size, qty: Math.min(MAX_PER_LINE, Math.max(prev?.qty ?? 0, qty)) });
  };
  local.forEach((i) => put(i.slug, i.size, i.qty));
  server.forEach((l) => put(l.slug, l.size, l.qty));
  return [...out.values()];
}

/** The server's view of the bag becomes the local bag, so corrections (caps, removed items) show everywhere. */
function adopt(view: CartView) {
  useCart.getState().replaceAll(
    view.lines.map((l) => ({ slug: l.slug, name: l.name, size: l.size as Size, salePrice: l.unitPrice, mrp: l.mrp, image: l.image, qty: l.qty })),
  );
}

/** After login: combine this device's bag with the account's saved bag, on both sides. */
export async function syncAfterLogin(): Promise<void> {
  const server = await apiFetch<CartView>("/api/account/cart");
  const items = unionCarts(useCart.getState().items, server.lines);
  adopt(await apiFetch<CartView>("/api/account/cart", { method: "PUT", json: { items } }));
}

/** At checkout: the server bag becomes exactly this device's bag, priced and checked by the server. */
export async function pushBagForCheckout(): Promise<CartView> {
  const items = useCart.getState().items.map((i) => ({ slug: i.slug, size: i.size, qty: i.qty }));
  const view = await apiFetch<CartView>("/api/account/cart", { method: "PUT", json: { items } });
  adopt(view);
  return view;
}
