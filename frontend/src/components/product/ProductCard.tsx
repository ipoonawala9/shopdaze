import Image from "next/image";
import Link from "next/link";
import type { ProductCardData } from "@/lib/types";
import { PriceTag } from "./PriceTag";

export function ProductCard({ product, priority = false }: { product: ProductCardData; priority?: boolean }) {
  const { slug, name, colourLabel, image, hoverImage, soldOut } = product;
  return (
    <Link href={`/products/${slug}`} className="group block">
      <div className="relative aspect-[3/4] overflow-hidden rounded-2xl bg-blush">
        {image && (
          <Image
            src={image}
            alt={`${name} in ${colourLabel}`}
            fill
            priority={priority}
            sizes="(min-width:1024px) 30vw, 50vw"
            className={`object-cover transition-[opacity,transform] duration-700 ease-[var(--ease-soft)] group-hover:scale-[1.03] ${hoverImage ? "pointer-fine:group-hover:opacity-0" : ""}`}
          />
        )}
        {hoverImage && (
          <Image
            src={hoverImage}
            alt=""
            fill
            sizes="(min-width:1024px) 30vw, 50vw"
            className="hidden object-cover opacity-0 transition-opacity duration-700 ease-[var(--ease-soft)] pointer-fine:block pointer-fine:group-hover:opacity-100"
          />
        )}
        {soldOut && (
          <span className="absolute left-3 top-3 rounded-full bg-cream/90 px-3 py-1 text-xs lowercase text-ink">sold out</span>
        )}
      </div>
      <div className="mt-3 space-y-1 px-0.5">
        <h3 className="font-sans text-sm font-medium lowercase tracking-normal">{name}</h3>
        <PriceTag mrp={product.mrp} salePrice={product.salePrice} discountPercent={product.discountPercent} />
      </div>
    </Link>
  );
}
