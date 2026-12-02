"use client";

import { useCallback, useEffect, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import { formatDay } from "@/lib/admin/format";
import type { AdminCustomerRow, PageResult } from "@/lib/admin/types";
import { AdminLink } from "../AdminLink";
import { PageTitle } from "../AdminUi";
import { DataTable } from "../DataTable";
import { ListState, Pager, SearchBox } from "../ListControls";
import { Money } from "../Money";

/** A customer's account state: live, or disabled (shown in grey). */
export function AccountChip({ status, verified }: { status: string; verified?: boolean }) {
  const disabled = status === "DISABLED";
  return (
    <span className="inline-flex flex-wrap justify-end gap-1 sm:justify-start">
      <span className={`inline-flex items-center gap-1.5 whitespace-nowrap rounded-full px-2.5 py-0.5 text-xs font-medium lowercase ${
        disabled ? "bg-ink/[0.06] text-ink/60" : "bg-[#e4eee1] text-[#355a30]"}`}>
        <span aria-hidden="true" className={`h-1.5 w-1.5 rounded-full ${disabled ? "bg-ink/35" : "bg-[#5c8a55]"}`} />
        {disabled ? "disabled" : "active"}
      </span>
      {verified === false && <span className="whitespace-nowrap rounded-full bg-[#fbeed6] px-2.5 py-0.5 text-xs font-medium lowercase text-[#7a4f0e]">email not verified</span>}
    </span>
  );
}

export function CustomerTable({ rows, empty }: { rows: AdminCustomerRow[]; empty: string }) {
  return (
    <DataTable caption="customers" rows={rows} rowKey={(r) => r.id} empty={empty} columns={[
      { key: "name", header: "customer", primary: true, cell: (r) => (
        <span className="flex min-w-0 flex-col">
          <AdminLink href={`/customers/${r.id}`} className="truncate font-medium underline-offset-4 hover:underline">{r.fullName || r.email}</AdminLink>
          <span className="truncate text-xs font-normal text-muted">{r.email}</span>
        </span>
      ) },
      { key: "since", header: "joined", cell: (r) => formatDay(r.createdAt) },
      { key: "orders", header: "orders", numeric: true, cell: (r) => r.orderCount },
      { key: "spent", header: "spent", numeric: true, cell: (r) => <Money paise={r.spentPaise} /> },
      { key: "status", header: "account", cell: (r) => <AccountChip status={r.status} verified={r.verified} /> },
    ]} />
  );
}

/** Customers, newest first, searchable by name or email. */
export function CustomersScreen() {
  const adminFetch = useAdminFetch();
  const [q, setQ] = useState("");
  const [page, setPage] = useState(0);
  const [data, setData] = useState<PageResult<AdminCustomerRow> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let live = true;
    const params = new URLSearchParams({ page: String(page) });
    if (q) params.set("q", q);
    adminFetch<PageResult<AdminCustomerRow>>(`/api/admin/customers?${params}`)
      .then((d) => { if (live) { setData(d); setError(null); } })
      .catch((e) => live && setError(e instanceof ApiError ? e.detail : "couldn't load customers"));
    return () => { live = false; };
  }, [adminFetch, q, page, attempt]);

  const retry = useCallback(() => { setError(null); setAttempt((n) => n + 1); }, []);

  return (
    <div className="space-y-6">
      <PageTitle meta="opening a customer's record is written to the audit log.">customers</PageTitle>
      <SearchBox label="search customers" placeholder="name or email" onSearch={(v) => { setQ(v); setPage(0); setData(null); }} />
      <ListState loading={!data && !error} error={error} onRetry={retry} />
      {data && (
        <>
          <CustomerTable rows={data.items} empty={q ? "no customers match — try part of a name or email" : "no customers yet"} />
          <Pager page={data.page} size={data.size} total={data.total} onPage={(p) => { setPage(p); setData(null); }} />
        </>
      )}
    </div>
  );
}
