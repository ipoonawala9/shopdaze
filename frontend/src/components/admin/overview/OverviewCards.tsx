"use client";

import { useCallback, useEffect, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import type { Overview, RevenueWindow } from "@/lib/admin/types";
import { AdminLink } from "../AdminLink";
import { PageTitle, Panel } from "../AdminUi";
import { ListState } from "../ListControls";
import { Money, formatMoney } from "../Money";

const WINDOWS = [
  { key: "today", label: "today" },
  { key: "last7Days", label: "last 7 days" },
  { key: "last30Days", label: "last 30 days" },
] as const;

/**
 * One revenue window: what the shop kept (net, large), then what came in and what went back. The hairline under the net
 * figure is the gross, with the refunded share marked in pink, so a heavy-refund week shows at a glance.
 */
function RevenueCard({ label, window: w }: { label: string; window: RevenueWindow }) {
  const net = w.grossPaise - w.refundedPaise;
  const refundedShare = w.grossPaise > 0 ? Math.min(1, w.refundedPaise / w.grossPaise) : w.refundedPaise > 0 ? 1 : 0;
  const id = `rev-${label.replace(/\s+/g, "-")}`;
  return (
    <section aria-labelledby={id} className="rounded-xl border border-ink/10 bg-white/70 p-4 sm:p-5">
      <h2 id={id} className="text-xs font-semibold uppercase tracking-[0.16em] text-ink/60">{label}</h2>
      <p className="mt-3 text-[2rem] font-semibold leading-none tracking-tight md:text-2xl xl:text-4xl" data-testid="net">
        <Money paise={net} />
      </p>
      <p className="mt-1 text-xs lowercase text-muted">kept, after refunds</p>
      <div aria-hidden="true" className="mt-4 flex h-1 overflow-hidden rounded-full bg-ink/10">
        <span className="h-full bg-ink" style={{ width: w.grossPaise > 0 ? `${(1 - refundedShare) * 100}%` : 0 }} />
        <span className="h-full bg-pink-deep" style={{ width: `${refundedShare * 100}%` }} />
      </div>
      <dl className="mt-3 flex flex-wrap gap-x-6 gap-y-2 text-xs">
        <div>
          <dt className="lowercase text-muted">gross</dt>
          <dd className="mt-0.5 text-sm tabular-nums">{formatMoney(w.grossPaise)}</dd>
        </div>
        <div>
          <dt className="lowercase text-muted">refunded</dt>
          <dd className={`mt-0.5 text-sm tabular-nums ${w.refundedPaise > 0 ? "text-pink-deep" : ""}`}>{formatMoney(w.refundedPaise)}</dd>
        </div>
        <div>
          <dt className="lowercase text-muted">orders</dt>
          <dd className="mt-0.5 text-sm tabular-nums">{w.orders} {w.orders === 1 ? "order" : "orders"}</dd>
        </div>
      </dl>
    </section>
  );
}

/** A count that wants doing, linking to the list that shows those items. Pink while there's something there. */
function Attention({ count, label, href, done }: { count: number; label: string; href: string; done: string }) {
  const waiting = count > 0;
  return (
    <AdminLink href={href}
      className={`group flex min-h-20 flex-col justify-between rounded-xl border p-3.5 transition-colors sm:p-4 ${
        waiting ? "border-pink-deep/30 bg-blush/50 hover:border-pink-deep" : "border-ink/10 bg-white/50 hover:border-ink/30"}`}>
      <span className={`text-2xl font-semibold leading-none tabular-nums ${waiting ? "text-pink-deep" : "text-ink/40"}`}>{count}</span>
      <span className="mt-2 text-sm lowercase leading-tight">
        {label}
        <span className="sr-only">{waiting ? "" : ` — ${done}`}</span>
      </span>
    </AdminLink>
  );
}

function pct(part: number, whole: number): string {
  return whole > 0 ? `${Math.round((100 * part) / whole)}%` : "—";
}

/** Viewed → added to bag → paid, last 30 days; bag adds as a share of viewers. */
function FunnelCard({ funnel }: { funnel: Overview["funnel"] }) {
  const steps = [
    { label: "viewed a piece", value: funnel.viewed, share: null },
    { label: "added to bag", value: funnel.addedToBag, share: `${pct(funnel.addedToBag, funnel.viewed)} of viewers` },
    // every buyer counts here, cookies or not, so a share of the (consenting) bag adders could pass 100%
    { label: "paid for an order", value: funnel.ordered, share: null },
  ];
  return (
    <section aria-labelledby="ov-funnel" className="rounded-xl border border-ink/10 bg-white/70 p-4 sm:p-5">
      <div className="mb-4 flex flex-wrap items-baseline justify-between gap-2">
        <h2 id="ov-funnel" className="text-xs font-semibold uppercase tracking-[0.16em] text-ink/60">shopper funnel</h2>
        <span className="text-xs text-muted">last 30 days</span>
      </div>
      <ol className="grid gap-3 sm:grid-cols-3">
        {steps.map((s) => (
          <li key={s.label} className="border-l-2 border-pink-deep/40 pl-3">
            <p className="text-2xl font-semibold tabular-nums leading-none">{s.value}</p>
            <p className="mt-1 text-sm lowercase">{s.label}</p>
            {s.share && <p className="text-xs text-muted">{s.share}</p>}
          </li>
        ))}
      </ol>
      <p className="mt-4 text-xs text-muted">only shoppers who accepted cookies are counted in the first two.</p>
    </section>
  );
}

/** The overview's content: revenue, what needs doing, the shopper funnel, low stock and best sellers. */
export function OverviewCards({ overview }: { overview: Overview }) {
  const o = overview;
  return (
    <div className="space-y-6">
      <nav aria-label="needs doing" className="grid grid-cols-2 gap-2 sm:grid-cols-4 sm:gap-3">
        <Attention count={o.toPack} label="to pack" href="/orders" done="every paid order has a shipment" />
        <Attention count={o.needsAttention} label="needs attention" href="/orders?tab=needs-attention" done="nothing stuck" />
        <Attention count={o.exchangesWaiting} label="exchanges waiting" href="/exchanges" done="no requests waiting" />
        <Attention count={o.pendingRefunds} label="pending refunds" href="/orders?tab=pending-refunds" done="none to settle" />
      </nav>

      <div className="grid grid-cols-1 gap-3 md:grid-cols-3">
        {WINDOWS.map(({ key, label }) => <RevenueCard key={key} label={label} window={o.revenue[key]} />)}
      </div>

      <FunnelCard funnel={o.funnel} />

      <div className="grid grid-cols-1 gap-3 lg:grid-cols-2">
        <Panel title="low stock" id="ov-low" aside={<span className="text-xs text-muted">sizes with 2 or fewer free</span>}>
          {o.lowStock.length === 0 ? <p className="text-sm text-muted">every live size has 3 or more free</p> : (
            <ul className="divide-y divide-ink/10">
              {o.lowStock.map((s) => (
                <li key={`${s.slug}-${s.size}`} className="flex items-baseline justify-between gap-3 py-2 text-sm">
                  <span className="min-w-0 truncate">{s.productName} <span className="text-muted">· {s.size}</span></span>
                  <span className={`shrink-0 tabular-nums ${s.free === 0 ? "font-medium text-pink-deep" : ""}`}>
                    {s.free === 0 ? "sold out" : `${s.free} left`}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </Panel>
        <Panel title="best sellers" id="ov-top" aside={<span className="text-xs text-muted">last 30 days</span>}>
          {o.topProducts.length === 0 ? <p className="text-sm text-muted">no sales in the last 30 days</p> : (
            <ol className="divide-y divide-ink/10">
              {o.topProducts.map((p) => (
                <li key={p.slug} className="flex items-baseline justify-between gap-3 py-2 text-sm">
                  <span className="min-w-0 truncate">{p.name}</span>
                  <span className="shrink-0 text-right tabular-nums">
                    <span className="text-muted">{p.qty} sold · </span><Money paise={p.revenuePaise} />
                  </span>
                </li>
              ))}
            </ol>
          )}
        </Panel>
      </div>
    </div>
  );
}

/** The console's first screen. */
export function OverviewScreen() {
  const adminFetch = useAdminFetch();
  const [data, setData] = useState<Overview | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let live = true;
    adminFetch<Overview>("/api/admin/overview")
      .then((d) => { if (live) { setData(d); setError(null); } })
      .catch((e) => live && setError(e instanceof ApiError ? e.detail : "couldn't load the overview"));
    return () => { live = false; };
  }, [adminFetch, attempt]);

  const retry = useCallback(() => { setError(null); setAttempt((n) => n + 1); }, []);

  return (
    <div className="space-y-6">
      <PageTitle meta="money is in india time: today started at midnight IST.">overview</PageTitle>
      <ListState loading={!data && !error} error={error} onRetry={retry} />
      {data && <OverviewCards overview={data} />}
    </div>
  );
}
