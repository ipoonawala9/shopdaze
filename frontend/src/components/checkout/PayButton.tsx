"use client";

import { useRouter } from "next/navigation";
import { useRef, useState } from "react";
import { ApiError, apiFetch } from "@/lib/api";
import { useCart } from "@/lib/cart-store";
import { formatPaise } from "@/lib/format";
import type { CartView, CheckoutSession, PaymentConfirmation, PlaceOrderPayload } from "@/lib/orders";
import { PaymentDismissed, PaymentFailed, launchPayment } from "@/lib/payments";

const KEY = "daze_checkout_attempt";

/**
 * One idempotency key per checkout attempt, tied to what's being bought. A reload or double click reuses
 * it (same order); changing the bag, address, delivery or packaging name starts a fresh attempt.
 */
function attemptKey(fingerprint: string): string {
  try {
    const raw = sessionStorage.getItem(KEY);
    if (raw) {
      const saved = JSON.parse(raw) as { fp?: string; key?: string };
      if (saved.fp === fingerprint && saved.key) return saved.key;
    }
    const key = crypto.randomUUID();
    sessionStorage.setItem(KEY, JSON.stringify({ fp: fingerprint, key }));
    return key;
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

const code = (e: unknown) => (e instanceof ApiError ? (e.body?.code as string | undefined) : undefined);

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
      const fingerprint = JSON.stringify({ body, bag: useCart.getState().items.map((i) => [i.slug, i.size, i.qty]) });
      const place = () => apiFetch<CheckoutSession>("/api/account/checkout", { json: { ...body, idempotencyKey: attemptKey(fingerprint) } });
      let session: CheckoutSession;
      try {
        try {
          session = await place();
        } catch (e) {
          if (code(e) !== "CHECKOUT_CHANGED") throw e;
          forgetKey(); // the server cancelled the outdated attempt; start a fresh one once
          session = await place();
        }
      } catch (e) {
        if (code(e) === "ALREADY_PAID") {
          // Paid already (e.g. the confirmation was lost on the way back): show the order, never charge again.
          paid.current = true;
          setDone(true);
          useCart.getState().clear();
          forgetKey();
          router.push(`/orders/${(e as ApiError).body?.orderNumber as string}`);
          return;
        }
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
