"use client";

import { type FormEvent, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import { formatWhen, paiseToRupees, rupeesToPaise } from "@/lib/admin/format";
import type { RefundView } from "@/lib/admin/types";
import { AdminDialog } from "../AdminDialog";
import { AdminButton, AdminField, FormAlert, adminButton } from "../AdminUi";
import { Money, formatMoney } from "../Money";

/** The API's own 503 says the refund is recorded as pending; anyone else's 503 says nothing about it. */
const isRecordedPending = (e: ApiError) => e.status === 503 && e.detail.includes("settle it here");

/**
 * A manual refund through Razorpay (it asks for a fresh password or code first). The button stays disabled while the
 * request runs: the API has no idempotency key, so a double tap must not send two. If Razorpay doesn't answer, the
 * refund is recorded as pending and the message says to settle it once the Razorpay dashboard shows what happened.
 * Any other 5xx (the proxy lost the API, a platform timeout) is like no answer at all: the refund may have been made.
 */
export function RefundDialog({ number, refundablePaise, canRestock, onClose, onRefunded }: {
  number: string; refundablePaise: number; canRestock: boolean; onClose: () => void; onRefunded: () => void;
}) {
  const adminFetch = useAdminFetch();
  const [amount, setAmount] = useState(paiseToRupees(refundablePaise));
  const [reason, setReason] = useState("");
  const [restock, setRestock] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [pending, setPending] = useState<string | null>(null);
  // After a network error or a 5xx we can't know whether the refund was made, so this dialog never sends again.
  const [locked, setLocked] = useState(false);

  const paise = rupeesToPaise(amount);
  const amountOk = paise !== null && paise >= 100 && paise <= refundablePaise;
  const full = paise === refundablePaise;
  const restockAllowed = canRestock && full;
  const reasonOk = reason.trim().length >= 3;

  function changeAmount(value: string) {
    setAmount(value);
    if (rupeesToPaise(value) !== refundablePaise) setRestock(false);
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (!amountOk || !reasonOk || busy || locked) return;
    setBusy(true);
    setError(null);
    try {
      await adminFetch<RefundView>(`/api/admin/orders/${encodeURIComponent(number)}/refunds`, {
        json: { amountPaise: paise, reason: reason.trim(), restock: restock && restockAllowed },
      });
      onRefunded();
      onClose();
    } catch (err) {
      if (err instanceof ApiError && isRecordedPending(err)) {
        // Recorded as PENDING: the order now shows it with "settle".
        setPending(err.detail);
        onRefunded();
      } else if (err instanceof ApiError && err.status < 500) {
        setError(err.detail);
      } else {
        // No usable answer: the refund may or may not exist. Reload the order to show what the server has, and don't resend.
        setLocked(true);
        setError("couldn't reach the shop's server, so this refund may or may not have gone through — the order has been reloaded; check its refunds before trying again");
        onRefunded();
      }
      setBusy(false);
    }
  }

  if (pending) {
    return (
      <AdminDialog title="refund not confirmed yet" onClose={onClose}>
        <FormAlert message={pending} />
        <p className="mt-3 text-sm text-muted">it&apos;s listed under refunds as pending. once the Razorpay dashboard shows whether it went through, use “settle” there.</p>
        <div className="mt-5 flex justify-end"><AdminButton onClick={onClose}>close</AdminButton></div>
      </AdminDialog>
    );
  }

  return (
    <AdminDialog title={<>refund <span className="normal-case">{number}</span></>} onClose={busy ? () => {} : onClose}
      description={`up to ${formatMoney(refundablePaise)} can still be refunded to the original payment.`}>
      <form onSubmit={submit} noValidate className="space-y-4">
        <AdminField id="refund-amount" label="amount (₹)" inputMode="decimal" value={amount} onChange={(e) => changeAmount(e.target.value)}
          error={amount && !amountOk ? `between ₹1 and ${formatMoney(refundablePaise)}` : undefined} />
        <AdminField id="refund-reason" label="reason" maxLength={200} value={reason} onChange={(e) => setReason(e.target.value)}
          hint="the customer sees this in their email — at least 3 characters" />
        <label className={`flex items-start gap-2.5 text-sm ${restockAllowed ? "" : "text-ink/45"}`}>
          <input type="checkbox" className="mt-0.5 h-4 w-4 accent-pink-deep" disabled={!restockAllowed} checked={restock && restockAllowed}
            onChange={(e) => setRestock(e.target.checked)} aria-describedby="refund-restock-hint" />
          <span>
            put items back in stock
            <span id="refund-restock-hint" className="block text-xs text-muted">
              {canRestock ? "only when refunding everything that's left" : "the parcel has left — restock it when it comes back"}
            </span>
          </span>
        </label>
        <FormAlert message={error} />
        <div className="flex justify-end gap-2">
          <AdminButton variant="secondary" onClick={onClose} disabled={busy}>cancel</AdminButton>
          <button type="submit" disabled={!amountOk || !reasonOk || busy || locked} className={adminButton("primary")}>
            {busy ? "refunding…" : `refund ${amountOk && paise !== null ? formatMoney(paise) : ""}`.trim()}
          </button>
        </div>
      </form>
    </AdminDialog>
  );
}

const REFUND_TONE: Record<string, string> = {
  PENDING: "bg-[#fbeed6] text-[#7a4f0e]", SUCCEEDED: "bg-[#e4eee1] text-[#355a30]", FAILED: "bg-ink/[0.06] text-ink/60",
};

/** The order's refunds, oldest first. A pending refund, manual or automatic, gets "settle" once the Razorpay dashboard shows the outcome. */
export function RefundList({ refunds, onSettled }: { refunds: RefundView[]; onSettled: () => void }) {
  const [settling, setSettling] = useState<RefundView | null>(null);
  if (refunds.length === 0) return <p className="text-sm text-muted">no refunds</p>;
  return (
    <>
      <ul className="divide-y divide-ink/10">
        {refunds.map((r) => (
          <li key={r.id} className="flex flex-wrap items-center gap-x-3 gap-y-1 py-2.5 text-sm">
            <Money paise={r.amountPaise} className="font-medium" />
            <span className={`rounded-full px-2 py-0.5 text-xs lowercase ${REFUND_TONE[r.status] ?? REFUND_TONE.FAILED}`}>{r.status.toLowerCase()}</span>
            <span className="text-xs text-muted">{r.kind === "AUTO" ? "automatic" : "manual"} · {formatWhen(r.createdAt)}</span>
            {r.reason && <span className="basis-full text-xs text-ink/70">{r.reason}</span>}
            {r.razorpayRefundId && <span className="basis-full font-mono text-xs text-muted">{r.razorpayRefundId}</span>}
            {r.status === "PENDING" && (
              <AdminButton variant="secondary" className="ml-auto" onClick={() => setSettling(r)}>settle</AdminButton>
            )}
          </li>
        ))}
      </ul>
      {settling && <SettleDialog refund={settling} onClose={() => setSettling(null)} onSettled={() => { setSettling(null); onSettled(); }} />}
    </>
  );
}

function SettleDialog({ refund, onClose, onSettled }: { refund: RefundView; onClose: () => void; onSettled: () => void }) {
  const adminFetch = useAdminFetch();
  const [outcome, setOutcome] = useState<"SUCCEEDED" | "FAILED" | null>(null);
  const [refundId, setRefundId] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const ready = outcome === "FAILED" || (outcome === "SUCCEEDED" && refundId.trim().length > 0);

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (!ready || busy) return;
    setBusy(true);
    setError(null);
    try {
      await adminFetch<RefundView>(`/api/admin/refunds/${refund.id}/settle`, {
        json: { outcome, razorpayRefundId: outcome === "SUCCEEDED" ? refundId.trim() : null },
      });
      onSettled();
    } catch (err) {
      setError(err instanceof ApiError ? err.detail : "couldn't settle it — try again");
      setBusy(false);
    }
  }

  return (
    <AdminDialog title="settle this refund" onClose={busy ? () => {} : onClose}
      description={<>the <Money paise={refund.amountPaise} /> refund from {formatWhen(refund.createdAt)}. check the Razorpay dashboard first.</>}>
      <form onSubmit={submit} className="space-y-4">
        <fieldset className="space-y-2">
          <legend className="sr-only">what the Razorpay dashboard shows</legend>
          <label className="flex items-center gap-2.5 text-sm">
            <input type="radio" name="settle-outcome" checked={outcome === "SUCCEEDED"} onChange={() => setOutcome("SUCCEEDED")} className="accent-pink-deep" />
            it went through — Razorpay shows the refund
          </label>
          <label className="flex items-center gap-2.5 text-sm">
            <input type="radio" name="settle-outcome" checked={outcome === "FAILED"} onChange={() => setOutcome("FAILED")} className="accent-pink-deep" />
            it failed — no refund on Razorpay
          </label>
        </fieldset>
        {outcome === "SUCCEEDED" && (
          <AdminField id="settle-id" label="razorpay refund id (starts with rfnd_)" value={refundId} maxLength={40}
            onChange={(e) => setRefundId(e.target.value)} autoComplete="off" />
        )}
        <FormAlert message={error} />
        <div className="flex justify-end gap-2">
          <AdminButton variant="secondary" onClick={onClose} disabled={busy}>cancel</AdminButton>
          <button type="submit" disabled={!ready || busy} className={adminButton("primary")}>{busy ? "settling…" : "settle refund"}</button>
        </div>
      </form>
    </AdminDialog>
  );
}
