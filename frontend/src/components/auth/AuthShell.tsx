import type { ReactNode } from "react";

export function AuthShell({ title, subtitle, children }: { title: string; subtitle?: string; children: ReactNode }) {
  return (
    <div className="mx-auto max-w-md px-4 pt-14 sm:px-6">
      <h1 className="text-center text-4xl lowercase">{title}</h1>
      {subtitle && <p className="mt-2 text-center text-sm text-muted">{subtitle}</p>}
      <div className="mt-8 rounded-3xl border border-line bg-white/70 p-6 sm:p-8">{children}</div>
    </div>
  );
}
