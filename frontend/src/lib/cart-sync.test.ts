import { describe, expect, it } from "vitest";
import type { CartItem } from "./cart-store";
import { unionCarts } from "./cart-sync";
import type { CartLineView } from "./orders";

const local = (slug: string, size: CartItem["size"], qty: number): CartItem => ({ slug, name: slug, size, salePrice: 100, mrp: 100, image: null, qty });
const server = (slug: string, size: string, qty: number): CartLineView => ({ slug, name: slug, size, image: null, unitPrice: 100, mrp: 100, qty, available: 10, problem: null });

describe("unionCarts", () => {
  it("takes the larger quantity instead of adding, so repeated syncs don't grow the bag", () => {
    expect(unionCarts([local("avocado-set", "M", 2)], [server("avocado-set", "M", 3)])).toEqual([{ slug: "avocado-set", size: "M", qty: 3 }]);
    expect(unionCarts([local("avocado-set", "M", 4)], [server("avocado-set", "M", 1)])).toEqual([{ slug: "avocado-set", size: "M", qty: 4 }]);
  });

  it("caps at 5 and keeps lines that exist on only one side", () => {
    const out = unionCarts([local("a", "S", 7), local("b", "M", 1)], [server("c", "L", 2)]);
    expect(out).toEqual([{ slug: "a", size: "S", qty: 5 }, { slug: "b", size: "M", qty: 1 }, { slug: "c", size: "L", qty: 2 }]);
  });
});
