"use client";

import Link from "next/link";
import { type FormEvent, useCallback, useEffect, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import { useAdminBase } from "@/lib/admin/base";
import { formatWhen } from "@/lib/admin/format";
import type { AdminExchangeRow, ExchangeStatus, PageResult } from "@/lib/admin/types";
import { AdminButton, AdminField, adminButton } from "../AdminUi";
import { FilterTabs, ListState, Pager } from "../ListControls";
import { StatusChip } from "../StatusChip";

type Tab = ExchangeStatus | "ALL";
const TABS: { value: Tab; label: string }[] = [
  { value: "REQUESTED", label: "to decide" }, { value: "APPROVED", label: "approved" }, { value: "RECEIVED", label: "received" },
  { value: "REJECTED", label: "rejected" }, { value: "CANCELLED", label: "cancelled" }, { value: "ALL", label: "all" },
];

/** The exchange queue: requests to decide (oldest first), then each later stage, one card per request. */
export function ExchangeQueue() {
  const adminFetch = useAdminFetch();
  const [tab, setTab] = useState<Tab>("REQUESTED");
  const [page, setPage] = useState(0);
  const [data, setData] = useState<PageResult<AdminExchangeRow> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let live = true;
    adminFetch<PageResult<AdminExchangeRow>>(`/api/admin/exchanges?status=${tab}&page=${page}`)
      .then((d) => { if (live) { setData(d); setError(null); } })
      .catch((e) => live && setError(e instanceof ApiError ? e.detail : "couldn't load exchanges"));
    return () => { live = false; };
  }, [adminFetch, tab, page, attempt]);

  const retry = useCallback(() => setAttempt((n) => n + 1), []);
  const replace = (row: AdminExchangeRow) =>
    setData((d) => (d ? { ...d, items: d.items.map((r) => (r.id === row.id ? row : r)) } : d));

  return (
    <div className="space-y-4">
      <FilterTabs label="exchange status" tabs={TABS} value={tab} onChange={(t) => { setTab(t); setPage(0); setData(null); }} />
      <ListState loading={!data && !error} error={error} onRetry={retry} />
      {data && (data.items.length === 0 ? (
        <p className="rounded-xl border border-dashed border-ink/15 px-4 py-10 text-center text-sm text-muted">
          {tab === "REQUESTED" ? "no requests waiting — nothing to decide" : "nothing here"}
        </p>
      ) : (
        <div className="grid gap-3 lg:grid-cols-2">
          {data.items.map((r) => <ExchangeCard key={r.id} row={r} onChanged={replace} />)}
        </div>
      ))}
      {data && <Pager page={data.page} size={data.size} total={data.total} onPage={(p) => { setPage(p); setData(null); }} />}
    </div>
  );
}

type Mode = "idle" | "approve" | "reject" | "received" | "cancel";

function ExchangeCard({ row, onChanged }: { row: AdminExchangeRow; onChanged: (r: AdminExchangeRow) => void }) {
  const adminFetch = useAdminFetch();
  const base = useAdminBase();
  const [mode, setMode] = useState<Mode>("idle");
  const [text, setText] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const titleId = `exchange-${row.id}`;

  function open(m: Mode) {
    setMode(m);
    setText("");
    setError(null);
  }

  async function act(e: FormEvent) {
    e.preventDefault();
    if (busy) return;
    const body = mode === "approve" ? (text.trim() ? { note: text.trim() } : {})
      : mode === "reject" ? { reason: text.trim() }
      : mode === "cancel" ? (text.trim() ? { reason: text.trim() } : {})
      : undefined;
    const path = mode === "received" ? "received" : mode;
    setBusy(true);
    setError(null);
    try {
      const updated = await adminFetch<AdminExchangeRow>(`/api/admin/exchanges/${row.id}/${path}`, body ? { json: body } : { method: "POST" });
      setMode("idle");
      onChanged(updated);
    } catch (err) {
      setError(err instanceof ApiError ? err.detail : "that didn't work — try again");
    } finally {
      setBusy(false);
    }
  }

  const reasonShort = mode === "reject" && text.trim().length < 3;

  return (
    <article aria-labelledby={titleId} className="flex flex-col gap-3 rounded-xl border border-ink/10 bg-white/70 p-4">
      <header className="flex flex-wrap items-start justify-between gap-2">
        <div className="min-w-0">
          <h2 id={titleId} className="font-medium">{row.productName}</h2>
          <p className="text-sm text-muted">
            <Link href={`${base}/orders/${encodeURIComponent(row.orderNumber)}`} className="text-ink underline underline-offset-4">{row.orderNumber}</Link>
            {" · "}{row.customerName} · {formatWhen(row.createdAt)}
          </p>
        </div>
        <StatusChip kind="exchange" status={row.status} />
      </header>

      <p className="flex items-center gap-2 text-sm">
        <span className="rounded-md border border-ink/15 px-2 py-0.5 font-display">{row.fromSize}</span>
        <span aria-hidden="true">→</span><span className="sr-only">to</span>
        <span className="rounded-md bg-ink px-2 py-0.5 font-display text-cream">{row.toSize}</span>
        {row.qty > 1 && <span className="text-muted">× {row.qty}</span>}
      </p>
      <blockquote className="border-l-2 border-pink/60 pl-3 text-sm text-ink/80">{row.reason}</blockquote>

      {row.photoUrls.length > 0 && (
        <div className="flex flex-wrap gap-2">
          {row.photoUrls.map((u, i) => (
            <a key={u} href={u} target="_blank" rel="noopener noreferrer" aria-label={`photo ${i + 1}, full size`}
              className="block h-20 w-20 overflow-hidden rounded-lg bg-ink/5 ring-pink-deep transition hover:ring-2">
              {/* eslint-disable-next-line @next/next/no-img-element */}
              <img src={u} alt="" className="h-full w-full object-cover" />
            </a>
          ))}
        </div>
      )}

      {row.replacementNumber && (
        <p className="text-sm">replacement order{" "}
          <Link href={`${base}/orders/${encodeURIComponent(row.replacementNumber)}`} className="underline underline-offset-4">{row.replacementNumber}</Link>
        </p>
      )}

      {mode === "idle" && row.status === "REQUESTED" && (
        <div className="mt-auto flex flex-wrap gap-2">
          <AdminButton onClick={() => open("approve")}>approve</AdminButton>
          <AdminButton variant="secondary" onClick={() => open("reject")}>reject</AdminButton>
        </div>
      )}
      {mode === "idle" && row.status === "APPROVED" && (
        <div className="mt-auto flex flex-wrap gap-2">
          <AdminButton onClick={() => open("received")}>mark return received</AdminButton>
          <AdminButton variant="secondary" onClick={() => open("cancel")}>cancel</AdminButton>
        </div>
      )}

      {mode !== "idle" && (
        <form onSubmit={act} className="mt-auto space-y-3 rounded-lg bg-[#fbf1ea] p-3">
          {mode === "approve" && (
            <AdminField id={`${titleId}-note`} label="note to the customer (optional)" maxLength={300} value={text} onChange={(e) => setText(e.target.value)}
              hint={`makes a ₹0 replacement order in size ${row.toSize} and emails the customer`} />
          )}
          {mode === "reject" && (
            <AdminField id={`${titleId}-reason`} label="reason (the customer sees it)" maxLength={300} value={text} onChange={(e) => setText(e.target.value)}
              hint="at least 3 characters" />
          )}
          {mode === "cancel" && (
            <AdminField id={`${titleId}-cancel`} label="reason (optional)" maxLength={300} value={text} onChange={(e) => setText(e.target.value)}
              hint="cancels the replacement order too" />
          )}
          {mode === "received" && <p className="text-sm">the {row.fromSize} came back? this closes the exchange.</p>}
          {error && <p role="alert" className="text-sm text-pink-deep">{error}</p>}
          <div className="flex flex-wrap gap-2">
            <button type="submit" disabled={busy || reasonShort} className={adminButton("primary")}>
              {busy ? "saving…" : { approve: "approve exchange", reject: "reject exchange", received: "mark received", cancel: "cancel exchange" }[mode]}
            </button>
            <AdminButton variant="secondary" onClick={() => setMode("idle")} disabled={busy}>back</AdminButton>
          </div>
        </form>
      )}
    </article>
  );
}
