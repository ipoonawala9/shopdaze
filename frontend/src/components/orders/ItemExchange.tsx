"use client";

import { useState } from "react";
import { formatDateTime } from "@/lib/format";
import type { OrderItem } from "@/lib/orders";
import { ExchangeDialog } from "./ExchangeDialog";

/** One order line's exchange state: the request button while eligible, or where an earlier request stands. */
export function ItemExchange({ orderNumber, item, onRequested }: { orderNumber: string; item: OrderItem; onRequested: () => void }) {
  const [open, setOpen] = useState(false);
  const x = item.exchange;
  if (!x) return null;
  const swap = `${item.size} → ${x.requestedSize}`;
  const message =
    x.status === "REQUESTED" ? `exchange requested: ${swap} · we'll review it shortly`
    : x.status === "APPROVED" ? "exchange approved — please send the item back (check your email for the address)"
    : x.status === "REJECTED" ? `exchange declined: ${x.note ?? ""}`.trim()
    : x.status === "RECEIVED" ? "we've received your return — your new size ships soon"
    : null;
  if (!message && !x.eligible) return null;
  return (
    <div className="mt-2 space-y-1.5 text-xs">
      {message && <p className="text-pink-deep">{message}</p>}
      {x.eligible && (
        <p className="flex flex-wrap items-center gap-2">
          <button type="button" onClick={() => setOpen(true)} className="rounded-full border border-ink px-3 py-1 lowercase hover:bg-ink hover:text-cream">
            request a size exchange
          </button>
          {x.deadline && <span className="text-muted">until {formatDateTime(x.deadline)}</span>}
        </p>
      )}
      {open && <ExchangeDialog open onClose={() => setOpen(false)} orderNumber={orderNumber} item={item} onRequested={onRequested} />}
    </div>
  );
}
