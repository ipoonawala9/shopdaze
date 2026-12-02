"use client";

import { useState } from "react";
import { useAdminFetch } from "@/lib/admin/api";
import { formatDay, formatWhen } from "@/lib/admin/format";
import type { AdminAccount, AdminList as AdminListData, PendingInvite } from "@/lib/admin/types";
import { ConfirmDialog } from "../AdminDialog";
import { AdminButton } from "../AdminUi";

type Pending =
  | { kind: "remove"; admin: AdminAccount }
  | { kind: "reset"; admin: AdminAccount }
  | { kind: "revoke"; invite: PendingInvite };

function AdminStatus({ admin }: { admin: AdminAccount }) {
  if (admin.status !== "ACTIVE") {
    return <span className="whitespace-nowrap rounded-full bg-ink/[0.06] px-2.5 py-0.5 text-xs font-medium lowercase text-ink/60">removed</span>;
  }
  if (!admin.mfaEnabled) {
    return <span className="whitespace-nowrap rounded-full bg-[#fbeed6] px-2.5 py-0.5 text-xs font-medium lowercase text-[#7a4f0e]">setting up 2-step</span>;
  }
  return <span className="whitespace-nowrap rounded-full bg-[#e4eee1] px-2.5 py-0.5 text-xs font-medium lowercase text-[#355a30]">active</span>;
}

/**
 * Everyone with console access, then invites not yet used. "remove" and "reset 2-step verification" are confirmed and
 * never offered on your own row (the API refuses both for yourself too). Every action here asks for a step-up first.
 */
export function AdminList({ data, meId, onChanged }: { data: AdminListData; meId: string; onChanged: () => void }) {
  const adminFetch = useAdminFetch();
  const [pending, setPending] = useState<Pending | null>(null);

  async function run(p: Pending) {
    if (p.kind === "remove") await adminFetch<void>(`/api/admin/admins/${p.admin.id}/revoke`, { method: "POST" });
    else if (p.kind === "reset") await adminFetch<void>(`/api/admin/admins/${p.admin.id}/reset-2fa`, { method: "POST" });
    else await adminFetch<void>(`/api/admin/admins/invites/${p.invite.id}`, { method: "DELETE" });
    onChanged();
  }

  return (
    <>
      <ul aria-label="admins" className="divide-y divide-ink/10 rounded-xl border border-ink/10 bg-white/70">
        {data.admins.map((a) => {
          const self = a.id === meId;
          const canAct = !self && a.status === "ACTIVE";
          return (
            <li key={a.id} aria-label={a.email} className="flex flex-wrap items-center gap-x-4 gap-y-2 p-3 sm:p-4">
              <div className="min-w-0 flex-1 basis-56">
                <p className="flex flex-wrap items-center gap-2 font-medium">
                  <span className="truncate">{a.fullName || a.email}</span>
                  {self && <span className="rounded bg-ink px-1.5 text-[10px] font-medium uppercase tracking-wider text-cream">you</span>}
                </p>
                <p className="truncate text-xs text-muted">{a.email}</p>
              </div>
              <div className="flex flex-col items-start gap-1 text-xs text-muted sm:w-48">
                <AdminStatus admin={a} />
                <span>{a.lastSeenAt ? `last seen ${formatWhen(a.lastSeenAt)}` : "never signed in"}</span>
              </div>
              {canAct && (
                <div className="flex w-full flex-wrap justify-end gap-1 sm:w-auto">
                  <AdminButton variant="quiet" onClick={() => setPending({ kind: "reset", admin: a })}>reset 2-step verification</AdminButton>
                  <AdminButton variant="quiet" onClick={() => setPending({ kind: "remove", admin: a })} className="hover:text-pink-deep">remove</AdminButton>
                </div>
              )}
            </li>
          );
        })}
      </ul>

      <h2 className="mt-8 text-xs font-semibold uppercase tracking-[0.16em] text-ink/60">invites waiting</h2>
      {data.invites.length === 0 ? <p className="mt-2 text-sm text-muted">no invites waiting</p> : (
        <ul aria-label="invites" className="mt-3 divide-y divide-ink/10 rounded-xl border border-dashed border-ink/20">
          {data.invites.map((i) => (
            <li key={i.id} aria-label={i.email} className="flex flex-wrap items-center justify-between gap-2 p-3 sm:p-4">
              <div className="min-w-0">
                <p className="truncate font-medium">{i.email}</p>
                <p className="text-xs text-muted">sent {formatDay(i.createdAt)} · link works until {formatWhen(i.expiresAt)}</p>
              </div>
              <AdminButton variant="quiet" onClick={() => setPending({ kind: "revoke", invite: i })} className="hover:text-pink-deep">revoke invite</AdminButton>
            </li>
          ))}
        </ul>
      )}

      {pending?.kind === "remove" && (
        <ConfirmDialog title={`remove ${pending.admin.fullName || pending.admin.email}?`} confirmLabel="remove" danger
          description="they're signed out everywhere and can't sign in again. their past actions stay in the audit log."
          onConfirm={() => run(pending)} onClose={() => setPending(null)} />
      )}
      {pending?.kind === "reset" && (
        <ConfirmDialog title="reset their 2-step verification?" confirmLabel="reset"
          description={<>this signs {pending.admin.email} out and clears their authenticator and recovery codes. they get an email to set it up again with their password.</>}
          onConfirm={() => run(pending)} onClose={() => setPending(null)} />
      )}
      {pending?.kind === "revoke" && (
        <ConfirmDialog title="revoke this invite?" confirmLabel="revoke invite" danger
          description={<>the link sent to {pending.invite.email} stops working.</>}
          onConfirm={() => run(pending)} onClose={() => setPending(null)} />
      )}
    </>
  );
}
