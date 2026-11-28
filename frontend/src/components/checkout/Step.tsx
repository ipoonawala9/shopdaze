import type { ReactNode } from "react";

/** A numbered checkout section. The numbers are the real order of the steps. */
export function Step({ n, title, children, aside }: { n: number; title: string; children: ReactNode; aside?: ReactNode }) {
  return (
    <section aria-labelledby={`step-${n}`} className="border-b border-line pb-8">
      <div className="mb-5 flex items-baseline justify-between gap-4">
        <h2 id={`step-${n}`} className="flex items-baseline gap-3 text-2xl lowercase">
          <span className="font-sans text-sm font-medium text-pink-deep">{n}</span>
          {title}
        </h2>
        {aside}
      </div>
      {children}
    </section>
  );
}
