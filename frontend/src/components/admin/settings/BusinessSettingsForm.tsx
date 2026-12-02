"use client";

import { type FormEvent, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import type { BusinessSettings } from "@/lib/admin/types";
import { AdminField, AdminTextarea, FormAlert, Saved, StaleNotice, adminButton } from "../AdminUi";

const STALE_PREFIX = "these settings changed since you opened them";
const GST_NOT_BUILT = "GST invoices aren't built yet — this stays off until the developer adds them.";

/**
 * The company details on receipts and in the shop's footer. The GSTIN can be stored, but charging GST stays off (the API
 * refuses it) until GST invoices exist. Saving asks for the password or a code first.
 */
export function BusinessSettingsForm({ business, onSaved, onReload }: {
  business: BusinessSettings; onSaved: (b: BusinessSettings) => void; onReload: () => void;
}) {
  const adminFetch = useAdminFetch();
  const [legalName, setLegalName] = useState(business.legalName ?? "");
  const [address, setAddress] = useState(business.registeredAddress ?? "");
  const [registration, setRegistration] = useState(business.registrationLine ?? "");
  const [gstin, setGstin] = useState(business.gstin ?? "");
  const [version, setVersion] = useState(business.updatedAt);
  const [stale, setStale] = useState(false);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [alert, setAlert] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);

  async function save(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setErrors({});
    setAlert(null);
    setDone(false);
    try {
      const saved = await adminFetch<BusinessSettings>("/api/admin/settings/business", {
        method: "PUT",
        json: { legalName, registeredAddress: address, registrationLine: registration, gstin: gstin.trim() || null, gstEnabled: false, expectedUpdatedAt: version },
      });
      setVersion(saved.updatedAt);
      setLegalName(saved.legalName ?? "");
      setAddress(saved.registeredAddress ?? "");
      setRegistration(saved.registrationLine ?? "");
      setGstin(saved.gstin ?? "");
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

  const edited = () => setDone(false);
  return (
    <form onSubmit={save} noValidate className="space-y-4">
      <fieldset disabled={busy} className="grid gap-4 sm:grid-cols-2">
        <AdminField id="bz-name" label="legal name" required maxLength={120} value={legalName} error={errors.legalName}
          onChange={(e) => { setLegalName(e.target.value); edited(); }} className="sm:col-span-2" />
        <AdminTextarea id="bz-address" label="registered address" rows={3} maxLength={300} value={address} error={errors.registeredAddress}
          onChange={(e) => { setAddress(e.target.value); edited(); }} className="sm:col-span-2" />
        <AdminField id="bz-registration" label="registration line" maxLength={120} value={registration} error={errors.registrationLine}
          onChange={(e) => { setRegistration(e.target.value); edited(); }} hint="optional, under the name — e.g. LLPIN AAA-1234" />
        <AdminField id="bz-gstin" label="GSTIN" maxLength={15} value={gstin} error={errors.gstin} autoCapitalize="characters" spellCheck={false}
          onChange={(e) => { setGstin(e.target.value); edited(); }} hint="optional — 15 characters, like 27ABCDE1234F1Z5" />
      </fieldset>
      <div className="rounded-lg border border-dashed border-ink/20 bg-white/50 p-3">
        <label className="inline-flex items-center gap-2.5 text-sm lowercase text-ink/50">
          <input type="checkbox" checked={false} disabled aria-describedby="bz-gst-note" onChange={() => {}} className="h-4 w-4" />
          charge GST on orders
        </label>
        <p id="bz-gst-note" className="mt-1 pl-6.5 text-xs text-muted">{GST_NOT_BUILT}</p>
      </div>
      {stale ? <div className="border-t border-ink/10 pt-4"><StaleNotice what={STALE_PREFIX} onReload={onReload} /></div> : (
      <div className="flex flex-wrap items-center justify-between gap-3 border-t border-ink/10 pt-4">
        <div className="min-w-0 flex-1">{alert ? <FormAlert message={alert} /> : done ? <Saved>saved — receipts and the footer use these now</Saved> : null}</div>
        <button type="submit" disabled={busy} className={adminButton("primary", "ml-auto")}>{busy ? "saving…" : "save business details"}</button>
      </div>
      )}
    </form>
  );
}
