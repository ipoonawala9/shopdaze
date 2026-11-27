import type { InputHTMLAttributes, ReactNode, SelectHTMLAttributes } from "react";

const control = "w-full rounded-2xl border bg-white px-4 py-3 text-sm outline-none transition-colors focus:border-ink aria-[invalid=true]:border-pink-deep";

type Common = { label: string; id: string; error?: string; hint?: ReactNode };

export function Field({ label, id, error, hint, ...props }: Common & InputHTMLAttributes<HTMLInputElement>) {
  return (
    <div>
      <label htmlFor={id} className="mb-1.5 block text-sm lowercase">{label}</label>
      <input id={id} aria-invalid={error ? true : undefined} aria-describedby={error ? `${id}-error` : hint ? `${id}-hint` : undefined}
        className={`${control} border-line`} {...props} />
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
