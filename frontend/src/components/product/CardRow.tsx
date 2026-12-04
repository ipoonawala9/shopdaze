import type { ProductCardData } from "@/lib/types";
import { ProductCard } from "./ProductCard";

/**
 * A titled row of product cards: two columns on phones, four from large screens. A grid rather than a sideways
 * scroller, because each card already swipes through its own photos.
 */
export function CardRow({ title, products, className = "" }: { title: string; products: ProductCardData[]; className?: string }) {
  if (!products.length) return null;
  const id = `row-${title.replaceAll(" ", "-")}`;
  return (
    <section aria-labelledby={id} className={className}>
      <h2 id={id} className="mb-6 text-2xl lowercase sm:text-3xl">{title}</h2>
      <ul className="grid grid-cols-2 gap-x-3 gap-y-8 sm:gap-x-5 lg:grid-cols-4">
        {products.map((p) => (
          <li key={p.slug}><ProductCard product={p} /></li>
        ))}
      </ul>
    </section>
  );
}
