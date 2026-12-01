import type { ButtonHTMLAttributes, InputHTMLAttributes, ReactNode } from "react";

/**
 * The console's small kit: the storefront's cream and ink, hairline ink/10 rules, squarer corners than the shop's pills,
 * and pink-deep kept for the one primary action on a screen.
 */

type Variant = "primary" | "secondary" | "quiet";

const buttonStyles: Record<Variant, string> = {
  primary: "bg-pink-deep text-cream hover:bg-ink disabled:bg-ink/25 disabled:text-cream",
  secondary: "border border-ink/20 bg-white text-ink hover:border-ink disabled:opacity-40",
  quiet: "text-ink underline-offset-4 hover:underline disabled:opacity-40",
};

export function adminButton(variant: Variant = "primary", className = "") {
  const shape = variant === "quiet" ? "px-1 py-1" : "px-4 py-2.5";
  return `inline-flex min-h-10 items-center justify-center gap-2 rounded-lg text-sm font-medium lowercase transition-colors duration-150 disabled:cursor-not-allowed ${shape} ${buttonStyles[variant]} ${className}`;
}

export function AdminButton({ variant = "primary", className = "", ...props }: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: Variant }) {
  return <button type="button" className={adminButton(variant, className)} {...props} />;
}

const control = "w-full rounded-lg border border-ink/15 bg-white px-3 py-2.5 text-sm outline-none transition-colors focus:border-ink aria-[invalid=true]:border-pink-deep";

export function AdminField({ label, id, error, hint, className = "", ...props }: { label: string; id: string; error?: string; hint?: ReactNode } & InputHTMLAttributes<HTMLInputElement>) {
  const describedBy = error ? `${id}-error` : hint ? `${id}-hint` : undefined;
  return (
    <div className={className}>
      <label htmlFor={id} className="mb-1.5 block text-sm lowercase text-ink/80">{label}</label>
      <input id={id} aria-invalid={error ? true : undefined} aria-describedby={describedBy} className={control} {...props} />
      {error ? <p id={`${id}-error`} className="mt-1.5 text-xs text-pink-deep">{error}</p>
        : hint ? <p id={`${id}-hint`} className="mt-1.5 text-xs text-muted">{hint}</p> : null}
    </div>
  );
}

export function FormAlert({ message, children }: { message: string | null; children?: ReactNode }) {
  if (!message) return null;
  return (
    <div role="alert" className="rounded-lg border border-pink-deep/30 bg-blush/60 px-3 py-2.5 text-sm text-pink-deep">
      {message}
      {children}
    </div>
  );
}

/** Fredoka is for page titles only; everything else is DM Sans. */
export function PageTitle({ children, meta, actions }: { children: ReactNode; meta?: ReactNode; actions?: ReactNode }) {
  return (
    <div className="flex flex-wrap items-end justify-between gap-3 border-b border-ink/10 pb-4">
      <div>
        <h1 className="font-display text-3xl lowercase leading-tight">{children}</h1>
        {meta && <p className="mt-1 text-sm text-muted">{meta}</p>}
      </div>
      {actions && <div className="flex flex-wrap gap-2">{actions}</div>}
    </div>
  );
}
