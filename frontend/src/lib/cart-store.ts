import { create } from "zustand";
import { createJSONStorage, persist, type StateStorage } from "zustand/middleware";
import type { Size } from "./types";

export const CART_STORAGE_KEY = "daze_cart_v1";
export const MAX_PER_LINE = 5;
const SIZES: readonly string[] = ["XS", "S", "M", "L"];

/** Display data only. The server re-prices every line at checkout (Plan 2). */
export type CartItem = { slug: string; name: string; size: Size; salePrice: number; mrp: number; image: string | null; qty: number };

type CartState = {
  items: CartItem[];
  add: (item: Omit<CartItem, "qty">, qty?: number) => void;
  setQty: (slug: string, size: string, qty: number) => void;
  remove: (slug: string, size: string) => void;
  clear: () => void;
  replaceAll: (items: CartItem[]) => void;
  count: () => number;
  subtotal: () => number;
};

const clamp = (n: number) => Math.max(0, Math.min(MAX_PER_LINE, Math.floor(n)));

function isCartItem(v: unknown): v is CartItem {
  const o = v as Record<string, unknown>;
  return (
    !!o && typeof o.slug === "string" && /^[a-z0-9-]{1,60}$/.test(o.slug) && typeof o.name === "string" &&
    typeof o.size === "string" && SIZES.includes(o.size) && Number.isInteger(o.salePrice) && Number.isInteger(o.mrp) &&
    Number.isInteger(o.qty) && (o.qty as number) > 0 && (o.image === null || typeof o.image === "string")
  );
}

/** localStorage that never throws: blocked storage or corrupt JSON just means an empty bag. */
const safeStorage: StateStorage = {
  getItem: (name) => {
    try {
      const raw = localStorage.getItem(name);
      if (raw === null) return null;
      JSON.parse(raw);
      return raw;
    } catch {
      return null;
    }
  },
  setItem: (name, value) => {
    try {
      localStorage.setItem(name, value);
    } catch {
      /* storage full or blocked */
    }
  },
  removeItem: (name) => {
    try {
      localStorage.removeItem(name);
    } catch {
      /* ignore */
    }
  },
};

export const useCart = create<CartState>()(
  persist(
    (set, get) => ({
      items: [],
      add: (item, qty = 1) =>
        set((s) => {
          const existing = s.items.find((i) => i.slug === item.slug && i.size === item.size);
          if (existing) {
            return { items: s.items.map((i) => (i === existing ? { ...i, qty: clamp(i.qty + qty) } : i)) };
          }
          return { items: [...s.items, { ...item, qty: clamp(qty) || 1 }] };
        }),
      setQty: (slug, size, qty) =>
        set((s) => ({
          items: s.items
            .map((i) => (i.slug === slug && i.size === size ? { ...i, qty: clamp(qty) } : i))
            .filter((i) => i.qty > 0),
        })),
      remove: (slug, size) => set((s) => ({ items: s.items.filter((i) => !(i.slug === slug && i.size === size)) })),
      clear: () => set({ items: [] }),
      replaceAll: (items) => set({ items: items.filter(isCartItem).map((i) => ({ ...i, qty: clamp(i.qty) })).filter((i) => i.qty > 0) }),
      count: () => get().items.reduce((n, i) => n + i.qty, 0),
      subtotal: () => get().items.reduce((n, i) => n + i.salePrice * i.qty, 0),
    }),
    {
      name: CART_STORAGE_KEY,
      version: 1,
      storage: createJSONStorage(() => safeStorage),
      partialize: (s) => ({ items: s.items }),
      merge: (persisted, current) => {
        const items = (persisted as { items?: unknown })?.items;
        return { ...current, items: Array.isArray(items) ? items.filter(isCartItem).map((i) => ({ ...i, qty: clamp(i.qty) })) : [] };
      },
      skipHydration: true,
    },
  ),
);

/** UI state for the bag drawer (not persisted). */
export const useBagDrawer = create<{ open: boolean; setOpen: (open: boolean) => void }>((set) => ({
  open: false,
  setOpen: (open) => set({ open }),
}));
