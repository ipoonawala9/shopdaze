"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import { useAdminBase } from "@/lib/admin/base";
import type { AdminProductRow, PageResult, ProductStatus } from "@/lib/admin/types";
import { DataTable } from "../DataTable";
import { FilterTabs, ListState, Pager, SearchBox } from "../ListControls";
import { Money } from "../Money";
import { StatusChip } from "../StatusChip";

type Tab = "ALL" | ProductStatus;
const TABS: { value: Tab; label: string }[] = [
  { value: "ALL", label: "all" }, { value: "DRAFT", label: "draft" }, { value: "ACTIVE", label: "live" }, { value: "ARCHIVED", label: "archived" },
];

/** Every product, newest edit first: search, status tabs, and a row per product that opens its editor. */
export function ProductTable() {
  const adminFetch = useAdminFetch();
  const base = useAdminBase();
  const [tab, setTab] = useState<Tab>("ALL");
  const [q, setQ] = useState("");
  const [page, setPage] = useState(0);
  const [data, setData] = useState<PageResult<AdminProductRow> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let live = true;
    const params = new URLSearchParams({ page: String(page) });
    if (tab !== "ALL") params.set("status", tab);
    if (q) params.set("q", q);
    adminFetch<PageResult<AdminProductRow>>(`/api/admin/products?${params}`)
      .then((d) => { if (live) { setData(d); setError(null); } })
      .catch((e) => live && setError(e instanceof ApiError ? e.detail : "couldn't load products"));
    return () => { live = false; };
  }, [adminFetch, tab, q, page, attempt]);

  const retry = useCallback(() => setAttempt((n) => n + 1), []);

  return (
    <div className="space-y-4">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <FilterTabs label="product status" tabs={TABS} value={tab} onChange={(t) => { setTab(t); setPage(0); setData(null); }} />
        <div className="sm:w-80"><SearchBox label="search products" placeholder="name, nickname or link" onSearch={(s) => { setQ(s); setPage(0); setData(null); }} /></div>
      </div>
      <ListState loading={!data && !error} error={error} onRetry={retry} />
      {data && (
        <>
          <DataTable caption="products" rows={data.items} rowKey={(r) => r.id}
            empty={q ? `nothing matches “${q}”` : tab === "ALL" ? "no products yet — add the first one" : "nothing here"}
            columns={[
              { key: "name", header: "product", primary: true, cell: (r) => (
                <Link href={`${base}/products/${r.id}`} className="flex items-center gap-3 hover:underline hover:underline-offset-4">
                  <span className="h-12 w-10 shrink-0 overflow-hidden rounded-md bg-ink/5">
                    {/* eslint-disable-next-line @next/next/no-img-element */}
                    {r.imageUrl && <img src={r.imageUrl} alt="" className="h-full w-full object-cover" />}
                  </span>
                  <span className="min-w-0">
                    <span className="block truncate font-medium">{r.name}</span>
                    <span className="block truncate text-xs font-normal text-muted">/{r.slug}</span>
                  </span>
                </Link>
              ) },
              { key: "price", header: "price", numeric: true, cell: (r) => (
                <span className="inline-flex items-baseline gap-2">
                  {r.mrpPaise !== r.pricePaise && <s className="text-xs text-muted"><Money paise={r.mrpPaise} /></s>}
                  <Money paise={r.pricePaise} />
                </span>
              ) },
              { key: "stock", header: "stock", numeric: true, cell: (r) => (
                <span className={r.stockTotal === 0 ? "text-pink-deep" : ""}>{r.stockTotal === 0 ? "sold out" : r.stockTotal}</span>
              ) },
              { key: "status", header: "status", cell: (r) => <StatusChip kind="product" status={r.status} /> },
            ]} />
          <Pager page={data.page} size={data.size} total={data.total} onPage={(p) => { setPage(p); setData(null); }} />
        </>
      )}
    </div>
  );
}
