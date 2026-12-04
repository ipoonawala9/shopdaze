"use client";

import { useState } from "react";
import { useBagDrawer, useCart } from "@/lib/cart-store";
import { track } from "@/lib/events";
import type { ProductDetail, Size } from "@/lib/types";
import { DeliveryCheck } from "./DeliveryCheck";
import { SizeChartButton } from "./SizeChartModal";
import { SizeSelector } from "./SizeSelector";

export function ProductPurchase({ product }: { product: ProductDetail }) {
  const [size, setSize] = useState<string | null>(null);
  const add = useCart((s) => s.add);
  const openBag = useBagDrawer((s) => s.setOpen);

  function addToBag() {
    if (!size) return;
    add({ slug: product.slug, name: product.name, size: size as Size, salePrice: product.salePrice, mrp: product.mrp, image: product.image });
    openBag(true);
    track("ADD_TO_CART", product.slug);
  }
  return (
    <div className="space-y-5">
      <div className="flex items-center justify-between">
        <p className="text-sm lowercase">size{size ? `: ${size}` : ""}</p>
        <SizeChartButton />
      </div>
      <SizeSelector sizes={product.sizes} value={size} onChange={setSize} />
      <button
        type="button"
        disabled={!size || product.soldOut}
        onClick={addToBag}
        className="w-full rounded-full bg-ink py-4 text-sm lowercase tracking-wide text-cream transition-colors hover:bg-pink-deep disabled:cursor-not-allowed disabled:bg-muted/40"
      >
        {product.soldOut ? "sold out" : size ? "add to bag" : "choose a size"}
      </button>
      <DeliveryCheck slug={product.slug} />
    </div>
  );
}
