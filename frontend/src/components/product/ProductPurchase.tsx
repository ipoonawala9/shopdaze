"use client";

import { useState } from "react";
import type { ProductDetail } from "@/lib/types";
import { SizeChartButton } from "./SizeChartModal";
import { SizeSelector } from "./SizeSelector";

export function ProductPurchase({ product }: { product: ProductDetail }) {
  const [size, setSize] = useState<string | null>(null);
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
        className="w-full rounded-full bg-ink py-4 text-sm lowercase tracking-wide text-cream transition-colors hover:bg-pink-deep disabled:cursor-not-allowed disabled:bg-muted/40"
      >
        {product.soldOut ? "sold out" : size ? "add to bag" : "choose a size"}
      </button>
    </div>
  );
}
