"use client";

import Image from "next/image";
import Link from "next/link";
import { MinusIcon, PlusIcon } from "@/components/ui/Icons";
import { type CartItem, MAX_PER_LINE, useCart } from "@/lib/cart-store";
import { formatPaise } from "@/lib/format";

export function CartLine({ item, onNavigate }: { item: CartItem; onNavigate?: () => void }) {
  const setQty = useCart((s) => s.setQty);
  const remove = useCart((s) => s.remove);
  const stepper = "grid h-8 w-8 place-items-center rounded-full hover:bg-blush disabled:opacity-30";
  return (
    <li className="flex gap-4 py-4">
      <Link href={`/products/${item.slug}`} onClick={onNavigate} className="relative h-28 w-20 shrink-0 overflow-hidden rounded-xl bg-blush">
        {item.image && <Image src={item.image} alt="" fill sizes="80px" className="object-cover" />}
      </Link>
      <div className="flex flex-1 flex-col">
        <div className="flex items-start justify-between gap-2">
          <div>
            <Link href={`/products/${item.slug}`} onClick={onNavigate} className="text-sm font-medium hover:text-pink-deep">{item.name}</Link>
            <p className="text-xs text-muted">size {item.size}</p>
          </div>
          <p className="text-sm">{formatPaise(item.salePrice * item.qty)}</p>
        </div>
        <div className="mt-auto flex items-center justify-between">
          <div className="flex items-center rounded-full border border-line">
            <button type="button" className={stepper} aria-label={`decrease ${item.name} quantity`} onClick={() => setQty(item.slug, item.size, item.qty - 1)}>
              <MinusIcon width={14} height={14} />
            </button>
            <span className="w-6 text-center text-sm" aria-live="polite">{item.qty}</span>
            <button type="button" className={stepper} aria-label={`increase ${item.name} quantity`} disabled={item.qty >= MAX_PER_LINE} onClick={() => setQty(item.slug, item.size, item.qty + 1)}>
              <PlusIcon width={14} height={14} />
            </button>
          </div>
          <button type="button" onClick={() => remove(item.slug, item.size)} className="text-xs lowercase text-muted underline underline-offset-2 hover:text-ink">
            remove
          </button>
        </div>
      </div>
    </li>
  );
}
