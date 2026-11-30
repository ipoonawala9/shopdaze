import Image from "next/image";
import { PaperTag } from "@/components/brand/PaperTag";
import { ItemExchange } from "./ItemExchange";
import { TrackingTimeline } from "./TrackingTimeline";
import { SITE } from "@/lib/site";
import { formatDate, formatPaise } from "@/lib/format";
import type { OrderDetail } from "@/lib/orders";

export function OrderDetailView({ order, onRetryPayment, onExchangeRequested }: {
  order: OrderDetail; onRetryPayment?: () => void; onExchangeRequested?: () => void;
}) {
  const a = order.shipTo;
  return (
    <div className="grid gap-10 lg:grid-cols-[1fr_320px]">
      <div className="space-y-8">
        <div className="flex flex-wrap items-center gap-3 text-sm">
          <span className="font-medium">order {order.number}</span>
          <span className="text-muted">placed {formatDate(order.createdAt)}</span>
          <span className="rounded-full bg-blush px-3 py-0.5 text-xs text-pink-deep">{order.statusLabel}</span>
        </div>

        {order.kind === "EXCHANGE" && (
          <p className="rounded-2xl bg-blush px-5 py-4 text-sm">
            {order.status === "AWAITING_RETURN"
              ? "this is your size exchange. we'll ship your new size as soon as your return reaches us."
              : "this is your size exchange — nothing to pay."}
          </p>
        )}

        {(order.status === "REFUNDED" || order.status === "NEEDS_ATTENTION") && (
          <p className="rounded-2xl bg-blush px-5 py-4 text-sm">
            {order.status === "REFUNDED"
              ? "this order was refunded in full — banks usually take 5–7 business days to show it."
              : "something needs a closer look on our side. we'll email you shortly — or write to us at "}
            {order.status === "NEEDS_ATTENTION" && <a href={`mailto:${SITE.email}`} className="underline">{SITE.email}</a>}
          </p>
        )}

        <ul className="divide-y divide-line">
          {order.items.map((i) => (
            <li key={`${i.slug}-${i.size}`} className="flex gap-4 py-4 text-sm">
              <div className="relative h-24 w-[72px] shrink-0 overflow-hidden rounded-xl bg-blush">
                {i.image && <Image src={i.image} alt="" fill sizes="72px" className="object-cover" />}
              </div>
              <div className="flex flex-1 justify-between gap-3">
                <div>
                  <p className="font-medium">{i.name}</p>
                  <p className="text-muted">size {i.size} · qty {i.qty}</p>
                  <ItemExchange orderNumber={order.number} item={i} onRequested={onExchangeRequested ?? (() => {})} />
                </div>
                <p>{formatPaise(i.lineTotal)}</p>
              </div>
            </li>
          ))}
        </ul>

        <dl className="space-y-2 border-t border-line pt-4 text-sm">
          <div className="flex justify-between"><dt className="text-muted">subtotal</dt><dd>{formatPaise(order.subtotal)}</dd></div>
          <div className="flex justify-between"><dt className="text-muted">delivery ({order.shippingMethod.toLowerCase()})</dt><dd>{order.shipping === 0 ? "free" : formatPaise(order.shipping)}</dd></div>
          <div className="flex justify-between text-base font-medium"><dt>total</dt><dd>{formatPaise(order.total)}</dd></div>
        </dl>

        <div className="text-sm">
          <h2 className="mb-1 text-lg lowercase">delivering to</h2>
          <p className="text-muted">{a.name}<br />{a.line1}{a.line2 ? `, ${a.line2}` : ""}<br />{a.city}, {a.state} {a.pincode}<br />{a.phone}</p>
          {order.tracking ? (
            <div className="mt-4"><TrackingTimeline tracking={order.tracking} /></div>
          ) : (
            <p className="mt-2 text-xs text-muted">orders arrive within 7–15 business days. we&apos;ll email tracking once it ships.</p>
          )}
        </div>

        <div className="flex flex-wrap gap-3">
          {order.receiptAvailable && (
            <a href={`/api/account/orders/${order.number}/receipt.pdf`} download className="rounded-full border border-ink px-6 py-3 text-sm lowercase hover:bg-ink hover:text-cream">
              download receipt
            </a>
          )}
          {order.canRetryPayment && onRetryPayment && (
            <button type="button" onClick={onRetryPayment} className="rounded-full bg-ink px-6 py-3 text-sm lowercase text-cream hover:bg-pink-deep">
              complete payment
            </button>
          )}
        </div>
      </div>

      <div className="flex justify-center lg:justify-start lg:pt-6">
        <PaperTag name={order.packagingName} />
      </div>
    </div>
  );
}
