"use client";

import { type FormEvent, useState } from "react";
import { Field, FormError, SelectField } from "@/components/ui/Field";
import { ApiError, apiFetch } from "@/lib/api";
import { INDIAN_STATES } from "@/lib/states";

export type Address = { id: string; name: string; phone: string; line1: string; line2: string | null; city: string; state: string; pincode: string; isDefault: boolean };
type Draft = Omit<Address, "id" | "line2"> & { line2: string };

const empty: Draft = { name: "", phone: "", line1: "", line2: "", city: "", state: "", pincode: "", isDefault: false };

function validate(d: Draft): Record<string, string> {
  const e: Record<string, string> = {};
  if (!d.name.trim()) e.name = "enter the recipient's name";
  if (!/^(\+?91[\s-]?|0)?[6-9]\d{4}[\s-]?\d{5}$/.test(d.phone.trim())) e.phone = "enter a valid 10-digit mobile number";
  if (!d.line1.trim()) e.line1 = "enter the house and street";
  if (!d.city.trim()) e.city = "enter the city";
  if (!d.state) e.state = "choose a state";
  if (!/^[1-9]\d{5}$/.test(d.pincode.trim())) e.pincode = "enter a valid 6-digit pincode";
  return e;
}

export function AddressForm({ initial, onSaved, onCancel }: { initial?: Address; onSaved: (a: Address) => void; onCancel?: () => void }) {
  const [d, setD] = useState<Draft>(initial ? { ...initial, line2: initial.line2 ?? "" } : empty);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const set = (k: keyof Draft) => (e: { target: { value: string } }) => setD((x) => ({ ...x, [k]: e.target.value }));

  async function submit(e: FormEvent) {
    e.preventDefault();
    const found = validate(d);
    setErrors(found);
    setFormError(null);
    if (Object.keys(found).length) return;
    setBusy(true);
    try {
      const body = { ...d, line2: d.line2.trim() || null, pincode: d.pincode.trim() };
      const saved = initial
        ? await apiFetch<Address>(`/api/account/addresses/${initial.id}`, { method: "PUT", json: body })
        : await apiFetch<Address>("/api/account/addresses", { json: body });
      onSaved(saved);
    } catch (err) {
      if (err instanceof ApiError && err.errors) setErrors(err.errors);
      else setFormError(err instanceof ApiError ? err.detail : "couldn't save — try again");
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={submit} noValidate className="space-y-4">
      <FormError message={formError} />
      <div className="grid gap-4 sm:grid-cols-2">
        <Field id="addr-name" label="full name" autoComplete="name" maxLength={80} value={d.name} onChange={set("name")} error={errors.name} />
        <Field id="addr-phone" label="mobile number" lead="+91" type="tel" inputMode="tel" autoComplete="tel-national" maxLength={16} value={d.phone} onChange={set("phone")} error={errors.phone} />
      </div>
      <Field id="addr-line1" label="address line 1" autoComplete="address-line1" maxLength={120} value={d.line1} onChange={set("line1")} error={errors.line1} />
      <Field id="addr-line2" label="address line 2 (optional)" autoComplete="address-line2" maxLength={120} value={d.line2} onChange={set("line2")} error={errors.line2} />
      <div className="grid gap-4 sm:grid-cols-3">
        <Field id="addr-city" label="city" autoComplete="address-level2" maxLength={60} value={d.city} onChange={set("city")} error={errors.city} />
        <SelectField id="addr-state" label="state" autoComplete="address-level1" value={d.state} onChange={set("state")} error={errors.state}>
          <option value="">choose…</option>
          {INDIAN_STATES.map((s) => <option key={s} value={s}>{s}</option>)}
        </SelectField>
        <Field id="addr-pincode" label="pincode" inputMode="numeric" autoComplete="postal-code" maxLength={6} value={d.pincode} onChange={set("pincode")} error={errors.pincode} />
      </div>
      <label className="flex items-center gap-3 text-sm lowercase">
        <input type="checkbox" checked={d.isDefault} onChange={(e) => setD((x) => ({ ...x, isDefault: e.target.checked }))} className="h-5 w-5 accent-[var(--color-pink-deep)]" />
        use as my default address
      </label>
      <div className="flex gap-3">
        <button type="submit" disabled={busy} className="rounded-full bg-ink px-6 py-3 text-sm lowercase text-cream hover:bg-pink-deep disabled:opacity-60">save address</button>
        {onCancel && <button type="button" onClick={onCancel} className="rounded-full px-6 py-3 text-sm lowercase underline underline-offset-4">cancel</button>}
      </div>
    </form>
  );
}
