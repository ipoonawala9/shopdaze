import type { Metadata } from "next";
import { Suspense } from "react";
import { CustomerDetail } from "@/components/admin/customers/CustomerDetail";

export const metadata: Metadata = { title: "customer" };

type Props = { params: Promise<{ id: string }> };

async function Customer({ params }: Props) {
  const { id } = await params;
  return <CustomerDetail id={id} />;
}

export default function CustomerPage(props: Props) {
  return (
    <Suspense fallback={<div aria-busy="true" className="h-64 animate-pulse rounded-xl bg-ink/5" />}>
      <Customer {...props} />
    </Suspense>
  );
}
