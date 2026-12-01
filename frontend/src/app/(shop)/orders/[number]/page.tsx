import type { Metadata } from "next";
import { Suspense } from "react";
import { RequireAuth } from "@/components/auth/RequireAuth";
import { BlockSkeleton } from "@/components/ui/Skeletons";
import { OrderPage } from "./OrderPage";

export const metadata: Metadata = { title: "your order", robots: { index: false } };

type Props = { params: Promise<{ number: string }>; searchParams: Promise<Record<string, string | string[] | undefined>> };

async function OrderLoader({ params, searchParams }: Props) {
  const { number } = await params;
  const celebrate = (await searchParams).new === "1";
  return (
    <RequireAuth>
      <OrderPage number={number} celebrate={celebrate} />
    </RequireAuth>
  );
}

export default function Page(props: Props) {
  return (
    <div className="mx-auto max-w-5xl px-4 pt-12 sm:px-6">
      <Suspense fallback={<BlockSkeleton className="h-[480px]" />}>
        <OrderLoader {...props} />
      </Suspense>
    </div>
  );
}
