"use client";

import { useState, type FormEvent } from "react";
import { TrackingTimeline } from "@/components/orders/TrackingTimeline";
import { Field, FormError } from "@/components/ui/Field";
import { ApiError, apiFetch } from "@/lib/api";
import { formatDate } from "@/lib/format";
import type { TrackingView } from "@/lib/orders";

export function TrackForm() {
  const [number, setNumber] = useState("");
  const [email, setEmail] = useState("");
  const [result, setResult] = useState<TrackingView | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setResult(null);
    setBusy(true);
    try {
      setResult(await apiFetch<TrackingView>("/api/track", { json: { orderNumber: number.trim().toUpperCase(), email: email.trim() } }));
    } catch (err) {
      if (err instanceof ApiError && err.status === 429) setError("too many tries — wait a few minutes");
      else setError(err instanceof ApiError ? err.detail : "couldn't look that up — try again");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="space-y-8">
      <form onSubmit={onSubmit} className="grid gap-4 sm:grid-cols-[1fr_1fr_auto] sm:items-end">
        <Field id="track-number" label="order number" placeholder="DZ-10001" autoComplete="off" required value={number}
          onChange={(e) => setNumber(e.target.value)} />
        <Field id="track-email" label="email used at checkout" type="email" autoComplete="email" required value={email}
          onChange={(e) => setEmail(e.target.value)} />
        <button type="submit" disabled={busy} className="rounded-full bg-ink px-8 py-3 text-sm lowercase text-cream transition-colors hover:bg-pink-deep disabled:opacity-50">
          track
        </button>
      </form>
      <FormError message={error} />
      {result && (
        <section aria-live="polite" className="space-y-4">
          <p className="text-sm">
            <span className="font-medium">order <span className="normal-case">{result.orderNumber}</span></span>
            <span className="text-muted"> · placed {formatDate(result.placedAt)} · to {result.deliveryCity}</span>
          </p>
          {result.tracking ? (
            <TrackingTimeline tracking={result.tracking} />
          ) : (
            <div className="rounded-2xl bg-blush px-5 py-4 text-sm">
              <p className="font-medium">{result.statusLabel}</p>
              <p className="mt-1">packed soon — we&apos;ll email tracking once it ships</p>
            </div>
          )}
        </section>
      )}
    </div>
  );
}
