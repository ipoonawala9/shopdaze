"use client";

import { useCallback, useEffect, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import type { AdminList as AdminListData, EnrolFinish } from "@/lib/admin/types";
import { AdminDialog, ConfirmDialog } from "../AdminDialog";
import { AdminButton, PageTitle, Panel } from "../AdminUi";
import { ListState } from "../ListControls";
import { RecoveryCodes } from "../RecoveryCodes";
import { useAdminMe } from "../RequireAdmin";
import { AdminList } from "./AdminList";
import { InviteDialog } from "./InviteDialog";

/** Your own recovery codes: how many are left, and a fresh set (which ends the old ones). */
function MyRecoveryCodes() {
  const adminFetch = useAdminFetch();
  const { me, refresh } = useAdminMe();
  const [confirming, setConfirming] = useState(false);
  const [codes, setCodes] = useState<string[] | null>(null);
  const left = me.recoveryCodesLeft;

  return (
    <Panel title="my recovery codes" id="ad-codes">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm">
          <span className={`text-2xl font-semibold tabular-nums ${left <= 2 ? "text-pink-deep" : ""}`}>{left} left</span>
          <span className="ml-2 text-muted">{left <= 2 ? "running low — make new ones" : "each signs you in once if you lose your phone"}</span>
        </p>
        <AdminButton variant="secondary" onClick={() => setConfirming(true)}>make new codes</AdminButton>
      </div>
      {confirming && (
        <ConfirmDialog title="make new recovery codes?" confirmLabel="make new codes"
          description="your current codes stop working straight away. you'll see the 10 new ones once."
          onConfirm={async () => { setCodes((await adminFetch<EnrolFinish>("/api/admin/me/recovery-codes", { method: "POST" })).recoveryCodes); }}
          onClose={() => setConfirming(false)} />
      )}
      {codes && (
        <AdminDialog title="new recovery codes" onClose={() => {}}>
          <RecoveryCodes codes={codes} continueLabel="done" onContinue={() => { setCodes(null); void refresh(); }} />
        </AdminDialog>
      )}
    </Panel>
  );
}

export function AdminsScreen() {
  const adminFetch = useAdminFetch();
  const { me } = useAdminMe();
  const [data, setData] = useState<AdminListData | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [inviting, setInviting] = useState(false);

  useEffect(() => {
    let live = true;
    adminFetch<AdminListData>("/api/admin/admins")
      .then((d) => { if (live) { setData(d); setError(null); } })
      .catch((e) => live && setError(e instanceof ApiError ? e.detail : "couldn't load the admins"));
    return () => { live = false; };
  }, [adminFetch, attempt]);

  const reload = useCallback(() => setAttempt((n) => n + 1), []);

  return (
    <div className="space-y-6">
      <PageTitle meta="inviting, removing and resetting ask for your password or a code first."
        actions={<AdminButton onClick={() => setInviting(true)}>invite admin</AdminButton>}>
        admins
      </PageTitle>
      <ListState loading={!data && !error} error={error} onRetry={() => { setError(null); reload(); }} />
      {data && <div><AdminList data={data} meId={me.id} onChanged={reload} /></div>}
      <MyRecoveryCodes />
      {inviting && <InviteDialog onInvited={reload} onClose={() => setInviting(false)} />}
    </div>
  );
}
