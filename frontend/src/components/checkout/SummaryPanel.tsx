import type { ReactNode } from "react";
import { formatPaise } from "@/lib/format";

export function SummaryPanel({ subtotal, count, shippingFee, total, children }: { subtotal: number; count: number; shippingFee: number | null; total: number; children: ReactNode }) {
  return (
    <aside className="rounded-3xl border border-line bg-white/70 p-6 lg:sticky lg:top-24">
      <h2 className="text-xl lowercase">summary</h2>
      <dl className="mt-4 space-y-2 text-sm">
        <div className="flex justify-between"><dt className="text-muted">bag ({count} {count === 1 ? "piece" : "pieces"})</dt><dd>{formatPaise(subtotal)}</dd></div>
        <div className="flex justify-between"><dt className="text-muted">delivery</dt><dd>{shippingFee === null ? "—" : shippingFee === 0 ? "free" : formatPaise(shippingFee)}</dd></div>
        <div className="flex justify-between border-t border-line pt-3 text-base font-medium"><dt>total</dt><dd>{formatPaise(total)}</dd></div>
      </dl>
      <p className="mt-1 text-xs text-muted">inclusive of all charges</p>
      <div className="mt-5">{children}</div>
      <p className="mt-4 text-center text-xs text-muted">secure payment by razorpay · upi, cards, netbanking</p>
    </aside>
  );
}
