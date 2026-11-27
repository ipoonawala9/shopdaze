import { formatPaise } from "@/lib/format";

export function PriceTag({ mrp, salePrice, discountPercent, large = false }: { mrp: number; salePrice: number; discountPercent: number; large?: boolean }) {
  const onSale = discountPercent > 0 && salePrice < mrp;
  return (
    <p className={`flex flex-wrap items-baseline gap-x-2 gap-y-1 ${large ? "text-xl" : "text-sm"}`}>
      <span className="font-medium text-ink">{formatPaise(salePrice)}</span>
      {onSale && (
        <>
          <s className="text-muted decoration-1"><span className="sr-only">was </span>{formatPaise(mrp)}</s>
          <span className={`rounded-full bg-blush px-2 py-0.5 font-medium text-pink-deep ${large ? "text-sm" : "text-[11px]"}`}>
            {discountPercent}% off
          </span>
        </>
      )}
    </p>
  );
}
