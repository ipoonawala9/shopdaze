import type { Metadata } from "next";
import { Suspense } from "react";
import { OrderDetail } from "@/components/admin/orders/OrderDetail";

export const metadata: Metadata = { title: "order" };

type Props = { params: Promise<{ number: string }> };

async function Order({ params }: Props) {
  const { number } = await params;
  return <OrderDetail number={number} />;
}

export default function OrderPage(props: Props) {
  return (
    <Suspense fallback={<div aria-busy="true" className="h-64 animate-pulse rounded-xl bg-ink/5" />}>
      <Order {...props} />
    </Suspense>
  );
}
