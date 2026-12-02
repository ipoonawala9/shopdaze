"use client";

import { useState } from "react";
import { DIAL_CODES } from "@/lib/dial-codes";
import { joinPhone, splitPhone } from "@/lib/phone";

const control = "rounded-2xl border border-line bg-white py-3 text-sm outline-none transition-colors focus:border-ink aria-[invalid=true]:border-pink-deep";

type Props = { id: string; label: string; value: string; onChange: (e164: string) => void; error?: string; required?: boolean };

/** A mobile number with its country code. Gives back the full number ("+919284830809"), or "" when empty. */
export function PhoneField({ id, label, value, onChange, error, required }: Props) {
  // Typed text is kept as typed: "+1" then "246…" must not turn into Barbados halfway through.
  const [parts, setParts] = useState(() => splitPhone(value));

  const update = (iso: string, national: string) => {
    const pasted = national.trim();
    const next = /^(\+|00)/.test(pasted) && pasted.replace(/\D/g, "").length >= 8 ? splitPhone(pasted) : { iso, national };
    setParts(next);
    onChange(joinPhone(next.iso, next.national) ?? "");
  };

  return (
    <div>
      <label htmlFor={id} className="mb-1.5 block text-sm lowercase">{label}</label>
      <div className="flex gap-2">
        <select aria-label="country code" autoComplete="tel-country-code" value={parts.iso} onChange={(e) => update(e.target.value, parts.national)}
          className={`${control} w-32 shrink-0 px-3`}>
          {DIAL_CODES.map((d) => <option key={d.iso} value={d.iso}>{`+${d.dial} · ${d.name}`}</option>)}
        </select>
        <input id={id} type="tel" inputMode="tel" autoComplete="tel-national" maxLength={24} required={required} value={parts.national}
          aria-invalid={error ? true : undefined} aria-describedby={error ? `${id}-error` : undefined}
          onChange={(e) => update(parts.iso, e.target.value)} className={`${control} w-full min-w-0 px-4`} />
      </div>
      {error && <p id={`${id}-error`} className="mt-1.5 text-xs text-pink-deep">{error}</p>}
    </div>
  );
}
