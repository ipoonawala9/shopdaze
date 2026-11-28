"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { OrderCard } from "@/components/orders/OrderCard";
import { apiFetch } from "@/lib/api";
import type { OrderSummary } from "@/lib/orders";

export function OrderList() {
  const [orders, setOrders] = useState<OrderSummary[] | null>(null);
  useEffect(() => {
    let cancelled = false;
    apiFetch<OrderSummary[]>("/api/account/orders").then((o) => !cancelled && setOrders(o)).catch(() => !cancelled && setOrders([]));
    return () => {
      cancelled = true;
    };
  }, []);
  if (orders === null) return <p className="text-sm text-muted">loading…</p>;
  if (orders.length === 0) {
    return (
      <div className="py-10 text-center">
        <p className="font-display text-2xl lowercase">no orders yet — the menu&apos;s open</p>
        <Link href="/shop" className="mt-5 inline-block rounded-full border border-ink px-6 py-2.5 text-sm lowercase hover:bg-ink hover:text-cream">shop all</Link>
      </div>
    );
  }
  return <ul className="space-y-3">{orders.map((o) => <li key={o.number}><OrderCard order={o} /></li>)}</ul>;
}
