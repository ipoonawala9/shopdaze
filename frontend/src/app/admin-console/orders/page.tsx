import type { Metadata } from "next";
import { Suspense } from "react";
import { OrdersScreen } from "@/components/admin/orders/OrderTable";

export const metadata: Metadata = { title: "orders" };

// The open tab can come from the address (the overview links to "needs attention").
export default function OrdersPage() {
  return (
    <Suspense fallback={<div aria-busy="true" className="h-64 animate-pulse rounded-xl bg-ink/5" />}>
      <OrdersScreen />
    </Suspense>
  );
}
