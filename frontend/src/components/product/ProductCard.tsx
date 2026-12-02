import Link from "next/link";
import type { ProductCardData } from "@/lib/types";
import { CardPhotos } from "./CardPhotos";
import { PriceTag } from "./PriceTag";

export function ProductCard({ product, priority = false }: { product: ProductCardData; priority?: boolean }) {
  const { slug, name, colourLabel, photos, soldOut } = product;
  const href = `/products/${slug}`;
  return (
    <div>
      <CardPhotos href={href} name={name} photos={photos} alt={`${name} in ${colourLabel}`} soldOut={soldOut} priority={priority} />
      <Link href={href} className="mt-3 block space-y-1 px-0.5">
        <h3 className="font-sans text-sm font-medium lowercase tracking-normal">{name}</h3>
        <PriceTag mrp={product.mrp} salePrice={product.salePrice} discountPercent={product.discountPercent} />
      </Link>
    </div>
  );
}
