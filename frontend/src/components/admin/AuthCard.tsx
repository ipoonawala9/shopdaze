import type { ReactNode } from "react";

/**
 * The sign-in screens: a plain card with a "staff only" hang tag clipped to its top edge, cut like the shop's paper
 * gift tags but in ink. It's the one flourish in the console.
 */
export function AuthCard({ title, subtitle, children }: { title: string; subtitle?: ReactNode; children: ReactNode }) {
  return (
    <main id="main" className="flex min-h-dvh flex-col items-center px-4 pb-16 pt-16 sm:pt-24">
      <p className="text-xs lowercase tracking-[0.18em] text-muted">dazé · back room</p>
      <div className="relative mt-10 w-full max-w-md">
        <div aria-hidden="true"
          className="absolute -top-5 left-6 flex h-10 items-center gap-2 bg-ink pl-3 pr-5 text-[11px] font-medium uppercase tracking-[0.22em] text-cream [clip-path:polygon(0_0,calc(100%-12px)_0,100%_50%,calc(100%-12px)_100%,0_100%)] -rotate-[4deg] shadow-[0_10px_20px_-10px_rgba(31,26,28,0.6)]">
          <span className="h-2.5 w-2.5 rounded-full border border-cream/60 bg-cream/15" />
          staff only
        </div>
        <section className="rounded-2xl border border-ink/10 bg-white/80 px-5 pb-6 pt-9 shadow-[0_1px_0_rgba(31,26,28,0.04)] sm:px-8 sm:pb-8">
          <h1 className="font-display text-3xl lowercase leading-tight">{title}</h1>
          {subtitle && <p className="mt-1.5 text-sm text-muted">{subtitle}</p>}
          <div className="mt-6">{children}</div>
        </section>
      </div>
    </main>
  );
}
