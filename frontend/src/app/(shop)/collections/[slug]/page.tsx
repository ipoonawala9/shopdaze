import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { Suspense } from "react";
import { ShopResults } from "@/components/product/ShopResults";
import { GridSkeleton } from "@/components/ui/Skeletons";
import { formatPaise } from "@/lib/format";
import { NotFoundError, serverFetch } from "@/lib/server-api";
import type { Collection, ProductPage } from "@/lib/types";

type Props = { params: Promise<{ slug: string }>; searchParams: Promise<Record<string, string | string[] | undefined>> };

async function load(slug: string) {
  try {
    return await serverFetch<Collection>(`/api/collections/${encodeURIComponent(slug)}`);
  } catch (e) {
    if (e instanceof NotFoundError) return null;
    throw e;
  }
}

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const c = await load((await params).slug);
  return c ? { title: c.name, description: c.description ?? undefined } : { title: "not found" };
}

/** The collection is themed as a café menu, so its intro is set like one. */
async function MenuCard({ slug }: { slug: string }) {
  const page = await serverFetch<ProductPage>(`/api/products?collection=${encodeURIComponent(slug)}&pageSize=12`);
  return (
    <ul className="mx-auto max-w-xl space-y-2 rounded-3xl border border-line bg-white/60 px-6 py-6 text-sm">
      {page.items.map((p) => (
        <li key={p.slug} className="flex items-baseline gap-2">
          <a href={`/products/${p.slug}`} className="lowercase hover:text-pink-deep">{p.name}</a>
          <span aria-hidden="true" className="flex-1 border-b border-dotted border-muted/50" />
          {p.discountPercent > 0 && <s className="text-muted">{formatPaise(p.mrp)}</s>}
          <span className="font-medium">{formatPaise(p.salePrice)}</span>
        </li>
      ))}
    </ul>
  );
}

async function CollectionView({ params, searchParams }: Props) {
  const { slug } = await params;
  const collection = await load(slug);
  if (!collection) notFound();
  return (
    <>
      <header className="mb-12 text-center">
        <p className="text-xs lowercase tracking-wide text-pink-deep">collection</p>
        <h1 className="mt-1 text-5xl lowercase sm:text-6xl">{collection.name}</h1>
        {collection.description && <p className="mx-auto mt-3 max-w-lg text-muted">{collection.description}</p>}
        <div className="mt-8"><MenuCard slug={slug} /></div>
      </header>
      <ShopResults searchParams={searchParams} basePath={`/collections/${slug}`} collection={slug} />
    </>
  );
}

export default function CollectionPage(props: Props) {
  return (
    <div className="mx-auto max-w-7xl px-4 pt-12 sm:px-6">
      <Suspense fallback={<GridSkeleton />}>
        <CollectionView {...props} />
      </Suspense>
    </div>
  );
}
