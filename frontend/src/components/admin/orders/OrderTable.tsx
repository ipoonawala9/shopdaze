"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useCallback, useEffect, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import { useAdminBase } from "@/lib/admin/base";
import { formatWhen } from "@/lib/admin/format";
import type { AdminOrderRow, PageResult } from "@/lib/admin/types";
import { AdminButton, PageTitle, adminControl } from "../AdminUi";
import { DataTable } from "../DataTable";
import { FilterTabs, ListState, Pager, SearchBox } from "../ListControls";
import { Money } from "../Money";
import { StatusChip } from "../StatusChip";
import { PickupDialog } from "./PickupDialog";

/** Orders as rows (cards below 640 px): number and date, who it ships to, items, total and where it's at. */
export function OrderTable({ rows, empty }: { rows: AdminOrderRow[]; empty: string }) {
  const base = useAdminBase();
  return (
    <DataTable caption="orders" rows={rows} rowKey={(r) => r.number} empty={empty} columns={[
      { key: "number", header: "order", primary: true, cell: (r) => (
        <span className="flex flex-col">
          <Link href={`${base}/orders/${encodeURIComponent(r.number)}`} className="font-medium underline-offset-4 hover:underline">
            {r.number}
            {r.kind === "EXCHANGE" && <span className="ml-2 rounded bg-ink/[0.07] px-1.5 py-0.5 text-[10px] font-medium uppercase tracking-wider text-ink/70">exchange</span>}
          </Link>
          <span className="text-xs font-normal text-muted">{formatWhen(r.createdAt)}</span>
        </span>
      ) },
      { key: "customer", header: "ships to", cell: (r) => (
        <span className="flex min-w-0 flex-col text-right sm:text-left">
          <span className="truncate">{r.customerName}</span>
          <span className="truncate text-xs text-muted">{r.email}</span>
        </span>
      ) },
      { key: "items", header: "items", numeric: true, cell: (r) => r.itemCount },
      { key: "total", header: "total", numeric: true, cell: (r) => <Money paise={r.totalPaise} /> },
      { key: "status", header: "status", cell: (r) => (
        <span className="inline-flex flex-wrap justify-end gap-1 sm:justify-start">
          <StatusChip kind="order" status={r.status} />
          {r.shipmentStatus && <StatusChip kind="shipment" status={r.shipmentStatus} />}
          {r.refundPending && <span className="rounded-full bg-[#fbeed6] px-2 py-0.5 text-xs lowercase text-[#7a4f0e]">refund pending — don&apos;t ship</span>}
        </span>
      ) },
    ]} />
  );
}

type Tab = "TO_PACK" | "NEEDS_ATTENTION" | "PENDING_REFUNDS" | "ALL";

/** Tabs other screens link to (`?tab=`). */
const LINKED_TABS = new Map<string | null, Tab>([["needs-attention", "NEEDS_ATTENTION"], ["pending-refunds", "PENDING_REFUNDS"], ["all", "ALL"]]);
type Filters = { q: string; from: string; to: string; unpaid: boolean };

/**
 * The orders screen. "to pack" is the paid orders with no live shipment, oldest first; "needs attention", "pending refunds" and "all" are
 * searchable by number, email or name, with a date range. "book a pickup" sits on top.
 */
export function OrdersScreen() {
  const tab = useSearchParams().get("tab");
  // keyed, so following a link to another tab while the screen is open switches to it
  return <Orders key={tab ?? ""} initialTab={LINKED_TABS.get(tab) ?? "TO_PACK"} />;
}

function Orders({ initialTab }: { initialTab: Tab }) {
  const adminFetch = useAdminFetch();
  const [tab, setTab] = useState<Tab>(initialTab);
  const [toPack, setToPack] = useState<AdminOrderRow[] | null>(null);
  const [data, setData] = useState<PageResult<AdminOrderRow> | null>(null);
  const [filters, setFilters] = useState<Filters>({ q: "", from: "", to: "", unpaid: false });
  const [page, setPage] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [pickup, setPickup] = useState(false);

  // The to-pack list also gives the tab's count and the pickup's parcel count, so it loads whichever tab is open.
  useEffect(() => {
    let live = true;
    adminFetch<AdminOrderRow[]>("/api/admin/orders/to-pack")
      .then((rows) => live && setToPack(rows))
      .catch((e) => live && tab === "TO_PACK" && setError(e instanceof ApiError ? e.detail : "couldn't load orders"));
    return () => { live = false; };
  }, [adminFetch, attempt, tab]);

  useEffect(() => {
    if (tab === "TO_PACK") return;
    let live = true;
    const params = new URLSearchParams({ page: String(page) });
    if (tab === "NEEDS_ATTENTION") params.set("status", "NEEDS_ATTENTION");
    else if (tab === "PENDING_REFUNDS") params.set("refund", "PENDING");
    else if (filters.unpaid) params.set("status", "ALL");
    if (filters.q) params.set("q", filters.q);
    if (filters.from) params.set("from", filters.from);
    if (filters.to) params.set("to", filters.to);
    adminFetch<PageResult<AdminOrderRow>>(`/api/admin/orders?${params}`)
      .then((d) => { if (live) { setData(d); setError(null); } })
      .catch((e) => live && setError(e instanceof ApiError ? e.detail : "couldn't load orders"));
    return () => { live = false; };
  }, [adminFetch, tab, filters, page, attempt]);

  const retry = useCallback(() => { setError(null); setAttempt((n) => n + 1); }, []);
  const change = (patch: Partial<Filters>) => { setFilters((f) => ({ ...f, ...patch })); setPage(0); setData(null); };
  const searching = filters.q || filters.from || filters.to;

  return (
    <div className="space-y-6">
      <PageTitle meta="newest first, except the packing list — that's oldest first."
        actions={<AdminButton variant="secondary" onClick={() => setPickup(true)}>book a pickup</AdminButton>}>
        orders
      </PageTitle>

      <FilterTabs label="order lists" value={tab} onChange={(t) => { setTab(t); setPage(0); setData(null); setError(null); }} tabs={[
        { value: "TO_PACK", label: "to pack", count: toPack?.length },
        { value: "NEEDS_ATTENTION", label: "needs attention" },
        { value: "PENDING_REFUNDS", label: "pending refunds" },
        { value: "ALL", label: "all" },
      ]} />

      {tab !== "TO_PACK" && (
        <div className="flex flex-col gap-3 lg:flex-row lg:items-end">
          <SearchBox label="search orders" placeholder="order number, email or name" onSearch={(q) => change({ q })} />
          <div className="grid grid-cols-2 items-end gap-2 sm:flex sm:flex-wrap">
            <label className="block text-xs lowercase text-muted sm:w-40">from
              <input type="date" value={filters.from} max={filters.to || undefined} onChange={(e) => change({ from: e.target.value })}
                className={`${adminControl} mt-1`} />
            </label>
            <label className="block text-xs lowercase text-muted sm:w-40">to
              <input type="date" value={filters.to} min={filters.from || undefined} onChange={(e) => change({ to: e.target.value })}
                className={`${adminControl} mt-1`} />
            </label>
            {tab === "ALL" && (
              <label className="col-span-2 flex min-h-10 items-center gap-2 text-sm lowercase">
                <input type="checkbox" checked={filters.unpaid} onChange={(e) => change({ unpaid: e.target.checked })} className="h-4 w-4 accent-pink-deep" />
                include unpaid & expired
              </label>
            )}
          </div>
        </div>
      )}

      {tab === "TO_PACK" ? (
        <>
          <ListState loading={!toPack && !error} error={error} onRetry={retry} />
          {toPack && <OrderTable rows={toPack} empty="nothing to pack — every paid order has a shipment" />}
        </>
      ) : (
        <>
          <ListState loading={!data && !error} error={error} onRetry={retry} />
          {data && (
            <>
              <OrderTable rows={data.items}
                empty={searching ? "no orders match — try a different search or dates" : tab === "NEEDS_ATTENTION" ? "nothing needs attention" : tab === "PENDING_REFUNDS" ? "no refunds are pending" : "no orders yet"} />
              <Pager page={data.page} size={data.size} total={data.total} onPage={(p) => { setPage(p); setData(null); }} />
            </>
          )}
        </>
      )}

      {pickup && <PickupDialog parcels={toPack?.length ?? 0} onClose={() => setPickup(false)} />}
    </div>
  );
}
