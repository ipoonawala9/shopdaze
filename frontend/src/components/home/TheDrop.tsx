import Link from "next/link";
import { connection } from "next/server";
import { ProductGrid } from "@/components/product/ProductGrid";
import { Section } from "@/components/ui/Section";
import { serverFetch } from "@/lib/server-api";
import type { ProductPage } from "@/lib/types";

export async function TheDrop() {
  await connection();
  const page = await serverFetch<ProductPage>("/api/products?collection=whats-on-the-menu&pageSize=6");
  return (
    <Section
      kicker="the drop · 25% off"
      title="what's on the menu?"
      action={<Link href="/collections/whats-on-the-menu" className="shrink-0 text-sm lowercase underline underline-offset-4 hover:text-pink-deep">see it all</Link>}
    >
      <ProductGrid products={page.items} />
    </Section>
  );
}
