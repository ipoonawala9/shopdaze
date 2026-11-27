"use client";

import { usePathname, useRouter } from "next/navigation";
import { useState, useTransition } from "react";
import { Drawer } from "@/components/ui/Drawer";
import { type ProductFilters, SORT_LABELS, SORTS, type Sort, toSearchParams } from "@/lib/filters";
import type { Facets } from "@/lib/types";

const SWATCH: Record<string, string> = {
  green: "#9cc59a", white: "#ffffff", red: "#d6455a", yellow: "#f3d36b", peach: "#f4b393", pink: "#e58bb0",
  multi: "conic-gradient(#f4b393, #e58bb0, #f3d36b, #9cc59a, #f4b393)",
};

const PRICE_BANDS = [
  { label: "under ₹1,000", max: 99900 },
  { label: "₹1,000 – ₹1,200", min: 100000, max: 120000 },
  { label: "over ₹1,200", min: 120000 },
] as const;

export function FilterBar({ facets, filters, total }: { facets: Facets; filters: ProductFilters; total: number }) {
  const router = useRouter();
  const pathname = usePathname();
  const [pending, startTransition] = useTransition();
  const [open, setOpen] = useState(false);

  const apply = (next: ProductFilters) => {
    const qs = toSearchParams({ ...next, page: undefined }).toString();
    startTransition(() => router.replace(qs ? `${pathname}?${qs}` : pathname, { scroll: false }));
  };
  const toggle = (key: "sizes" | "colours", value: string) => {
    const current = filters[key] ?? [];
    apply({ ...filters, [key]: current.includes(value) ? current.filter((v) => v !== value) : [...current, value] });
  };
  const activeCount = (filters.sizes?.length ?? 0) + (filters.colours?.length ?? 0) + (filters.minPrice !== undefined || filters.maxPrice !== undefined ? 1 : 0) + (filters.onSale ? 1 : 0);

  const controls = (
    <div className="space-y-7">
      <fieldset>
        <legend className="mb-3 text-sm lowercase">size</legend>
        <div className="flex flex-wrap gap-2">
          {facets.sizes.map((s) => {
            const on = filters.sizes?.includes(s) ?? false;
            return (
              <button key={s} type="button" aria-pressed={on} onClick={() => toggle("sizes", s)}
                className={`h-10 min-w-12 rounded-full border px-3 text-sm ${on ? "border-ink bg-ink text-cream" : "border-line bg-white hover:border-ink"}`}>
                {s}
              </button>
            );
          })}
        </div>
      </fieldset>
      <fieldset>
        <legend className="mb-3 text-sm lowercase">colour</legend>
        <div className="flex flex-wrap gap-2">
          {facets.colours.map((c) => {
            const on = filters.colours?.includes(c) ?? false;
            return (
              <button key={c} type="button" aria-pressed={on} onClick={() => toggle("colours", c)}
                className={`flex items-center gap-2 rounded-full border py-1.5 pl-1.5 pr-3 text-sm lowercase ${on ? "border-ink" : "border-line bg-white hover:border-ink"}`}>
                <span className="h-6 w-6 rounded-full border border-line" style={{ background: SWATCH[c] ?? "#ddd" }} />
                {c}
              </button>
            );
          })}
        </div>
      </fieldset>
      <fieldset>
        <legend className="mb-3 text-sm lowercase">price</legend>
        <div className="flex flex-wrap gap-2">
          {PRICE_BANDS.map((b) => {
            const min = "min" in b ? b.min : undefined;
            const max = "max" in b ? b.max : undefined;
            const on = filters.minPrice === min && filters.maxPrice === max;
            return (
              <button key={b.label} type="button" aria-pressed={on}
                onClick={() => apply({ ...filters, minPrice: on ? undefined : min, maxPrice: on ? undefined : max })}
                className={`rounded-full border px-4 py-2 text-sm ${on ? "border-ink bg-ink text-cream" : "border-line bg-white hover:border-ink"}`}>
                {b.label}
              </button>
            );
          })}
        </div>
      </fieldset>
      <label className="flex cursor-pointer items-center gap-3 text-sm lowercase">
        <input type="checkbox" checked={filters.onSale ?? false} onChange={(e) => apply({ ...filters, onSale: e.target.checked || undefined })} className="h-5 w-5 accent-[var(--color-pink-deep)]" />
        on sale only
      </label>
      {activeCount > 0 && (
        <button type="button" onClick={() => apply({ sort: filters.sort })} className="text-sm lowercase underline underline-offset-4">clear filters</button>
      )}
    </div>
  );

  return (
    <div className="mb-8 flex flex-wrap items-center justify-between gap-3 border-y border-line py-3">
      <button type="button" onClick={() => setOpen(true)} className="rounded-full border border-ink px-5 py-2 text-sm lowercase hover:bg-ink hover:text-cream">
        filter{activeCount > 0 ? ` (${activeCount})` : ""}
      </button>
      <p className={`text-sm text-muted transition-opacity ${pending ? "opacity-50" : ""}`} aria-live="polite">
        {total} {total === 1 ? "piece" : "pieces"}
      </p>
      <label className="flex items-center gap-2 text-sm lowercase">
        <span className="hidden sm:inline">sort by</span>
        <select value={filters.sort ?? "featured"} onChange={(e) => apply({ ...filters, sort: e.target.value === "featured" ? undefined : (e.target.value as Sort) })}
          className="rounded-full border border-line bg-white px-4 py-2 lowercase">
          {SORTS.map((s) => <option key={s} value={s}>{SORT_LABELS[s]}</option>)}
        </select>
      </label>
      <Drawer open={open} onClose={() => setOpen(false)} title="filter" side="left"
        footer={<button type="button" onClick={() => setOpen(false)} className="w-full rounded-full bg-ink py-3 text-sm lowercase text-cream">show {total} {total === 1 ? "piece" : "pieces"}</button>}>
        {controls}
      </Drawer>
    </div>
  );
}
