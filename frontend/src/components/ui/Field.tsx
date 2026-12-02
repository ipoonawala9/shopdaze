import type { InputHTMLAttributes, ReactNode, SelectHTMLAttributes } from "react";

const control = "w-full rounded-2xl border bg-white px-4 py-3 text-sm outline-none transition-colors focus:border-ink aria-[invalid=true]:border-pink-deep";

type Common = { label: string; id: string; error?: string; hint?: ReactNode };
type Lead = {
  /** Fixed text shown before the value, e.g. "+91". */
  lead?: string;
};

export function Field({ label, id, error, hint, lead, ...props }: Common & Lead & InputHTMLAttributes<HTMLInputElement>) {
  return (
    <div>
      <label htmlFor={id} className="mb-1.5 block text-sm lowercase">{label}</label>
      <div className="relative">
        {lead && <span aria-hidden="true" className="pointer-events-none absolute inset-y-0 left-4 grid place-items-center text-sm text-muted">{lead}</span>}
        <input id={id} aria-invalid={error ? true : undefined} aria-describedby={error ? `${id}-error` : hint ? `${id}-hint` : undefined}
          className={`${control} border-line ${lead ? "pl-14" : ""}`} {...props} />
      </div>
      {error ? <p id={`${id}-error`} className="mt-1.5 text-xs text-pink-deep">{error}</p>
        : hint ? <p id={`${id}-hint`} className="mt-1.5 text-xs text-muted">{hint}</p> : null}
    </div>
  );
}

export function SelectField({ label, id, error, children, ...props }: Common & SelectHTMLAttributes<HTMLSelectElement>) {
  return (
    <div>
      <label htmlFor={id} className="mb-1.5 block text-sm lowercase">{label}</label>
      <select id={id} aria-invalid={error ? true : undefined} aria-describedby={error ? `${id}-error` : undefined} className={`${control} border-line`} {...props}>
        {children}
      </select>
      {error && <p id={`${id}-error`} className="mt-1.5 text-xs text-pink-deep">{error}</p>}
    </div>
  );
}

export function FormError({ message }: { message: string | null }) {
  if (!message) return null;
  return <p role="alert" className="rounded-2xl bg-blush px-4 py-3 text-sm text-pink-deep">{message}</p>;
}
