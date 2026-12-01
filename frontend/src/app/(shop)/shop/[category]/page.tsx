import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { Suspense } from "react";
import { ShopResults } from "@/components/product/ShopResults";
import { GridSkeleton } from "@/components/ui/Skeletons";
import { serverFetch } from "@/lib/server-api";
import type { Category } from "@/lib/types";

type Props = { params: Promise<{ category: string }>; searchParams: Promise<Record<string, string | string[] | undefined>> };

async function findCategory(slug: string) {
  const categories = await serverFetch<Category[]>("/api/categories");
  return categories.find((c) => c.slug === slug);
}

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const category = await findCategory((await params).category);
  return category ? { title: category.name, description: `Shop Dazé ${category.name}.` } : { title: "not found" };
}

async function CategoryView({ params, searchParams }: Props) {
  const { category: slug } = await params;
  const category = await findCategory(slug);
  if (!category) notFound();
  return (
    <>
      <h1 className="mb-6 text-4xl lowercase sm:text-5xl">{category.name}</h1>
      <ShopResults searchParams={searchParams} basePath={`/shop/${slug}`} category={slug} />
    </>
  );
}

export default function CategoryPage(props: Props) {
  return (
    <div className="mx-auto max-w-7xl px-4 pt-10 sm:px-6">
      <Suspense fallback={<GridSkeleton />}>
        <CategoryView {...props} />
      </Suspense>
    </div>
  );
}
