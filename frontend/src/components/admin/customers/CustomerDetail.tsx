"use client";

import { useEffect, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import { formatDay } from "@/lib/admin/format";
import type { AdminCustomerDetail, AdminCustomerProfile } from "@/lib/admin/types";
import { AdminDialog } from "../AdminDialog";
import { AdminButton, AdminTextarea, FormAlert, PageTitle, Panel } from "../AdminUi";
import { AdminLink } from "../AdminLink";
import { ListState } from "../ListControls";
import { Money } from "../Money";
import { OrderTable } from "../orders/OrderTable";
import { AccountChip } from "./CustomerTable";

const REASON_MIN = 3;
const REASON_MAX = 200;

/** Disabling signs the customer out and blocks sign-in and checkout; the reason goes into the audit log. */
function DisableDialog({ id, name, onDone, onClose }: { id: string; name: string; onDone: (p: AdminCustomerProfile) => void; onClose: () => void }) {
  const adminFetch = useAdminFetch();
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const ok = reason.trim().length >= REASON_MIN;

  async function disable() {
    if (!ok) return;
    setBusy(true);
    setError(null);
    try {
      onDone(await adminFetch<AdminCustomerProfile>(`/api/admin/customers/${id}/disable`, { json: { reason: reason.trim() } }));
      onClose();
    } catch (e) {
      setError(e instanceof ApiError ? e.detail : "couldn't disable the account — try again");
      setBusy(false);
    }
  }

  return (
    <AdminDialog title={`disable ${name}'s account?`} onClose={busy ? () => {} : onClose}
      description="they're signed out and can't sign in or check out until the account is enabled again. their orders stay as they are.">
      <AdminTextarea id="disable-reason" label="reason" rows={3} maxLength={REASON_MAX} value={reason}
        onChange={(e) => setReason(e.target.value)} hint="kept in the audit log — say what happened, e.g. a chargeback" />
      <div className="mt-3"><FormAlert message={error} /></div>
      <div className="mt-4 flex justify-end gap-2">
        <AdminButton variant="secondary" onClick={onClose} disabled={busy}>cancel</AdminButton>
        <AdminButton onClick={disable} disabled={!ok || busy} className="!bg-ink hover:!bg-pink-deep disabled:!bg-ink/25">
          {busy ? "disabling…" : "disable account"}
        </AdminButton>
      </div>
    </AdminDialog>
  );
}

/** One customer: profile, saved addresses and orders. Opening it is audit-logged on the server. */
export function CustomerDetail({ id }: { id: string }) {
  const adminFetch = useAdminFetch();
  const [data, setData] = useState<AdminCustomerDetail | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [disabling, setDisabling] = useState(false);
  const [enabling, setEnabling] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  useEffect(() => {
    let live = true;
    adminFetch<AdminCustomerDetail>(`/api/admin/customers/${encodeURIComponent(id)}`)
      .then((d) => live && setData(d))
      .catch((e) => live && setError(e instanceof ApiError ? e.detail : "couldn't load this customer"));
    return () => { live = false; };
  }, [adminFetch, id]);

  if (!data) {
    return (
      <div className="space-y-6">
        <AdminLink href="/customers" className="text-sm lowercase text-muted hover:text-ink">← customers</AdminLink>
        <ListState loading={!error} error={error} />
      </div>
    );
  }

  const p = data.profile;
  const setProfile = (profile: AdminCustomerProfile) => setData((d) => (d ? { ...d, profile } : d));

  async function enable() {
    setEnabling(true);
    setActionError(null);
    try {
      setProfile(await adminFetch<AdminCustomerProfile>(`/api/admin/customers/${p.id}/enable`, { method: "POST" }));
    } catch (e) {
      setActionError(e instanceof ApiError ? e.detail : "couldn't enable the account — try again");
    } finally {
      setEnabling(false);
    }
  }

  const disabled = p.status === "DISABLED";
  return (
    <div className="space-y-6">
      <AdminLink href="/customers" className="text-sm lowercase text-muted hover:text-ink">← customers</AdminLink>
      <PageTitle meta="viewing this record is logged"
        actions={disabled
          ? <AdminButton variant="secondary" onClick={enable} disabled={enabling}>{enabling ? "enabling…" : "enable account"}</AdminButton>
          : <AdminButton variant="secondary" onClick={() => setDisabling(true)}>disable account</AdminButton>}>
        {p.fullName || p.email}
      </PageTitle>
      <FormAlert message={actionError} />

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <Panel title="profile" id="cu-profile" aside={<AccountChip status={p.status} verified={p.verified} />}>
          <dl className="grid grid-cols-[auto_minmax(0,1fr)] gap-x-6 gap-y-2 text-sm">
            <dt className="lowercase text-muted">email</dt><dd className="break-all">{p.email}</dd>
            <dt className="lowercase text-muted">phone</dt><dd className="tabular-nums">{p.phone || "—"}</dd>
            <dt className="lowercase text-muted">joined</dt><dd>{formatDay(p.createdAt)}</dd>
            <dt className="lowercase text-muted">orders</dt><dd className="tabular-nums">{p.orderCount}</dd>
            <dt className="lowercase text-muted">spent</dt><dd><Money paise={p.spentPaise} /> <span className="text-xs text-muted">after refunds</span></dd>
          </dl>
        </Panel>
        <Panel title="addresses" id="cu-addresses">
          {data.addresses.length === 0 ? <p className="text-sm text-muted">no saved addresses</p> : (
            <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-1 xl:grid-cols-2">
              {data.addresses.map((a) => (
                <li key={a.id} className="rounded-lg border border-ink/10 bg-white p-3 text-sm leading-relaxed">
                  <p className="font-medium">{a.name}{a.isDefault && <span className="ml-2 rounded bg-ink/[0.07] px-1.5 py-0.5 text-[10px] font-medium uppercase tracking-wider text-ink/70">default</span>}</p>
                  <p>{a.line1}{a.line2 ? `, ${a.line2}` : ""}</p>
                  <p>{a.city}, {a.state} <span className="tabular-nums">{a.pincode}</span></p>
                  <p className="tabular-nums text-muted">{a.phone}</p>
                </li>
              ))}
            </ul>
          )}
        </Panel>
      </div>

      <Panel title="orders" id="cu-orders">
        <OrderTable rows={data.orders} empty="no orders yet" />
      </Panel>

      {disabling && <DisableDialog id={p.id} name={p.fullName || p.email} onDone={setProfile} onClose={() => setDisabling(false)} />}
    </div>
  );
}
