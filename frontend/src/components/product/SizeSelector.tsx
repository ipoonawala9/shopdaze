"use client";

import type { Size } from "@/lib/types";

export function SizeSelector({ sizes, value, onChange }: { sizes: { size: Size | string; inStock: boolean }[]; value: string | null; onChange: (size: string) => void }) {
  return (
    <div role="radiogroup" aria-label="size" className="flex flex-wrap gap-2">
      {sizes.map(({ size, inStock }) => {
        const selected = value === size;
        return (
          <button
            key={size}
            type="button"
            role="radio"
            aria-checked={selected}
            aria-disabled={!inStock}
            aria-label={inStock ? size : `${size}, sold out`}
            onClick={() => inStock && onChange(size)}
            className={`h-11 min-w-14 rounded-full border px-4 text-sm transition-colors ${
              !inStock
                ? "cursor-not-allowed border-line text-muted/60 line-through"
                : selected
                  ? "border-ink bg-ink text-cream"
                  : "border-line bg-white hover:border-ink"
            }`}
          >
            {size}
          </button>
        );
      })}
    </div>
  );
}
