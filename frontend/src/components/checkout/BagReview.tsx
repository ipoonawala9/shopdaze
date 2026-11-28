"use client";

import Image from "next/image";
import { useEffect } from "react";
import { formatPaise } from "@/lib/format";
import type { CartLineView, CartView } from "@/lib/orders";

function problemText(l: CartLineView): string | null {
  switch (l.problem) {
    case "SOLD_OUT": return "sold out — remove it to continue";
    case "UNAVAILABLE": return "no longer available — remove it to continue";
    case "ONLY_N_LEFT": return `only ${l.available} left in ${l.size}`;
    default: return null;
  }
}

export function BagReview({ cart, onReadyChange, onFix }: { cart: CartView; onReadyChange(ready: boolean): void; onFix(): void }) {
  useEffect(() => onReadyChange(cart.checkoutReady), [cart.checkoutReady, onReadyChange]);
  const hasProblems = cart.lines.some((l) => l.problem);
  return (
    <div>
      <ul className="divide-y divide-line">
        {cart.lines.map((l) => {
          const problem = problemText(l);
          return (
            <li key={`${l.slug}-${l.size}`} className="flex gap-4 py-4">
              <div className="relative h-24 w-[72px] shrink-0 overflow-hidden rounded-xl bg-blush">
                {l.image && <Image src={l.image} alt="" fill sizes="72px" className="object-cover" />}
              </div>
              <div className="flex flex-1 items-start justify-between gap-3 text-sm">
                <div>
                  <p className="font-medium">{l.name}</p>
                  <p className="text-muted">size {l.size} · qty {l.qty}</p>
                  {problem && <p className="mt-1 text-pink-deep" role="status">{problem}</p>}
                </div>
                <p>{formatPaise(l.unitPrice * l.qty)}</p>
              </div>
            </li>
          );
        })}
      </ul>
      {hasProblems && (
        <button type="button" onClick={onFix} className="mt-3 rounded-full border border-ink px-5 py-2.5 text-sm lowercase hover:bg-ink hover:text-cream">
          fix my bag
        </button>
      )}
    </div>
  );
}
