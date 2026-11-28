import type { ReactNode } from "react";

/**
 * The brand's paper gift tag ("packed for …"). Static by default; the home hero passes an animated
 * name, checkout shows a live preview, and the order page shows the shopper's own name.
 */
export function PaperTag({ name, nameSlot, className = "", tilt = true }: { name?: string; nameSlot?: ReactNode; className?: string; tilt?: boolean }) {
  return (
    <div className={`relative w-52 rounded-[10px] bg-cream px-5 pb-5 pt-7 shadow-[0_18px_40px_-12px_rgba(31,26,28,0.45)] [clip-path:polygon(18%_0,82%_0,100%_14%,100%_100%,0_100%,0_14%)] ${tilt ? "-rotate-[8deg]" : ""} ${className}`}>
      <span aria-hidden="true" className="absolute left-1/2 top-2.5 h-3 w-3 -translate-x-1/2 rounded-full border-2 border-pink/70 bg-blush" />
      <p className="text-[10px] uppercase tracking-[0.2em] text-muted">packed for</p>
      <div className="relative h-14">
        {nameSlot ?? (
          <p data-testid="tag-name" className="absolute inset-0 truncate font-script text-5xl leading-[1.3] text-pink-deep">
            {name}
          </p>
        )}
      </div>
      <p className="mt-1 border-t border-dashed border-line pt-2 text-[10px] lowercase text-muted">with love, dazé</p>
    </div>
  );
}
