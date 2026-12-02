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

/** What's being bought: the delivery choices and the bag. */
const fingerprintOf = (body: PlaceOrderPayload | null, items: { slug: string; size: string; qty: number }[]) =>
  JSON.stringify({ body, bag: items.map((i) => [i.slug, i.size, i.qty]) });

const totalChanged = (paise: number) => `the total changed to ${formatPaise(paise)} — tap pay again`;

const code = (e: unknown) => (e instanceof ApiError ? (e.body?.code as string | undefined) : undefined);

/**
 * Places the order and opens Razorpay, only ever for the total on the button. When the order comes back at another amount
 * (or the checkout changed), it stops, shows the new total and waits for another tap.
 */
export function PayButton({ total, payload, disabled, disabledLabel, onCartProblem, onTotalChanged }: {
  total: number; payload(): PlaceOrderPayload | null; disabled: boolean; disabledLabel?: string; onCartProblem(cart: CartView | null): void;
  /** Refreshes the quote; resolves to its total, or null if it couldn't. */
  onTotalChanged(): Promise<number | null>;
}) {
  const router = useRouter();
  const busy = useRef(false);
  const paid = useRef(false);
  const [working, setWorking] = useState(false);
  const [done, setDone] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  // The amount of the order already placed for exactly this attempt, once the shopper has been told about it.
  const [placed, setPlaced] = useState<{ fp: string; amount: number } | null>(null);
  const items = useCart((s) => s.items);
  const amountFor = (fp: string) => (placed?.fp === fp ? placed.amount : total);
  const shown = amountFor(fingerprintOf(payload(), items));

  async function pay() {
    const body = payload();
    if (!body || busy.current || paid.current) return;
    busy.current = true;
    setWorking(true);
    setNotice(null);
    try {
      const fingerprint = fingerprintOf(body, useCart.getState().items);
      let session: CheckoutSession;
      try {
        session = await apiFetch<CheckoutSession>("/api/account/checkout", { json: { ...body, idempotencyKey: attemptKey(fingerprint) } });
      } catch (e) {
        if (code(e) === "CHECKOUT_CHANGED") {
          forgetKey(); // the server cancelled the outdated attempt; the next tap starts a fresh one
          setPlaced(null);
          const fresh = await onTotalChanged();
          setNotice(fresh !== null && fresh !== shown ? totalChanged(fresh) : "your order changed — check the total and tap pay again");
          return;
        }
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
          if (e instanceof ApiError && (e.status === 410 || e.status === 503)) {
            forgetKey();
            setPlaced(null);
          }
          setNotice(e instanceof ApiError ? e.detail : "couldn't reach dazé — check your connection and try again");
        }
        return;
      }
      if (session.amount !== amountFor(fingerprint)) {
        // Razorpay would charge something other than the button says. The key stays, so the next tap resumes this order.
        setPlaced({ fp: fingerprint, amount: session.amount });
        setNotice(totalChanged(session.amount));
        await onTotalChanged();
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
        {disabled && disabledLabel ? disabledLabel : done ? "paid — opening your order…" : working ? "opening payment…" : `pay ${formatPaise(shown)}`}
      </button>
      {notice && <p role="status" className="mt-3 text-sm text-pink-deep">{notice}</p>}
    </div>
  );
}
