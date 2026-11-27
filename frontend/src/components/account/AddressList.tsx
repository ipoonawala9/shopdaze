"use client";

import { useEffect, useState } from "react";
import { apiFetch } from "@/lib/api";
import { type Address, AddressForm } from "./AddressForm";

export function AddressList() {
  const [addresses, setAddresses] = useState<Address[] | null>(null);
  const [editing, setEditing] = useState<Address | "new" | null>(null);

  const load = () => apiFetch<Address[]>("/api/account/addresses").then(setAddresses).catch(() => setAddresses([]));
  useEffect(() => {
    void load();
  }, []);

  async function remove(id: string) {
    await apiFetch(`/api/account/addresses/${id}`, { method: "DELETE" });
    void load();
  }

  if (addresses === null) return <p className="text-sm text-muted">loading…</p>;
  if (editing) {
    return <AddressForm initial={editing === "new" ? undefined : editing} onCancel={() => setEditing(null)} onSaved={() => { setEditing(null); void load(); }} />;
  }
  return (
    <div className="space-y-4">
      {addresses.length === 0 && <p className="text-muted">no saved addresses yet.</p>}
      <ul className="grid gap-4 sm:grid-cols-2">
        {addresses.map((a) => (
          <li key={a.id} className="rounded-3xl border border-line bg-white/70 p-5 text-sm">
            {a.isDefault && <span className="mb-2 inline-block rounded-full bg-blush px-3 py-0.5 text-xs text-pink-deep">default</span>}
            <p className="font-medium">{a.name}</p>
            <p className="mt-1 text-muted">{a.line1}{a.line2 ? `, ${a.line2}` : ""}<br />{a.city}, {a.state} {a.pincode}<br />{a.phone}</p>
            <div className="mt-4 flex gap-4">
              <button type="button" onClick={() => setEditing(a)} className="underline underline-offset-4">edit</button>
              <button type="button" onClick={() => remove(a.id)} className="text-muted underline underline-offset-4 hover:text-ink">delete</button>
            </div>
          </li>
        ))}
      </ul>
      {addresses.length < 10 && (
        <button type="button" onClick={() => setEditing("new")} className="rounded-full border border-ink px-6 py-3 text-sm lowercase hover:bg-ink hover:text-cream">add an address</button>
      )}
    </div>
  );
}
