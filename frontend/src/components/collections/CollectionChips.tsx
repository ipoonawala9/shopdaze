import type { Collection } from "@/lib/types";

/** "coming soon", or "new" and "25% off" for a live collection. */
export function CollectionChips({ collection, className = "" }: { collection: Collection; className?: string }) {
  const chips = collection.state === "COMING_SOON"
    ? ["coming soon"]
    : [collection.isNew && "new", collection.discountPercent && `${collection.discountPercent}% off`].filter((c): c is string => Boolean(c));
  if (!chips.length) return null;
  return (
    <p className={`flex flex-wrap gap-2 text-xs lowercase ${className}`}>
      {chips.map((c) => (
        <span key={c} className={`rounded-full px-3 py-1 ${c === "coming soon" ? "bg-cream text-ink ring-1 ring-line" : "bg-pink-deep text-cream"}`}>{c}</span>
      ))}
    </p>
  );
}
