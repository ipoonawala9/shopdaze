import { Reveal } from "@/components/ui/Reveal";
import type { ProductCardData } from "@/lib/types";
import { ProductCard } from "./ProductCard";

export function ProductGrid({ products, priorityCount = 2 }: { products: ProductCardData[]; priorityCount?: number }) {
  return (
    <ul className="grid grid-cols-2 gap-x-3 gap-y-8 sm:gap-x-5 lg:grid-cols-3 lg:gap-y-12">
      {products.map((p, i) => (
        <li key={p.slug}>
          <Reveal delay={Math.min(i % 3, 2) * 0.08}>
            <ProductCard product={p} priority={i < priorityCount} />
          </Reveal>
        </li>
      ))}
    </ul>
  );
}
