"use client";

import { useEffect, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import type { AdminProductRow, PageResult } from "@/lib/admin/types";
import { adminButton, adminControl, FormAlert, Saved } from "../AdminUi";

export type Pairing = { productId: string; slug: string; name: string; status: string; imageUrl: string | null };

const MAX = 4;

/** The pieces shown first in this product's "complete the look", in order. Empty means picked automatically. */
export function PairingsEditor({ productId }: { productId: string }) {
  const adminFetch = useAdminFetch();
  const [saved, setSaved] = useState<Pairing[] | null>(null);
  const [pins, setPins] = useState<Pairing[]>([]);
  const [query, setQuery] = useState("");
  const [results, setResults] = useState<AdminProductRow[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);

  useEffect(() => {
    let live = true;
    adminFetch<Pairing[]>(`/api/admin/products/${encodeURIComponent(productId)}/pairings`)
      .then((p) => { if (live) { setSaved(p); setPins(p); } })
      .catch((e) => live && setError(e instanceof ApiError ? e.detail : "couldn't load the pinned pieces"));
    return () => { live = false; };
  }, [adminFetch, productId]);

  useEffect(() => {
    const q = query.trim();
    if (!q) return;
    let live = true;
    const timer = setTimeout(() => {
      adminFetch<PageResult<AdminProductRow>>(`/api/admin/products?q=${encodeURIComponent(q)}`)
        .then((page) => live && setResults(page.items))
        .catch(() => live && setResults([]));
    }, 250);
    return () => { live = false; clearTimeout(timer); };
  }, [adminFetch, query]);

  const pinnedIds = new Set(pins.map((p) => p.productId));
  const candidates = query.trim()
    ? results.filter((r) => r.id !== productId && r.status !== "ARCHIVED" && !pinnedIds.has(r.id))
    : [];
  const full = pins.length >= MAX;
  const changed = saved !== null && pins.map((p) => p.productId).join() !== saved.map((p) => p.productId).join();

  function edit(next: Pairing[]) {
    setPins(next);
    setDone(false);
  }

  function move(i: number, by: -1 | 1) {
    const next = [...pins];
    [next[i], next[i + by]] = [next[i + by], next[i]];
    edit(next);
  }

  async function save() {
    setBusy(true);
    setError(null);
    try {
      const after = await adminFetch<Pairing[]>(`/api/admin/products/${encodeURIComponent(productId)}/pairings`, {
        method: "PUT", json: { productIds: pins.map((p) => p.productId) },
      });
      setSaved(after);
      setPins(after);
      setDone(true);
    } catch (e) {
      setError(e instanceof ApiError ? e.detail : "couldn't save — try again");
    } finally {
      setBusy(false);
    }
  }

  if (saved === null) {
    return error ? <FormAlert message={error} /> : <p className="text-sm text-muted">loading…</p>;
  }

  return (
    <div className="space-y-4">
      <p className="text-xs leading-relaxed text-muted">
        pinned pieces show first under this product. leave it empty and the shop picks them (tops with bottoms).
      </p>

      {pins.length > 0 ? (
        <ol className="divide-y divide-ink/10 rounded-lg border border-ink/10">
          {pins.map((p, i) => (
            <li key={p.productId} className="flex items-center gap-3 px-3 py-2">
              <span className="w-4 text-xs tabular-nums text-muted">{i + 1}</span>
              <span className="min-w-0 flex-1 truncate text-sm">
                {p.name}
                {p.status === "DRAFT" && <span className="ml-2 text-xs lowercase text-muted">(draft — hidden until live)</span>}
              </span>
              <span className="flex shrink-0 gap-1">
                <button type="button" disabled={i === 0} onClick={() => move(i, -1)} aria-label={`move ${p.name} up`}
                  className={adminButton("secondary", "px-2")}>↑</button>
                <button type="button" disabled={i === pins.length - 1} onClick={() => move(i, 1)} aria-label={`move ${p.name} down`}
                  className={adminButton("secondary", "px-2")}>↓</button>
                <button type="button" onClick={() => edit(pins.filter((x) => x.productId !== p.productId))} aria-label={`remove ${p.name}`}
                  className={adminButton("secondary", "px-2")}>×</button>
              </span>
            </li>
          ))}
        </ol>
      ) : (
        <p className="text-sm text-muted">nothing pinned — picked automatically.</p>
      )}

      <div className="space-y-2">
        <label htmlFor={`pair-search-${productId}`} className="text-xs lowercase text-muted">find a piece to pin</label>
        <input id={`pair-search-${productId}`} type="search" value={query} onChange={(e) => setQuery(e.target.value)}
          placeholder="name or slug" className={adminControl} />
        {full && <p className="text-xs text-muted">{MAX} pinned — remove one to pin another</p>}
        {candidates.length > 0 && (
          <ul className="max-h-56 divide-y divide-ink/10 overflow-y-auto rounded-lg border border-ink/10">
            {candidates.map((r) => (
              <li key={r.id} className="flex items-center justify-between gap-3 px-3 py-2 text-sm">
                <span className="min-w-0 truncate">{r.name}</span>
                <button type="button" disabled={full} aria-label={`pin ${r.name}`} className={adminButton("secondary")}
                  onClick={() => edit([...pins, { productId: r.id, slug: r.slug, name: r.name, status: r.status, imageUrl: r.imageUrl }])}>
                  pin
                </button>
              </li>
            ))}
          </ul>
        )}
      </div>

      <FormAlert message={error} />
      <div className="flex items-center gap-3">
        <button type="button" disabled={!changed || busy} onClick={save} className={adminButton("primary")}>
          {busy ? "saving…" : "save pairings"}
        </button>
        {done && !changed && <Saved />}
      </div>
    </div>
  );
}
