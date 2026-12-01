import type { Metadata } from "next";
import { Suspense } from "react";
import { ProductScreen } from "@/components/admin/products/ProductScreen";

export const metadata: Metadata = { title: "product" };

type Props = { params: Promise<{ id: string }> };

async function Product({ params }: Props) {
  const { id } = await params;
  return <ProductScreen id={id} />;
}

export default function ProductPage(props: Props) {
  return (
    <Suspense fallback={<div aria-busy="true" className="h-64 animate-pulse rounded-xl bg-ink/5" />}>
      <Product {...props} />
    </Suspense>
  );
}
