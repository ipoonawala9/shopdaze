"use client";

import { useState } from "react";
import { type Address, AddressForm } from "@/components/account/AddressForm";

export function AddressStep({ addresses, selected, onSelect, onAdded }: {
  addresses: Address[]; selected: string | null; onSelect(id: string): void; onAdded(a: Address): void;
}) {
  const [adding, setAdding] = useState(addresses.length === 0);
  if (adding) {
    return (
      <div>
        <AddressForm onSaved={(a) => { setAdding(false); onAdded(a); }} onCancel={addresses.length ? () => setAdding(false) : undefined} />
        <p className="mt-2 text-xs text-muted">we&apos;ll save it to your address book so next time is quicker.</p>
      </div>
    );
  }
  return (
    <fieldset>
      <legend className="sr-only">delivery address</legend>
      <div className="grid gap-3 sm:grid-cols-2">
        {addresses.map((a) => (
          <label key={a.id} className={`cursor-pointer rounded-2xl border p-4 text-sm transition-colors ${selected === a.id ? "border-ink bg-white" : "border-line bg-white/60 hover:border-ink"}`}>
            <input type="radio" name="address" value={a.id} checked={selected === a.id} onChange={() => onSelect(a.id)} className="sr-only" />
            <span className="font-medium">{a.name}</span>
            <span className="mt-1 block text-muted">{a.line1}{a.line2 ? `, ${a.line2}` : ""}<br />{a.city}, {a.state} {a.pincode}<br />{a.phone}</span>
          </label>
        ))}
      </div>
      <button type="button" onClick={() => setAdding(true)} className="mt-3 text-sm lowercase underline underline-offset-4 hover:text-pink-deep">
        use a new address
      </button>
    </fieldset>
  );
}
