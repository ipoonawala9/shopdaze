"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import { useAdminBase } from "@/lib/admin/base";
import { formatWhen } from "@/lib/admin/format";
import type { AdminOrderDetail } from "@/lib/admin/types";
import { AdminButton, PageTitle, Panel } from "../AdminUi";
import { ListState } from "../ListControls";
import { Money } from "../Money";
import { StatusChip } from "../StatusChip";
import { NotesPanel } from "./NotesPanel";
import { RefundDialog, RefundList } from "./RefundDialog";
import { ShipmentPanel } from "./ShipmentPanel";

/** Items can go back in stock with a full refund only while the parcel is still here (no shipment, or not yet picked up). */
function parcelStillHere(o: AdminOrderDetail): boolean {
  const s = o.shipment?.status;
  return o.status === "PAID" && (!s || s === "FAILED" || s === "CANCELLED" || s === "MANIFESTED");
}

function Row({ label, children, strong = false }: { label: string; children: React.ReactNode; strong?: boolean }) {
  return (
    <div className={`flex justify-between gap-4 ${strong ? "border-t border-ink/10 pt-2 font-medium" : "text-ink/80"}`}>
      <dt className="lowercase">{label}</dt>
      <dd className="tabular-nums">{children}</dd>
    </div>
  );
}

/** One order: what was bought, who it goes to, the money in and out, the parcel, exchanges and the team's notes. */
export function OrderDetail({ number }: { number: string }) {
  const adminFetch = useAdminFetch();
  const base = useAdminBase();
  const [order, setOrder] = useState<AdminOrderDetail | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [refunding, setRefunding] = useState(false);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let live = true;
    adminFetch<AdminOrderDetail>(`/api/admin/orders/${encodeURIComponent(number)}`)
      .then((o) => { if (live) { setOrder(o); setError(null); } })
      .catch((e) => live && setError(e instanceof ApiError ? (e.status === 404 ? `there's no order ${number}` : e.detail) : "couldn't load this order"));
    return () => { live = false; };
  }, [adminFetch, number, attempt]);

  const reload = useCallback(() => setAttempt((n) => n + 1), []);
  const back = <Link href={`${base}/orders`} className="text-sm lowercase text-muted hover:text-ink">← orders</Link>;

  if (!order) return <div className="space-y-6">{back}<ListState loading={!error} error={error} onRetry={reload} /></div>;

  const o = order;
  const pendingRefund = o.refunds.some((r) => r.status === "PENDING" && r.kind === "MANUAL");
  const a = o.shipTo;

  return (
    <div className="space-y-6">
      {back}
      <PageTitle
        meta={<span className="inline-flex flex-wrap items-center gap-2">
          <StatusChip kind="order" status={o.status} />
          <span>{o.label}</span>
          <span aria-hidden="true">·</span>
          <span>placed {formatWhen(o.createdAt)}</span>
        </span>}>
        <span className="normal-case">{o.number}</span>
      </PageTitle>

      {(o.exchangeOf || o.replacementNumbers.length > 0) && (
        <p className="rounded-lg bg-[#fbf1ea] px-3 py-2 text-sm">
          {o.exchangeOf && <>a ₹0 replacement for <Link className="underline underline-offset-4" href={`${base}/orders/${o.exchangeOf}`}>{o.exchangeOf}</Link>. </>}
          {o.replacementNumbers.length > 0 && <>replacements sent: {o.replacementNumbers.map((n, i) => (
            <span key={n}>{i > 0 && ", "}<Link className="underline underline-offset-4" href={`${base}/orders/${n}`}>{n}</Link></span>
          ))}</>}
        </p>
      )}

      <div className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_320px]">
        <div className="min-w-0 space-y-6">
          <Panel title="items" id="order-items">
            <ul className="divide-y divide-ink/10">
              {o.items.map((it) => (
                <li key={it.id} className="flex items-center gap-3 py-3 first:pt-0">
                  <span className="h-16 w-12 shrink-0 overflow-hidden rounded-md bg-ink/5">
                    {/* eslint-disable-next-line @next/next/no-img-element */}
                    {it.image && <img src={it.image} alt="" className="h-full w-full object-cover" />}
                  </span>
                  <span className="min-w-0 flex-1">
                    <span className="block truncate font-medium">{it.name}</span>
                    <span className="block text-sm text-muted">size {it.size} · {it.qty} × <Money paise={it.unitPricePaise} /></span>
                  </span>
                  <Money paise={it.lineTotalPaise} />
                </li>
              ))}
            </ul>
            <dl className="mt-3 space-y-1.5 border-t border-ink/10 pt-3 text-sm">
              <Row label="subtotal"><Money paise={o.subtotalPaise} /></Row>
              {o.discountPaise > 0 && <Row label="discount">−<Money paise={o.discountPaise} /></Row>}
              <Row label={`shipping (${o.shippingMethod.toLowerCase()})`}>{o.shippingPaise === 0 ? "free" : <Money paise={o.shippingPaise} />}</Row>
              {o.taxPaise > 0 && <Row label="tax"><Money paise={o.taxPaise} /></Row>}
              <Row label="total" strong><Money paise={o.totalPaise} /></Row>
            </dl>
          </Panel>

          <Panel title="payment & refunds" id="order-money" aside={o.refundablePaise > 0 ? (
            <AdminButton variant="secondary" onClick={() => setRefunding(true)} disabled={pendingRefund}
              title={pendingRefund ? "settle the pending refund first" : undefined}>refund</AdminButton>
          ) : null}>
            {o.payments.length === 0 ? <p className="text-sm text-muted">no payment</p> : (
              <ul className="mb-4 space-y-2 text-sm">
                {o.payments.map((p) => (
                  <li key={p.paymentId} className="flex flex-wrap items-baseline gap-x-3 gap-y-0.5">
                    {p.amountPaise != null ? <Money paise={p.amountPaise} className="font-medium" /> : <span className="text-muted">amount pending</span>}
                    <span className="text-xs lowercase text-muted">{p.status.toLowerCase()}{p.method ? ` · ${p.method.toLowerCase()}` : ""} · {formatWhen(p.createdAt)}</span>
                    <span className="basis-full font-mono text-xs text-muted">{p.paymentId}</span>
                  </li>
                ))}
              </ul>
            )}
            <h3 className="mb-1 text-xs lowercase text-muted">refunds</h3>
            <RefundList refunds={o.refunds} onSettled={reload} />
            {pendingRefund && <p className="mt-2 text-xs text-muted">a refund is pending — settle it before refunding again or shipping.</p>}
            {o.refundablePaise > 0 && !pendingRefund && (
              <p className="mt-2 text-xs text-muted">up to <Money paise={o.refundablePaise} /> can still be refunded.</p>
            )}
          </Panel>

          <Panel title="shipment" id="order-shipment">
            <ShipmentPanel number={o.number} orderStatus={o.status} shipment={o.shipment} refundPending={pendingRefund} onChanged={reload} />
          </Panel>

          {o.exchanges.length > 0 && (
            <Panel title="exchanges" id="order-exchanges" aside={<Link href={`${base}/exchanges`} className="text-xs underline-offset-4 hover:underline">exchange queue →</Link>}>
              <ul className="divide-y divide-ink/10 text-sm">
                {o.exchanges.map((x) => (
                  <li key={x.id} className="space-y-2 py-3 first:pt-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-medium">{x.productName}</span>
                      <span className="text-muted">{x.fromSize} → {x.toSize}{x.qty > 1 ? ` · ${x.qty}` : ""}</span>
                      <StatusChip kind="exchange" status={x.status} />
                      <span className="text-xs text-muted">{formatWhen(x.createdAt)}</span>
                    </div>
                    {x.photoUrls.length > 0 && (
                      <div className="flex gap-2">
                        {x.photoUrls.map((u, i) => (
                          <a key={u} href={u} target="_blank" rel="noopener noreferrer" className="block h-14 w-14 overflow-hidden rounded-md bg-ink/5" aria-label={`photo ${i + 1}, full size`}>
                            {/* eslint-disable-next-line @next/next/no-img-element */}
                            <img src={u} alt="" className="h-full w-full object-cover" />
                          </a>
                        ))}
                      </div>
                    )}
                  </li>
                ))}
              </ul>
            </Panel>
          )}
        </div>

        <div className="space-y-6">
          <Panel title="customer" id="order-customer">
            <p className="font-medium">{o.customerName}</p>
            <p className="break-all text-sm text-muted">{o.email}</p>
            <Link href={`${base}/customers/${o.customerId}`} className="mt-2 inline-block text-sm underline underline-offset-4">view customer</Link>
            <h3 className="mb-1 mt-4 text-xs lowercase text-muted">ships to</h3>
            <address className="text-sm not-italic leading-relaxed">
              {a.name}<br />{a.line1}<br />{a.line2 && <>{a.line2}<br /></>}{a.city}, {a.state} {a.pincode}<br />
              <a href={`tel:${a.phone}`} className="underline-offset-4 hover:underline">{a.phone}</a>
            </address>
            {o.packagingName && (
              <>
                <h3 className="mb-1 mt-4 text-xs lowercase text-muted">name on the packaging</h3>
                <p className="font-display text-lg">{o.packagingName}</p>
              </>
            )}
          </Panel>
          <Panel title="notes" id="order-notes">
            <NotesPanel key={o.number} number={o.number} initialNotes={o.notes} />
          </Panel>
        </div>
      </div>

      {refunding && (
        <RefundDialog number={o.number} refundablePaise={o.refundablePaise} canRestock={parcelStillHere(o)}
          onClose={() => setRefunding(false)} onRefunded={reload} />
      )}
    </div>
  );
}
