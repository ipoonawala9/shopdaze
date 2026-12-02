"use client";

import { type FormEvent, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import { paiseToRupees, rupeesToPaise } from "@/lib/admin/format";
import type { ShippingSettings } from "@/lib/admin/types";
import { AdminField, AdminTextarea, FormAlert, Saved, StaleNotice, adminButton } from "../AdminUi";

const STALE_PREFIX = "these settings changed since you opened them";

type Form = {
  standard: string; express: string; freeOver: string; markup: string; originPincode: string; pickupLocation: string;
  returnAddress: string; length: string; breadth: string; height: string;
};

const toForm = (s: ShippingSettings): Form => ({
  standard: paiseToRupees(s.standardFeePaise), express: paiseToRupees(s.expressFeePaise),
  freeOver: s.freeShippingThresholdPaise == null ? "" : paiseToRupees(s.freeShippingThresholdPaise), markup: paiseToRupees(s.markupPaise),
  originPincode: s.originPincode ?? "", pickupLocation: s.pickupLocation ?? "", returnAddress: s.returnAddress ?? "",
  length: String(s.packageLengthCm), breadth: String(s.packageBreadthCm), height: String(s.packageHeightCm),
});

const wholeCm = (s: string) => (/^\d{1,3}$/.test(s.trim()) ? Number(s.trim()) : null);

/**
 * What delivery costs and how parcels leave: fees in rupees (sent as paise), the free-shipping line (blank = never free),
 * the Delhivery markup, and the warehouse details Delhivery needs. Saving asks for the password or a code first.
 */
export function ShippingSettingsForm({ shipping, onSaved, onReload }: {
  shipping: ShippingSettings; onSaved: (s: ShippingSettings) => void; onReload: () => void;
}) {
  const adminFetch = useAdminFetch();
  const [form, setForm] = useState<Form>(() => toForm(shipping));
  const [version, setVersion] = useState(shipping.updatedAt);
  const [stale, setStale] = useState(false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [alert, setAlert] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  const set = (k: keyof Form, v: string) => { setForm((f) => ({ ...f, [k]: v })); setDone(false); };

  async function save(e: FormEvent) {
    e.preventDefault();
    const local: Record<string, string> = {};
    const standard = rupeesToPaise(form.standard);
    const express = rupeesToPaise(form.express);
    const markup = rupeesToPaise(form.markup);
    const freeOver = form.freeOver.trim() === "" ? null : rupeesToPaise(form.freeOver);
    const [l, b, h] = [wholeCm(form.length), wholeCm(form.breadth), wholeCm(form.height)];
    if (standard === null) local.standardFeePaise = "enter the fee in rupees, like 99";
    if (express === null) local.expressFeePaise = "enter the fee in rupees, like 199";
    if (markup === null) local.markupPaise = "enter the markup in rupees — 0 for none";
    if (form.freeOver.trim() !== "" && freeOver === null) local.freeShippingThresholdPaise = "enter an amount in rupees, or leave it blank for none";
    if (l === null) local.packageLengthCm = "whole centimetres, 1 to 200";
    if (b === null) local.packageBreadthCm = "whole centimetres, 1 to 200";
    if (h === null) local.packageHeightCm = "whole centimetres, 1 to 200";
    // the API's limits, said in rupees (its own messages are in paise)
    if (standard !== null && standard > 1_000_000) local.standardFeePaise = "the fee can be at most ₹10,000";
    if (express !== null && express > 1_000_000) local.expressFeePaise = "the fee can be at most ₹10,000";
    if (markup !== null && markup > 100_000) local.markupPaise = "the markup can be at most ₹1,000";
    if (Object.keys(local).length > 0) {
      setErrors(local);
      setAlert("please check the highlighted fields");
      return;
    }
    const body = {
      standardFeePaise: standard!, expressFeePaise: express!, freeShippingThresholdPaise: freeOver, markupPaise: markup!,
      originPincode: form.originPincode.trim() || null, pickupLocation: form.pickupLocation.trim() || null,
      returnAddress: form.returnAddress.trim() || null, packageLengthCm: l!, packageBreadthCm: b!, packageHeightCm: h!,
      expectedUpdatedAt: version, // exactly as the server sent it
    };
    setBusy(true);
    setErrors({});
    setAlert(null);
    setDone(false);
    try {
      const saved = await adminFetch<ShippingSettings>("/api/admin/settings/shipping", { method: "PUT", json: body });
      setVersion(saved.updatedAt);
      setForm(toForm(saved));
      setDone(true);
      onSaved(saved);
    } catch (err) {
      if (err instanceof ApiError && err.status === 409 && err.detail.startsWith(STALE_PREFIX)) {
        setStale(true);
      } else if (err instanceof ApiError) {
        setErrors(err.errors ?? {});
        setAlert(err.detail);
      } else {
        setAlert("couldn't save — check your connection and try again");
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={save} noValidate className="space-y-5">
      <fieldset disabled={busy} className="grid gap-4 sm:grid-cols-2">
        <legend className="mb-3 text-sm font-medium lowercase">what shoppers pay</legend>
        <AdminField id="sh-standard" label="standard delivery (₹)" inputMode="decimal" value={form.standard} error={errors.standardFeePaise}
          onChange={(e) => set("standard", e.target.value)} />
        <AdminField id="sh-express" label="express delivery (₹)" inputMode="decimal" value={form.express} error={errors.expressFeePaise}
          onChange={(e) => set("express", e.target.value)} />
        <AdminField id="sh-free" label="free standard delivery over (₹)" inputMode="decimal" value={form.freeOver} placeholder="off"
          error={errors.freeShippingThresholdPaise} onChange={(e) => set("freeOver", e.target.value)} hint="leave blank to never make it free" />
        <AdminField id="sh-markup" label="markup (₹)" inputMode="decimal" value={form.markup} error={errors.markupPaise}
          onChange={(e) => set("markup", e.target.value)} hint="added to every delivery fee, live or flat" />
      </fieldset>

      <div className="border-t border-ink/10" />
      <fieldset disabled={busy} className="grid gap-4 sm:grid-cols-2">
        <legend className="mb-3 text-sm font-medium lowercase">where parcels leave from</legend>
        <AdminField id="sh-pincode" label="warehouse pincode" inputMode="numeric" maxLength={6} value={form.originPincode} error={errors.originPincode}
          onChange={(e) => set("originPincode", e.target.value)} hint="blank keeps checkout on the fees above" />
        <AdminField id="sh-pickup" label="pickup location" maxLength={80} value={form.pickupLocation} error={errors.pickupLocation}
          onChange={(e) => set("pickupLocation", e.target.value)} hint="must match the warehouse name in Delhivery One exactly" />
        <AdminTextarea id="sh-return" label="return address" rows={3} maxLength={300} value={form.returnAddress} error={errors.returnAddress}
          onChange={(e) => set("returnAddress", e.target.value)} className="sm:col-span-2" hint="emailed to customers sending back an exchange" />
        <div className="sm:col-span-2">
          <p className="mb-1.5 text-sm lowercase text-ink/80">usual parcel size (cm)</p>
          <div className="grid grid-cols-3 gap-2 sm:max-w-sm">
            <AdminField id="sh-length" label="length" inputMode="numeric" value={form.length} error={errors.packageLengthCm} onChange={(e) => set("length", e.target.value)} />
            <AdminField id="sh-breadth" label="breadth" inputMode="numeric" value={form.breadth} error={errors.packageBreadthCm} onChange={(e) => set("breadth", e.target.value)} />
            <AdminField id="sh-height" label="height" inputMode="numeric" value={form.height} error={errors.packageHeightCm} onChange={(e) => set("height", e.target.value)} />
          </div>
        </div>
      </fieldset>

      {stale ? <div className="border-t border-ink/10 pt-4"><StaleNotice what={STALE_PREFIX} onReload={onReload} /></div> : (
      <div className="flex flex-wrap items-center justify-between gap-3 border-t border-ink/10 pt-4">
        <div className="min-w-0 flex-1">{alert ? <FormAlert message={alert} /> : done ? <Saved>saved — checkout uses these now</Saved> : null}</div>
        <button type="submit" disabled={busy} className={adminButton("primary", "ml-auto")}>{busy ? "saving…" : "save shipping settings"}</button>
      </div>
      )}
    </form>
  );
}
