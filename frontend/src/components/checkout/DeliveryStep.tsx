"use client";

import { formatPaise } from "@/lib/format";
import type { ShippingMethod, ShippingOption } from "@/lib/orders";

export function DeliveryStep({ options, value, onChange, undeliverable }: {
  options: ShippingOption[]; value: ShippingMethod; onChange(m: ShippingMethod): void; undeliverable?: string | null;
}) {
  if (undeliverable) {
    return <p role="alert" className="rounded-2xl bg-blush px-4 py-3 text-sm text-pink-deep">we can&apos;t deliver to {undeliverable} yet — choose or add another address</p>;
  }
  if (!options.length) return <p className="text-sm text-muted">choose an address to see delivery options.</p>;
  return (
    <fieldset className="grid gap-3 sm:grid-cols-2">
      <legend className="sr-only">delivery option</legend>
      {options.map((o) => (
        <label key={o.method} className={`flex cursor-pointer items-center justify-between rounded-2xl border p-4 text-sm ${value === o.method ? "border-ink bg-white" : "border-line bg-white/60 hover:border-ink"}`}>
          <input type="radio" name="delivery" value={o.method} checked={value === o.method} onChange={() => onChange(o.method)} className="sr-only" />
          <span>
            <span className="block font-medium lowercase">{o.label}</span>
            <span className="text-muted">{o.estimate}</span>
          </span>
          <span className="font-medium">{o.feePaise === 0 ? "free" : formatPaise(o.feePaise)}</span>
        </label>
      ))}
    </fieldset>
  );
}
