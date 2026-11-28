import Image from "next/image";
import Link from "next/link";
import { formatDate, formatPaise } from "@/lib/format";
import type { OrderSummary } from "@/lib/orders";

export function OrderCard({ order }: { order: OrderSummary }) {
  return (
    <Link href={`/orders/${order.number}`} className="flex items-center gap-4 rounded-3xl border border-line bg-white/70 p-4 transition-colors hover:border-ink">
      <div className="relative h-20 w-16 shrink-0 overflow-hidden rounded-xl bg-blush">
        {order.firstImage && <Image src={order.firstImage} alt="" fill sizes="64px" className="object-cover" />}
      </div>
      <div className="flex-1 text-sm">
        <p className="font-medium">{order.number}</p>
        <p className="text-muted">{formatDate(order.createdAt)} · {order.itemCount} {order.itemCount === 1 ? "piece" : "pieces"}</p>
        <span className="mt-1 inline-block rounded-full bg-blush px-2.5 py-0.5 text-xs text-pink-deep">{order.statusLabel}</span>
      </div>
      <p className="text-sm font-medium">{formatPaise(order.total)}</p>
    </Link>
  );
}
