"use client";

import Link from "next/link";
import { useState, type FormEvent } from "react";
import { FormError } from "@/components/ui/Field";
import { Modal } from "@/components/ui/Modal";
import { ApiError, apiFetch } from "@/lib/api";
import type { OrderItem } from "@/lib/orders";

const SIZES = ["XS", "S", "M", "L"] as const;
const MAX_REASON = 500;

export function ExchangeDialog({ open, onClose, orderNumber, item, onRequested }: {
  open: boolean; onClose: () => void; orderNumber: string; item: OrderItem; onRequested: () => void;
}) {
  const [size, setSize] = useState<string | null>(null);
  const [qty, setQty] = useState(item.qty);
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const canSend = !!size && reason.trim().length > 0 && !busy;

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    if (!canSend) return;
    setBusy(true);
    setError(null);
    try {
      await apiFetch(`/api/account/orders/${encodeURIComponent(orderNumber)}/exchanges`, {
        json: { itemId: item.id, size, qty, reason: reason.trim() },
      });
      onRequested();
      onClose();
    } catch (err) {
      setError(err instanceof ApiError ? err.detail : "couldn't send your request — try again");
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal open={open} onClose={onClose} title="request a size exchange">
      <form onSubmit={onSubmit} className="space-y-5 text-sm">
        <p className="text-muted">{item.name} · you have size {item.size}</p>
        <fieldset>
          <legend className="mb-2 lowercase">new size</legend>
          <div className="flex gap-2">
            {SIZES.filter((s) => s !== item.size).map((s) => (
              <label key={s} className={`flex h-11 w-14 cursor-pointer items-center justify-center rounded-full border ${size === s ? "border-ink bg-ink text-cream" : "border-line bg-white hover:border-ink"}`}>
                <input type="radio" name="exchange-size" value={s} checked={size === s} onChange={() => setSize(s)} className="sr-only" aria-label={s} />
                {s}
              </label>
            ))}
          </div>
        </fieldset>
        {item.qty > 1 && (
          <div>
            <label htmlFor="exchange-qty" className="mb-1.5 block lowercase">how many</label>
            <select id="exchange-qty" value={qty} onChange={(e) => setQty(Number(e.target.value))} className="rounded-2xl border border-line bg-white px-4 py-2.5">
              {Array.from({ length: item.qty }, (_, i) => i + 1).map((n) => <option key={n} value={n}>{n}</option>)}
            </select>
          </div>
        )}
        <div>
          <label htmlFor="exchange-reason" className="mb-1.5 block lowercase">what&apos;s not right about the fit?</label>
          <textarea id="exchange-reason" rows={3} maxLength={MAX_REASON} value={reason} onChange={(e) => setReason(e.target.value)}
            className="w-full rounded-2xl border border-line bg-white px-4 py-3 outline-none focus:border-ink" />
          <p className="mt-1 text-right text-xs text-muted">{reason.length}/{MAX_REASON}</p>
        </div>
        <p className="text-xs text-muted">
          exchanges are for size only. the item must be unworn with tags attached, and you arrange the return shipping.{" "}
          <Link href="/policies/returns-exchanges" className="underline underline-offset-2">read the exchange policy</Link>
        </p>
        <FormError message={error} />
        <button type="submit" disabled={!canSend} className="w-full rounded-full bg-ink py-3.5 lowercase text-cream transition-colors hover:bg-pink-deep disabled:cursor-not-allowed disabled:bg-muted/40">
          send request
        </button>
      </form>
    </Modal>
  );
}
