"use client";

import { type FormEvent, useState } from "react";
import { FormError } from "@/components/ui/Field";
import { ApiError, apiFetch } from "@/lib/api";
import { addressBody, AddressFields, EMPTY_ADDRESS, type AddressDraft, validateAddress } from "./AddressFields";

export type Address = { id: string; name: string; phone: string; line1: string; line2: string | null; city: string; state: string; pincode: string; isDefault: boolean };
export function AddressForm({ initial, onSaved, onCancel }: { initial?: Address; onSaved: (a: Address) => void; onCancel?: () => void }) {
  const [d, setD] = useState<AddressDraft>(initial ? { name: initial.name, phone: initial.phone, line1: initial.line1, line2: initial.line2 ?? "", city: initial.city, state: initial.state, pincode: initial.pincode, isDefault: initial.isDefault } : EMPTY_ADDRESS);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    const found = validateAddress(d);
    setErrors(found);
    setFormError(null);
    if (Object.keys(found).length) return;
    setBusy(true);
    try {
      const body = addressBody(d);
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
      <AddressFields draft={d} errors={errors} onChange={setD} />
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
