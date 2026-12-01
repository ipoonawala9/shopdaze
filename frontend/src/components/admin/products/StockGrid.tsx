"use client";

import { type FormEvent, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import type { VariantView } from "@/lib/admin/types";
import { adminButton, adminControlBase } from "../AdminUi";

const ORDER = ["XS", "S", "M", "L"];

/** One line per size even in the product page's side column: size, stock, held, then the new count and its save. */
const ROW = "grid grid-cols-[2rem_3.25rem_2.75rem_minmax(0,1fr)] items-center gap-x-2";

type Note = { tone: "ok" | "warn"; text: string } | null;

/**
 * One row per size: what's on the shelf, what's held in open checkouts, and a box for the new count. Each row saves on
 * its own with the count it started from (`expected`), so a sale that lands meanwhile isn't overwritten.
 */
export function StockGrid({ variants }: { variants: VariantView[] }) {
  const sorted = [...variants].sort((a, b) => ORDER.indexOf(a.size) - ORDER.indexOf(b.size));
  return (
    <div className="divide-y divide-ink/10">
      <div aria-hidden="true" className={`${ROW} pb-2 text-xs lowercase text-muted`}>
        <span>size</span><span className="text-right">in stock</span><span className="text-right">held</span>
        <span>new count</span>
      </div>
      {sorted.map((v) => <StockRow key={v.id} variant={v} />)}
    </div>
  );
}

function StockRow({ variant }: { variant: VariantView }) {
  const adminFetch = useAdminFetch();
  const [expected, setExpected] = useState(variant.stock);
  const [held, setHeld] = useState(variant.held);
  const [value, setValue] = useState(String(variant.stock));
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState<Note>(null);
  const size = variant.size;
  const parsed = /^\d{1,4}$/.test(value.trim()) ? Number(value.trim()) : null;

  async function save(e: FormEvent) {
    e.preventDefault();
    if (parsed === null) {
      setNote({ tone: "warn", text: "a whole number, 0 to 9999" });
      return;
    }
    setBusy(true);
    setNote(null);
    try {
      const saved = await adminFetch<VariantView>(`/api/admin/variants/${variant.id}/stock`, { method: "PUT", json: { expected, stock: parsed } });
      setExpected(saved.stock);
      setHeld(saved.held);
      setValue(String(saved.stock));
      setNote({ tone: "ok", text: "saved" });
    } catch (err) {
      const current = err instanceof ApiError && err.status === 409 ? Number(err.body?.current) : NaN;
      if (Number.isFinite(current)) {
        // Someone (or a sale) changed it: show the real figure and compare against it next time.
        setExpected(current);
        setNote({ tone: "warn", text: `now ${current} — check and save again` });
      } else {
        setNote({ tone: "warn", text: err instanceof ApiError ? err.detail : "couldn't save — try again" });
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <form role="group" aria-label={`size ${size}`} onSubmit={save}
      className={`${ROW} gap-y-1.5 py-2.5`}>
      <span className="font-display text-lg">{size}</span>
      <span className={`text-right tabular-nums ${expected === 0 ? "text-pink-deep" : ""}`}>
        {expected}{expected === 0 && <span className="sr-only"> (sold out)</span>}
      </span>
      <span className="text-right tabular-nums text-muted">{held}</span>
      <div className="flex items-center justify-end gap-2">
        <label className="sr-only" htmlFor={`stock-${variant.id}`}>new stock for {size}</label>
        <input id={`stock-${variant.id}`} inputMode="numeric" value={value} onChange={(e) => { setValue(e.target.value); setNote(null); }}
          aria-invalid={note?.tone === "warn" ? true : undefined} className={`${adminControlBase} w-16 min-w-0 tabular-nums`} />
        <button type="submit" disabled={busy} aria-label={`save ${size}`} className={adminButton("secondary")}>{busy ? "saving…" : "save"}</button>
      </div>
      {note && (
        <span role={note.tone === "warn" ? "alert" : "status"} className={`col-span-4 text-right text-xs ${note.tone === "warn" ? "text-pink-deep" : "text-[#355a30]"}`}>
          {note.text}
        </span>
      )}
    </form>
  );
}
