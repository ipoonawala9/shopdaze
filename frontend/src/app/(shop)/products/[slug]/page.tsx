import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { Suspense } from "react";
import { Gallery } from "@/components/product/Gallery";
import { PriceTag } from "@/components/product/PriceTag";
import { ProductAccordions } from "@/components/product/ProductAccordions";
import { ProductPurchase } from "@/components/product/ProductPurchase";
import { RecentlyViewed } from "@/components/product/RecentlyViewed";
import { RecommendationRows } from "@/components/product/RecommendationRows";
import { TrackView } from "@/components/product/TrackView";
import { BlockSkeleton } from "@/components/ui/Skeletons";
import { NotFoundError, serverFetch } from "@/lib/server-api";
import type { ProductDetail } from "@/lib/types";

type Props = { params: Promise<{ slug: string }> };

async function load(slug: string): Promise<ProductDetail | null> {
  try {
    return await serverFetch<ProductDetail>(`/api/products/${encodeURIComponent(slug)}`);
  } catch (e) {
    if (e instanceof NotFoundError) return null;
    throw e;
  }
}

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const p = await load((await params).slug);
  if (!p) return { title: "not found" };
  return {
    title: p.name,
    description: p.description,
    openGraph: { title: `${p.name} | Dazé`, description: p.description, images: p.image ? [p.image] : undefined },
  };
}

async function ProductView({ params }: Props) {
  const product = await load((await params).slug);
  if (!product) notFound();
  return (
    <>
    <div className="grid gap-8 lg:grid-cols-[1.15fr_1fr] lg:gap-14">
      <TrackView slug={product.slug} />
      <Gallery images={product.images} name={product.name} />
      <div className="lg:sticky lg:top-24 lg:self-start">
        <nav aria-label="breadcrumb" className="mb-4 text-xs lowercase text-muted">
          <Link href="/shop" className="hover:text-ink">shop</Link> /{" "}
          <Link href={`/shop/${product.category.slug}`} className="hover:text-ink">{product.category.name}</Link>
        </nav>
        <h1 className="text-4xl lowercase sm:text-5xl">{product.name}</h1>
        <p className="mt-1 text-sm lowercase text-muted">{product.colourLabel}</p>
        <div className="mt-4"><PriceTag mrp={product.mrp} salePrice={product.salePrice} discountPercent={product.discountPercent} large /></div>
        <p className="mt-1 text-xs text-muted">inclusive of all charges · shipping calculated at checkout</p>
        <div className="mt-8"><ProductPurchase product={product} /></div>
        <p className="mt-4 rounded-2xl bg-blush px-4 py-3 text-sm">✿ packed with your name on it — every single order.</p>
        <div className="mt-8"><ProductAccordions product={product} /></div>
      </div>
    </div>
    <Suspense fallback={null}>
      <RecommendationRows slug={product.slug} />
    </Suspense>
    <RecentlyViewed slug={product.slug} />
    </>
  );
}

export default function ProductPage(props: Props) {
  return (
    <div className="mx-auto max-w-7xl px-4 pt-8 sm:px-6">
      <Suspense fallback={<div className="grid gap-8 lg:grid-cols-[1.15fr_1fr]"><BlockSkeleton className="aspect-[3/4]" /><BlockSkeleton className="h-96" /></div>}>
        <ProductView {...props} />
      </Suspense>
    </div>
  );
}
