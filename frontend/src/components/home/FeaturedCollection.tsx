import Link from "next/link";
import { connection } from "next/server";
import { CollectionChips } from "@/components/collections/CollectionChips";
import { ProductGrid } from "@/components/product/ProductGrid";
import { Section } from "@/components/ui/Section";
import { serverFetch } from "@/lib/server-api";
import type { Collection, ProductPage } from "@/lib/types";

const MAX_TRIES = 3;

/** The first live collection, in the shop's own order, that has something to sell. */
export async function pickFeatured(collections: Collection[], load: (slug: string) => Promise<ProductPage>) {
  for (const collection of collections.filter((c) => c.state === "LIVE").slice(0, MAX_TRIES)) {
    const page = await load(collection.slug);
    if (page.items.length) return { collection, page };
  }
  return null;
}

const seeAll = (href: string) => (
  <Link href={href} className="shrink-0 text-sm lowercase underline underline-offset-4 hover:text-pink-deep">see it all</Link>
);

/** The home page's products: the current collection under its own name, or the newest pieces when none is live. */
export async function FeaturedCollection() {
  await connection();
  const collections = await serverFetch<Collection[]>("/api/collections");
  const featured = await pickFeatured(collections, (slug) =>
    serverFetch<ProductPage>(`/api/products?collection=${encodeURIComponent(slug)}&pageSize=6`));
  if (!featured) {
    const newest = await serverFetch<ProductPage>("/api/products?sort=newest&pageSize=6");
    return <Section title="shop all" action={seeAll("/shop")}><ProductGrid products={newest.items} /></Section>;
  }
  return (
    <Section title={featured.collection.name} action={seeAll(`/collections/${featured.collection.slug}`)}>
      <CollectionChips collection={featured.collection} className="-mt-4 mb-6" />
      <ProductGrid products={featured.page.items} />
    </Section>
  );
}
