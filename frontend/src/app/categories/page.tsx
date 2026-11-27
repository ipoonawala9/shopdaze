import type { Metadata } from "next";
import { Suspense } from "react";
import { CategoryTiles } from "@/components/home/CategoryTiles";
import { BlockSkeleton } from "@/components/ui/Skeletons";

export const metadata: Metadata = { title: "shop by category" };

export default function CategoriesPage() {
  return (
    <div className="mx-auto max-w-7xl px-4 pt-10 sm:px-6">
      <h1 className="text-4xl lowercase sm:text-5xl">shop by category</h1>
      <p className="mb-8 mt-2 text-muted">sets for matching days, tops and bottoms to mix, minis for everything in between.</p>
      <Suspense fallback={<BlockSkeleton className="h-[600px]" />}>
        <CategoryTiles large />
      </Suspense>
    </div>
  );
}
