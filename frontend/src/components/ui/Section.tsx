import type { ReactNode } from "react";

export function Section({ title, kicker, action, children, className = "" }: { title?: string; kicker?: string; action?: ReactNode; children: ReactNode; className?: string }) {
  return (
    <section className={`mx-auto max-w-7xl px-4 sm:px-6 ${className}`}>
      {(title || action) && (
        <div className="mb-8 flex items-end justify-between gap-4">
          <div>
            {kicker && <p className="mb-1 text-xs lowercase tracking-wide text-pink-deep">{kicker}</p>}
            {title && <h2 className="text-3xl lowercase sm:text-4xl">{title}</h2>}
          </div>
          {action}
        </div>
      )}
      {children}
    </section>
  );
}
