import { beforeEach, describe, expect, it } from "vitest";
import { CART_STORAGE_KEY, type CartItem, useCart } from "./cart-store";

const avocadoM: Omit<CartItem, "qty"> = { slug: "avocado-set", name: "Avocado Set", size: "M", salePrice: 127400, mrp: 169900, image: "/products/avocado-set/1.webp" };
const cherryS: Omit<CartItem, "qty"> = { slug: "cherry-berry-top", name: "Cherry Berry Top", size: "S", salePrice: 89900, mrp: 119900, image: "/products/cherry-berry-top/1.webp" };

describe("cart store", () => {
  beforeEach(() => {
    localStorage.clear();
    useCart.getState().clear();
  });

  it("merges the same product and size into one line", () => {
    useCart.getState().add(avocadoM);
    useCart.getState().add(avocadoM);
    expect(useCart.getState().items).toHaveLength(1);
    expect(useCart.getState().items[0].qty).toBe(2);
  });

  it("keeps different sizes as separate lines", () => {
    useCart.getState().add(avocadoM);
    useCart.getState().add({ ...avocadoM, size: "L" });
    expect(useCart.getState().items).toHaveLength(2);
  });

  it("caps each line at 5", () => {
    useCart.getState().add(avocadoM, 4);
    useCart.getState().add(avocadoM, 4);
    expect(useCart.getState().items[0].qty).toBe(5);
    useCart.getState().setQty("avocado-set", "M", 99);
    expect(useCart.getState().items[0].qty).toBe(5);
  });

  it("removes a line when quantity is set to 0", () => {
    useCart.getState().add(avocadoM);
    useCart.getState().setQty("avocado-set", "M", 0);
    expect(useCart.getState().items).toEqual([]);
  });

  it("sums sale prices for the subtotal and counts pieces", () => {
    useCart.getState().add(avocadoM, 2);
    useCart.getState().add(cherryS);
    expect(useCart.getState().subtotal()).toBe(344700);
    expect(useCart.getState().count()).toBe(3);
  });

  it("persists to localStorage", () => {
    useCart.getState().add(cherryS);
    const saved = JSON.parse(localStorage.getItem(CART_STORAGE_KEY) ?? "{}");
    expect(saved.state.items[0].slug).toBe("cherry-berry-top");
  });

  it("recovers from corrupt storage with an empty bag", async () => {
    localStorage.setItem(CART_STORAGE_KEY, "{bad");
    await useCart.persist.rehydrate();
    expect(useCart.getState().items).toEqual([]);
  });

  it("drops malformed lines from storage", async () => {
    localStorage.setItem(CART_STORAGE_KEY, JSON.stringify({ state: { items: [{ slug: "x", qty: "lots" }, { ...cherryS, qty: 1 }] }, version: 1 }));
    await useCart.persist.rehydrate();
    expect(useCart.getState().items.map((i) => i.slug)).toEqual(["cherry-berry-top"]);
  });
});
