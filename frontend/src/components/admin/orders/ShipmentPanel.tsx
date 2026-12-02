"use client";

import { type FormEvent, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import { formatWhen } from "@/lib/admin/format";
import type { OrderStatus, ShipmentView } from "@/lib/admin/types";
import { AdminButton, AdminField, FormAlert, adminButton } from "../AdminUi";
import { StatusChip } from "../StatusChip";

type Mode = "idle" | "record" | "cancel";

/**
 * The order's shipment with Delhivery. Nothing yet (or a failed or cancelled attempt): create one, or record a waybill
 * made in Delhivery One. Manifested: print the label, or mark it cancelled if it was cancelled in Delhivery One. After
 * pickup: where it is. A pending refund holds shipping until it's settled; a refunded order still waiting for pickup must
 * be cancelled, not labelled. Each action's button stays disabled while it runs; a carrier timeout's message is shown as sent.
 */
export function ShipmentPanel({ number, orderStatus, shipment, refundPending = false, onChanged }: {
  number: string; orderStatus: OrderStatus; shipment: ShipmentView | null; refundPending?: boolean; onChanged: (s: ShipmentView) => void;
}) {
  const adminFetch = useAdminFetch();
  const [mode, setMode] = useState<Mode>("idle");
  const [waybill, setWaybill] = useState("");
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const path = `/api/admin/orders/${encodeURIComponent(number)}/shipment`;
  const status = shipment?.status ?? null;
  const refunded = orderStatus === "REFUNDED";
  const shippable = orderStatus === "PAID" && (status === null || status === "FAILED" || status === "CANCELLED");
  const canCreate = shippable && !refundPending;

  async function run(e: FormEvent | null, url: string, json: unknown) {
    e?.preventDefault();
    if (busy) return;
    setBusy(true);
    setError(null);
    try {
      const view = await adminFetch<ShipmentView>(url, { json });
      setMode("idle");
      setWaybill("");
      setReason("");
      onChanged(view);
    } catch (err) {
      setError(err instanceof ApiError ? err.detail : "couldn't reach the shop's server — check Delhivery One before trying again");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="space-y-4 text-sm">
      {shipment && (
        <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
          <StatusChip kind="shipment" status={shipment.status} />
          {shipment.waybill && <span className="text-muted">waybill <span className="font-mono text-ink">{shipment.waybill}</span></span>}
        </div>
      )}
      {shipment?.failureReason && (status === "FAILED" || status === "CANCELLED") && (
        <p className="rounded-lg bg-ink/[0.04] px-3 py-2 text-ink/80">{shipment.failureReason}</p>
      )}

      {!shipment && orderStatus !== "PAID" && <p className="text-muted">nothing to ship — the order isn&apos;t paid.</p>}
      {status === "CREATING" && <p className="text-muted">being created with Delhivery — refresh in a moment.</p>}

      {shippable && refundPending && <p className="text-pink-deep">a refund is pending — settle it before shipping.</p>}
      {canCreate && mode === "idle" && (
        <div className="flex flex-wrap gap-2">
          <AdminButton onClick={() => run(null, path, {})} disabled={busy}>{busy ? "creating…" : "create shipment"}</AdminButton>
          <AdminButton variant="secondary" onClick={() => { setMode("record"); setError(null); }} disabled={busy}>record an existing waybill</AdminButton>
        </div>
      )}
      {canCreate && mode === "record" && (
        <form onSubmit={(e) => run(e, `${path}/record`, { waybill: waybill.trim() })} className="space-y-3">
          <AdminField id={`waybill-${number}`} label="waybill from Delhivery One" inputMode="numeric" autoComplete="off" value={waybill}
            onChange={(e) => setWaybill(e.target.value)} hint="for a shipment you made in Delhivery One directly" />
          <div className="flex gap-2">
            <button type="submit" disabled={busy || !waybill.trim()} className={adminButton("primary")}>{busy ? "recording…" : "record waybill"}</button>
            <AdminButton variant="secondary" onClick={() => setMode("idle")} disabled={busy}>cancel</AdminButton>
          </div>
        </form>
      )}

      {status === "MANIFESTED" && mode !== "cancel" && (
        <div className="flex flex-wrap gap-2">
          {refunded ? (
            <p className="basis-full text-pink-deep">refunded — cancel this shipment with the courier, then mark it cancelled</p>
          ) : (
            <a href={`${path}/label`} target="_blank" rel="noopener noreferrer" className={adminButton("primary")}>
              print label <span aria-hidden="true">↗</span>
            </a>
          )}
          <AdminButton variant="secondary" onClick={() => { setMode("cancel"); setError(null); }}>mark cancelled</AdminButton>
        </div>
      )}
      {status === "MANIFESTED" && mode === "cancel" && (
        <form onSubmit={(e) => run(e, `${path}/cancel`, { reason: reason.trim() })} className="space-y-3">
          <p className="text-muted">cancel it in Delhivery One first — this only records that it&apos;s cancelled{refunded ? "" : ", so you can ship it again"}.</p>
          <AdminField id={`cancel-${number}`} label="why it was cancelled" maxLength={200} value={reason} onChange={(e) => setReason(e.target.value)} />
          <div className="flex gap-2">
            <button type="submit" disabled={busy || !reason.trim()} className={adminButton("primary")}>{busy ? "saving…" : "mark as cancelled"}</button>
            <AdminButton variant="secondary" onClick={() => setMode("idle")} disabled={busy}>keep it</AdminButton>
          </div>
        </form>
      )}

      <FormAlert message={error} />

      {shipment && shipment.events.length > 0 && (
        <ol aria-label="tracking" className="relative space-y-3 border-l border-ink/15 pl-4">
          {shipment.events.map((ev, i) => (
            <li key={`${ev.at}-${i}`} className="relative">
              <span aria-hidden="true" className={`absolute -left-[21px] top-1.5 h-2 w-2 rounded-full ${i === 0 ? "bg-pink-deep" : "bg-ink/25"}`} />
              <p className={i === 0 ? "font-medium" : "text-ink/80"}>{ev.status}{ev.location ? ` · ${ev.location}` : ""}</p>
              <p className="text-xs text-muted">{[formatWhen(ev.at), ev.detail].filter(Boolean).join(" — ")}</p>
            </li>
          ))}
        </ol>
      )}
      {shipment && status !== null && !["CREATING", "FAILED", "CANCELLED", "MANIFESTED"].includes(status) && shipment.events.length === 0 && (
        <p className="text-muted">no scans from Delhivery yet.</p>
      )}
    </div>
  );
}
