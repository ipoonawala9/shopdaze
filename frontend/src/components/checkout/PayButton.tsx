"use client";

import { useRouter } from "next/navigation";
import { useRef, useState } from "react";
import { ApiError, apiFetch } from "@/lib/api";
import { useCart } from "@/lib/cart-store";
import { formatPaise } from "@/lib/format";
import type { CartView, CheckoutSession, PaymentConfirmation, PlaceOrderPayload } from "@/lib/orders";
import { PaymentDismissed, PaymentFailed, launchPayment } from "@/lib/payments";

const KEY = "daze_checkout_key";

/** One key per checkout attempt, kept across reloads and double clicks so the server returns the same order. */
function attemptKey(): string {
  try {
    const existing = sessionStorage.getItem(KEY);
    if (existing) return existing;
    const fresh = crypto.randomUUID();
    sessionStorage.setItem(KEY, fresh);
    return fresh;
  } catch {
    return crypto.randomUUID();
  }
}

function forgetKey() {
  try {
    sessionStorage.removeItem(KEY);
  } catch {
    /* storage blocked */
  }
}

export function PayButton({ total, payload, disabled, disabledLabel, onCartProblem }: {
  total: number; payload(): PlaceOrderPayload | null; disabled: boolean; disabledLabel?: string; onCartProblem(cart: CartView | null): void;
}) {
  const router = useRouter();
  const busy = useRef(false);
  const paid = useRef(false);
  const [working, setWorking] = useState(false);
  const [done, setDone] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);

  async function pay() {
    const body = payload();
    if (!body || busy.current || paid.current) return;
    busy.current = true;
    setWorking(true);
    setNotice(null);
    try {
      let session: CheckoutSession;
      try {
        session = await apiFetch<CheckoutSession>("/api/account/checkout", { json: { ...body, idempotencyKey: attemptKey() } });
      } catch (e) {
        if (e instanceof ApiError && e.status === 409) {
          onCartProblem((e.body?.cart as CartView | undefined) ?? null);
          setNotice(e.detail);
        } else {
          if (e instanceof ApiError && (e.status === 410 || e.status === 503)) forgetKey();
          setNotice(e instanceof ApiError ? e.detail : "couldn't reach dazé — check your connection and try again");
        }
        return;
      }
      let result;
      try {
        result = await launchPayment(session, { onDismiss: () => {} });
      } catch (e) {
        if (e instanceof PaymentDismissed) setNotice("payment not completed — we're holding your sizes for 15 minutes. tap pay to try again.");
        else if (e instanceof PaymentFailed) setNotice(e.message);
        else setNotice("payment didn't go through — no money was taken. try again.");
        return;
      }
      const confirmed = await apiFetch<PaymentConfirmation>(`/api/account/checkout/${session.orderNumber}/verify`, { json: result });
      paid.current = true; // stay locked while we navigate to the order
      setDone(true);
      useCart.getState().clear();
      forgetKey();
      router.push(`/orders/${confirmed.orderNumber}?new=1`);
    } catch (e) {
      setNotice(e instanceof ApiError ? e.detail : "something went wrong confirming your payment — check your orders before trying again");
    } finally {
      if (!paid.current) {
        busy.current = false;
        setWorking(false);
      }
    }
  }

  return (
    <div>
      <button
        type="button"
        onClick={pay}
        disabled={disabled || working}
        className="w-full rounded-full bg-ink py-4 text-sm lowercase tracking-wide text-cream transition-colors hover:bg-pink-deep disabled:cursor-not-allowed disabled:bg-muted/40"
      >
        {disabled && disabledLabel ? disabledLabel : done ? "paid — opening your order…" : working ? "opening payment…" : `pay ${formatPaise(total)}`}
      </button>
      {notice && <p role="status" className="mt-3 text-sm text-pink-deep">{notice}</p>}
    </div>
  );
}
