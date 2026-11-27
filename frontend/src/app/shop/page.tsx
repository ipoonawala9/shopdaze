import type { Metadata } from "next";
import { Suspense } from "react";
import { ShopResults } from "@/components/product/ShopResults";
import { GridSkeleton } from "@/components/ui/Skeletons";

export const metadata: Metadata = { title: "shop all", description: "Every Dazé piece: co-ord sets, mini dresses, tops and pants." };

export default function ShopPage({ searchParams }: { searchParams: Promise<Record<string, string | string[] | undefined>> }) {
  return (
    <div className="mx-auto max-w-7xl px-4 pt-10 sm:px-6">
      <h1 className="mb-6 text-4xl lowercase sm:text-5xl">shop all</h1>
      <Suspense fallback={<GridSkeleton />}>
        <ShopResults searchParams={searchParams} basePath="/shop" />
      </Suspense>
    </div>
  );
}
