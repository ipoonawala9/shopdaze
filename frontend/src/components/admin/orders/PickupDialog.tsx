"use client";

import { type FormEvent, useEffect, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import { formatDay, todayInIndia } from "@/lib/admin/format";
import type { PickupView } from "@/lib/admin/types";
import { AdminDialog } from "../AdminDialog";
import { AdminButton, AdminField, FormAlert, adminButton } from "../AdminUi";

/** Books a Delhivery pickup: a date from today on, a time, and how many parcels (the to-pack count to start with). */
export function PickupDialog({ parcels, onClose }: { parcels: number; onClose: () => void }) {
  const adminFetch = useAdminFetch();
  const today = todayInIndia();
  const [date, setDate] = useState(today);
  const [time, setTime] = useState("14:00");
  const [count, setCount] = useState(String(Math.max(parcels, 1)));
  const [recent, setRecent] = useState<PickupView[] | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [booked, setBooked] = useState<PickupView | null>(null);

  useEffect(() => {
    adminFetch<PickupView[]>("/api/admin/pickups").then(setRecent).catch(() => setRecent([]));
  }, [adminFetch]);

  const n = /^\d{1,3}$/.test(count) ? Number(count) : 0;
  const valid = date >= today && /^\d{2}:\d{2}$/.test(time) && n >= 1;

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (!valid || busy) return;
    setBusy(true);
    setError(null);
    try {
      const view = await adminFetch<PickupView | null>("/api/admin/pickups", { json: { date, time, expectedCount: n } });
      // The API answers null if the new pickup isn't among the recent ones; it's still booked, so never offer to book again.
      setBooked(view ?? { id: "", date, time, expectedCount: n, pickupId: null, createdAt: "" });
    } catch (err) {
      setError(err instanceof ApiError ? err.detail : "couldn't reach the shop's server — check Delhivery One before booking again");
    } finally {
      setBusy(false);
    }
  }

  if (booked) {
    return (
      <AdminDialog title="pickup booked" onClose={onClose}>
        <p className="text-sm">
          Delhivery collects {booked.expectedCount} {booked.expectedCount === 1 ? "parcel" : "parcels"} on {formatDay(booked.date)} from {booked.time.slice(0, 5)}.
          {booked.pickupId && <> reference <span className="font-mono">{booked.pickupId}</span>.</>}
        </p>
        <div className="mt-5 flex justify-end"><AdminButton onClick={onClose}>done</AdminButton></div>
      </AdminDialog>
    );
  }

  return (
    <AdminDialog title="book a pickup" description="Delhivery comes to the pickup address in settings." onClose={busy ? () => {} : onClose}>
      <form onSubmit={submit} noValidate className="space-y-4">
        <div className="grid grid-cols-2 gap-3">
          <AdminField id="pickup-date" label="date" type="date" min={today} value={date} onChange={(e) => setDate(e.target.value)}
            error={date && date < today ? "today or later" : undefined} />
          <AdminField id="pickup-time" label="time" type="time" value={time} onChange={(e) => setTime(e.target.value)} />
        </div>
        <AdminField id="pickup-count" label="number of parcels" inputMode="numeric" value={count} onChange={(e) => setCount(e.target.value)}
          hint={`${parcels} ${parcels === 1 ? "order is" : "orders are"} waiting to be packed`} />
        <FormAlert message={error} />
        <div className="flex justify-end gap-2">
          <AdminButton variant="secondary" onClick={onClose} disabled={busy}>cancel</AdminButton>
          <button type="submit" disabled={!valid || busy} className={adminButton("primary")}>{busy ? "booking…" : "book pickup"}</button>
        </div>
      </form>
      {recent && recent.length > 0 && (
        <div className="mt-6 border-t border-ink/10 pt-4">
          <h3 className="text-xs font-semibold uppercase tracking-[0.16em] text-ink/60">recently booked</h3>
          <ul className="mt-2 space-y-1 text-sm">
            {recent.slice(0, 5).map((p) => (
              <li key={p.id} className="flex justify-between gap-3 text-ink/80">
                <span>{formatDay(p.date)} · {p.time.slice(0, 5)}</span>
                <span className="tabular-nums text-muted">{p.expectedCount} {p.expectedCount === 1 ? "parcel" : "parcels"}</span>
              </li>
            ))}
          </ul>
        </div>
      )}
    </AdminDialog>
  );
}
