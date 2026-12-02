"use client";

import { useEffect, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import type { AdminSettings } from "@/lib/admin/types";
import { PageTitle, Panel } from "../AdminUi";
import { ListState } from "../ListControls";
import { BusinessSettingsForm } from "./BusinessSettingsForm";
import { ShippingSettingsForm } from "./ShippingSettingsForm";

export function SettingsScreen() {
  const adminFetch = useAdminFetch();
  const [data, setData] = useState<AdminSettings | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);
  // Reloading one form after a clash starts only that form over; edits in the other stay.
  const [versions, setVersions] = useState({ shipping: 0, business: 0 });

  useEffect(() => {
    let live = true;
    adminFetch<AdminSettings>("/api/admin/settings")
      .then((d) => { if (live) { setData(d); setError(null); } })
      .catch((e) => live && setError(e instanceof ApiError ? e.detail : "couldn't load the settings"));
    return () => { live = false; };
  }, [adminFetch, attempt]);

  async function reload(form: "shipping" | "business") {
    try {
      const latest = await adminFetch<AdminSettings>("/api/admin/settings");
      setData(latest);
      setVersions((v) => ({ ...v, [form]: v[form] + 1 }));
      setError(null);
    } catch (e) {
      setError(e instanceof ApiError ? e.detail : "couldn't load the settings");
    }
  }

  return (
    <div className="space-y-6">
      <PageTitle meta="these change what customers pay and what their receipts say, so saving asks for your password or a code.">settings</PageTitle>
      <ListState loading={!data && !error} error={error} onRetry={() => { setError(null); setAttempt((n) => n + 1); }} />
      {data && (
        <div className="grid grid-cols-1 gap-4 xl:grid-cols-[minmax(0,1.2fr)_minmax(0,1fr)] xl:items-start">
          <Panel title="shipping" id="st-shipping"><ShippingSettingsForm key={versions.shipping} shipping={data.shipping} onSaved={() => {}} onReload={() => void reload("shipping")} /></Panel>
          <Panel title="business" id="st-business"><BusinessSettingsForm key={versions.business} business={data.business} onSaved={() => {}} onReload={() => void reload("business")} /></Panel>
        </div>
      )}
    </div>
  );
}
