"use client";

import { useCallback, useEffect, useState } from "react";
import { useAuth } from "@/components/auth/AuthProvider";
import { OrderDetailView } from "@/components/orders/OrderDetailView";
import { BlockSkeleton } from "@/components/ui/Skeletons";
import { ApiError, apiFetch } from "@/lib/api";
import type { CheckoutSession, OrderDetail } from "@/lib/orders";
import { PaymentDismissed, launchPayment } from "@/lib/payments";

export function OrderPage({ number, celebrate }: { number: string; celebrate: boolean }) {
  const { me } = useAuth();
  const [order, setOrder] = useState<OrderDetail | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(
    () => apiFetch<OrderDetail>(`/api/account/orders/${encodeURIComponent(number)}`)
      .then(setOrder)
      .catch((e) => setError(e instanceof ApiError && e.status === 404 ? "we couldn't find that order on your account." : "couldn't load your order — refresh to try again")),
    [number],
  );

  useEffect(() => {
    void load();
  }, [load]);

  async function retry() {
    setNotice(null);
    try {
      const session = await apiFetch<CheckoutSession>(`/api/account/checkout/${encodeURIComponent(number)}/session`);
      const result = await launchPayment(session, { onDismiss: () => {} });
      await apiFetch(`/api/account/checkout/${encodeURIComponent(number)}/verify`, { json: result });
      await load();
    } catch (e) {
      if (e instanceof PaymentDismissed) setNotice("payment not completed — you can try again while your sizes are held.");
      else setNotice(e instanceof ApiError ? e.detail : e instanceof Error ? e.message : "payment didn't go through");
      await load();
    }
  }

  if (error) return <p className="rounded-2xl bg-blush px-5 py-4 text-sm text-pink-deep">{error}</p>;
  if (!order) return <BlockSkeleton className="h-[480px]" />;

  const first = (me?.fullName ?? "").trim().split(/\s+/)[0]?.toLowerCase();
  return (
    <>
      {celebrate && order.status === "PAID" ? (
        <header className="mb-10">
          <p className="font-script text-6xl text-pink-deep">thank you{first ? `, ${first}` : ""}!</p>
          <h1 className="mt-1 text-3xl lowercase sm:text-4xl">order <span className="normal-case">{order.number}</span> is confirmed</h1>
          <p className="mt-2 text-sm text-muted">we&apos;ve emailed your confirmation. we&apos;ll pack it with your name on it and email tracking once it ships.</p>
        </header>
      ) : (
        <h1 className="mb-8 text-4xl lowercase">your order</h1>
      )}
      {notice && <p role="status" className="mb-6 rounded-2xl bg-blush px-5 py-3 text-sm text-pink-deep">{notice}</p>}
      <OrderDetailView order={order} onRetryPayment={retry} onExchangeRequested={() => void load()} />
    </>
  );
}
