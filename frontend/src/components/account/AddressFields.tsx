"use client";

import { useRef, useState } from "react";
import { Field, SelectField } from "@/components/ui/Field";
import { lookupPincode } from "@/lib/pincodes";
import { INDIAN_STATES } from "@/lib/states";

export type AddressDraft = { name: string; phone: string; line1: string; line2: string; city: string; state: string; pincode: string; isDefault: boolean };

export const EMPTY_ADDRESS: AddressDraft = { name: "", phone: "", line1: "", line2: "", city: "", state: "", pincode: "", isDefault: false };

export function validateAddress(d: AddressDraft): Record<string, string> {
  const e: Record<string, string> = {};
  if (!d.name.trim()) e.name = "enter the recipient's name";
  if (!/^(\+?91[\s-]?|0)?[6-9]\d{4}[\s-]?\d{5}$/.test(d.phone.trim())) e.phone = "enter a valid 10-digit mobile number";
  if (!d.line1.trim()) e.line1 = "enter the house and street";
  if (!d.city.trim()) e.city = "enter the city";
  if (!d.state) e.state = "choose a state";
  if (!/^[1-9]\d{5}$/.test(d.pincode.trim())) e.pincode = "enter a valid 6-digit pincode";
  return e;
}

/** What the API takes for a saved address. */
export const addressBody = (d: AddressDraft) => ({ ...d, line2: d.line2.trim() || null, pincode: d.pincode.trim() });

type Props = {
  draft: AddressDraft;
  errors: Record<string, string>;
  onChange: (update: (d: AddressDraft) => AddressDraft) => void;
  nameLabel?: string;
  phoneLabel?: string;
};

type Filled = { pin: string; city: string; state: string };

/** The address inputs. A full pincode fills in city and state, but never over something the shopper typed. */
export function AddressFields({ draft: d, errors, onChange, nameLabel = "full name", phoneLabel = "mobile number" }: Props) {
  const [filled, setFilled] = useState<Filled | null>(null);
  const lastFilled = useRef<Filled | null>(null);
  const latestPin = useRef(d.pincode);
  const set = (k: keyof AddressDraft) => (e: { target: { value: string } }) => {
    const value = e.target.value;
    onChange((x) => ({ ...x, [k]: value }));
  };

  async function onPincode(e: { target: { value: string } }) {
    const value = e.target.value;
    const pin = value.trim();
    latestPin.current = pin;
    onChange((x) => ({ ...x, pincode: value }));
    if (!/^[1-9]\d{5}$/.test(pin)) return;
    const found = await lookupPincode(pin).catch(() => null);
    if (latestPin.current !== pin) return;
    const before = lastFilled.current;
    if (!found) {
      // what we filled in belonged to another pincode; what was typed stays
      lastFilled.current = null;
      if (before) onChange((x) => ({ ...x, city: x.city === before.city ? "" : x.city, state: x.state === before.state ? "" : x.state }));
      return;
    }
    const now = { pin, ...found };
    lastFilled.current = now;
    setFilled(now);
    onChange((x) => ({
      ...x,
      city: !x.city.trim() || x.city === before?.city ? found.city : x.city,
      state: !x.state || x.state === before?.state ? found.state : x.state,
    }));
  }

  const showFilled = filled && d.pincode.trim() === filled.pin && d.city === filled.city && d.state === filled.state;

  return (
    <>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field id="addr-name" label={nameLabel} autoComplete="name" maxLength={80} value={d.name} onChange={set("name")} error={errors.name} />
        <Field id="addr-phone" label={phoneLabel} lead="+91" type="tel" inputMode="tel" autoComplete="tel-national" maxLength={16} value={d.phone} onChange={set("phone")} error={errors.phone} />
      </div>
      <Field id="addr-line1" label="address line 1" autoComplete="address-line1" maxLength={120} value={d.line1} onChange={set("line1")} error={errors.line1} />
      <Field id="addr-line2" label="address line 2 (optional)" autoComplete="address-line2" maxLength={120} value={d.line2} onChange={set("line2")} error={errors.line2} />
      <div className="grid gap-4 sm:grid-cols-3">
        <Field id="addr-pincode" label="pincode" inputMode="numeric" autoComplete="postal-code" maxLength={6} value={d.pincode} onChange={onPincode} error={errors.pincode} />
        <Field id="addr-city" label="city" autoComplete="address-level2" maxLength={60} value={d.city} onChange={set("city")} error={errors.city} />
        <SelectField id="addr-state" label="state" autoComplete="address-level1" value={d.state} onChange={set("state")} error={errors.state}>
          <option value="">choose…</option>
          {INDIAN_STATES.map((s) => <option key={s} value={s}>{s}</option>)}
        </SelectField>
      </div>
      <p role="status" className="text-xs text-muted empty:hidden">
        {showFilled && `we filled in ${filled.city}, ${filled.state} — change it if that's not right`}
      </p>
    </>
  );
}
