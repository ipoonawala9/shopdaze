"use client";

import Link from "next/link";
import { Drawer } from "@/components/ui/Drawer";
import { useCart } from "@/lib/cart-store";
import { formatPaise } from "@/lib/format";
import { CartLine } from "./CartLine";

export function CartDrawer({ open, onClose }: { open: boolean; onClose: () => void }) {
  const items = useCart((s) => s.items);
  const subtotal = items.reduce((n, i) => n + i.salePrice * i.qty, 0);
  const count = items.reduce((n, i) => n + i.qty, 0);

  return (
    <Drawer
      open={open}
      onClose={onClose}
      title={count ? `your bag (${count})` : "your bag"}
      footer={
        items.length > 0 && (
          <div className="space-y-3">
            <div className="flex items-baseline justify-between">
              <span className="text-sm lowercase">subtotal</span>
              <span className="text-lg font-medium">{formatPaise(subtotal)}</span>
            </div>
            <p className="text-xs text-muted">shipping calculated at checkout · packed with your name on it</p>
            <Link href="/checkout" onClick={onClose} className="block rounded-full bg-ink py-3.5 text-center text-sm lowercase text-cream hover:bg-pink-deep">
              checkout
            </Link>
          </div>
        )
      }
    >
      {items.length === 0 ? (
        <div className="py-16 text-center">
          <p className="font-display text-2xl lowercase">your bag is empty</p>
          <p className="mt-2 text-sm text-muted">the menu&apos;s open — find something you love.</p>
          <Link href="/shop" onClick={onClose} className="mt-6 inline-block rounded-full border border-ink px-6 py-2.5 text-sm lowercase hover:bg-ink hover:text-cream">
            shop all
          </Link>
        </div>
      ) : (
        <ul className="divide-y divide-line">
          {items.map((item) => <CartLine key={`${item.slug}-${item.size}`} item={item} onNavigate={onClose} />)}
        </ul>
      )}
    </Drawer>
  );
}
