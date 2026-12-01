"use client";

import { type FormEvent, useState } from "react";
import { SearchIcon } from "@/components/ui/Icons";
import { adminButton, adminControl } from "./AdminUi";

/** Status tabs above a list. Scrolls sideways on a phone rather than wrapping. */
export function FilterTabs<T extends string>({ label, tabs, value, onChange }: {
  label: string; tabs: { value: T; label: string; count?: number }[]; value: T; onChange: (v: T) => void;
}) {
  return (
    <div role="tablist" aria-label={label} className="-mx-4 flex gap-1 overflow-x-auto px-4 pb-1 sm:mx-0 sm:px-0">
      {tabs.map((t) => {
        const active = t.value === value;
        return (
          <button key={t.value} type="button" role="tab" aria-selected={active} onClick={() => onChange(t.value)}
            className={`inline-flex min-h-10 shrink-0 items-center gap-2 rounded-lg px-3.5 text-sm lowercase transition-colors ${
              active ? "bg-ink text-cream" : "text-ink/70 hover:bg-ink/5 hover:text-ink"}`}>
            {t.label}
            {t.count !== undefined && (
              <span className={`rounded-full px-1.5 text-[11px] font-semibold leading-5 tabular-nums ${active ? "bg-cream/20" : "bg-ink/[0.07]"}`}>{t.count}</span>
            )}
          </button>
        );
      })}
    </div>
  );
}

/** A search box that applies on enter (or the button), so each keystroke isn't a request. */
export function SearchBox({ label, placeholder, initial = "", onSearch }: { label: string; placeholder?: string; initial?: string; onSearch: (q: string) => void }) {
  const [q, setQ] = useState(initial);
  function submit(e: FormEvent) {
    e.preventDefault();
    onSearch(q.trim().slice(0, 100));
  }
  return (
    <form role="search" onSubmit={submit} className="flex min-w-0 flex-1 gap-2">
      <label className="relative min-w-0 flex-1">
        <span className="sr-only">{label}</span>
        <SearchIcon aria-hidden="true" className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-ink/40" />
        <input type="search" value={q} maxLength={100} placeholder={placeholder} onChange={(e) => setQ(e.target.value)}
          className={`${adminControl} pl-9`} />
      </label>
      <button type="submit" className={adminButton("secondary")}>search</button>
    </form>
  );
}

/** Previous / next for a zero-based page of `size`. Hidden when everything fits on one page. */
export function Pager({ page, size, total, onPage }: { page: number; size: number; total: number; onPage: (p: number) => void }) {
  const pages = Math.max(1, Math.ceil(total / size));
  if (pages <= 1) return null;
  return (
    <nav aria-label="pages" className="mt-4 flex items-center justify-between gap-3 text-sm">
      <button type="button" disabled={page <= 0} onClick={() => onPage(page - 1)} className={adminButton("secondary")}>previous</button>
      <span className="text-muted tabular-nums">page {page + 1} of {pages}</span>
      <button type="button" disabled={page + 1 >= pages} onClick={() => onPage(page + 1)} className={adminButton("secondary")}>next</button>
    </nav>
  );
}

/** Loading / failed states shared by the list screens. */
export function ListState({ loading, error, onRetry }: { loading: boolean; error: string | null; onRetry?: () => void }) {
  if (error) {
    return (
      <div role="alert" className="rounded-xl border border-pink-deep/30 bg-blush/50 px-4 py-6 text-center text-sm text-pink-deep">
        {error}
        {onRetry && <button type="button" onClick={onRetry} className="ml-2 underline underline-offset-4">try again</button>}
      </div>
    );
  }
  if (!loading) return null;
  return (
    <div aria-busy="true" aria-label="loading" className="space-y-2">
      {[0, 1, 2].map((i) => <div key={i} className="h-14 animate-pulse rounded-lg bg-ink/5" />)}
    </div>
  );
}
