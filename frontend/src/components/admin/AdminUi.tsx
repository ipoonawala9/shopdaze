import type { ButtonHTMLAttributes, InputHTMLAttributes, ReactNode, TextareaHTMLAttributes } from "react";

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

/** A text control without a width, for when the caller sets one (`w-full` would override it). */
export const adminControlBase = "rounded-lg border border-ink/15 bg-white px-3 py-2.5 text-sm outline-none transition-colors focus:border-ink aria-[invalid=true]:border-pink-deep";
export const adminControl = `w-full ${adminControlBase}`;

export function AdminField({ label, id, error, hint, className = "", ...props }: { label: string; id: string; error?: string; hint?: ReactNode } & InputHTMLAttributes<HTMLInputElement>) {
  const describedBy = error ? `${id}-error` : hint ? `${id}-hint` : undefined;
  return (
    <div className={className}>
      <label htmlFor={id} className="mb-1.5 block text-sm lowercase text-ink/80">{label}</label>
      <input id={id} aria-invalid={error ? true : undefined} aria-describedby={describedBy} className={adminControl} {...props} />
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

export function AdminTextarea({ label, id, error, hint, className = "", ...props }: { label: string; id: string; error?: string; hint?: ReactNode } & TextareaHTMLAttributes<HTMLTextAreaElement>) {
  const describedBy = error ? `${id}-error` : hint ? `${id}-hint` : undefined;
  return (
    <div className={className}>
      <label htmlFor={id} className="mb-1.5 block text-sm lowercase text-ink/80">{label}</label>
      <textarea id={id} aria-invalid={error ? true : undefined} aria-describedby={describedBy} className={`${adminControl} min-h-24 leading-relaxed`} {...props} />
      {error ? <p id={`${id}-error`} className="mt-1.5 text-xs text-pink-deep">{error}</p>
        : hint ? <p id={`${id}-hint`} className="mt-1.5 text-xs text-muted">{hint}</p> : null}
    </div>
  );
}

/** A titled white card: one area of a screen (an order's payment, a product's stock). */
export function Panel({ title, aside, children, className = "", id }: { title: string; aside?: ReactNode; children: ReactNode; className?: string; id?: string }) {
  return (
    <section aria-labelledby={id ? `${id}-title` : undefined} className={`rounded-xl border border-ink/10 bg-white/70 p-4 sm:p-5 ${className}`}>
      <div className="mb-4 flex flex-wrap items-baseline justify-between gap-2">
        <h2 id={id ? `${id}-title` : undefined} className="text-xs font-semibold uppercase tracking-[0.16em] text-ink/60">{title}</h2>
        {aside}
      </div>
      {children}
    </section>
  );
}

/** Someone else saved first (a 409): the only way on is to load the latest, which drops the edits here. */
export function StaleNotice({ what, onReload }: { what: string; onReload: () => void }) {
  return (
    <div role="alert" className="flex flex-wrap items-center justify-between gap-3 text-sm text-pink-deep">
      <span>{what}. reloading shows the latest and drops your edits here.</span>
      <AdminButton variant="secondary" onClick={onReload}>reload</AdminButton>
    </div>
  );
}

/** Quiet inline confirmation that something saved. */
export function Saved({ children = "saved" }: { children?: ReactNode }) {
  return <span role="status" className="text-xs lowercase text-[#355a30]">{children}</span>;
}
