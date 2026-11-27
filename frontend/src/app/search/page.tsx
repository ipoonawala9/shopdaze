import type { Metadata } from "next";
import { Suspense } from "react";
import { ShopResults, toURLSearchParams } from "@/components/product/ShopResults";
import { GridSkeleton } from "@/components/ui/Skeletons";

export const metadata: Metadata = { title: "search", robots: { index: false } };

type SP = Record<string, string | string[] | undefined>;

async function SearchView({ searchParams }: { searchParams: Promise<SP> }) {
  const q = (toURLSearchParams(await searchParams).get("q") ?? "").trim().slice(0, 100);
  if (!q) return <p className="py-16 text-center text-muted">type something to search — try “stripes” or “white dress”.</p>;
  return (
    <>
      <h1 className="mb-6 text-3xl lowercase sm:text-4xl">results for “{q}”</h1>
      <ShopResults searchParams={searchParams} basePath="/search" q={q} />
    </>
  );
}

export default function SearchPage({ searchParams }: { searchParams: Promise<SP> }) {
  return (
    <div className="mx-auto max-w-7xl px-4 pt-10 sm:px-6">
      <Suspense fallback={<GridSkeleton />}>
        <SearchView searchParams={searchParams} />
      </Suspense>
    </div>
  );
}
