"use client";

import { type FormEvent, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import type { PendingInvite } from "@/lib/admin/types";
import { AdminDialog } from "../AdminDialog";
import { AdminButton, AdminField, FormAlert, adminButton } from "../AdminUi";

/** Emails a one-time link (valid 72 hours) to set a password and 2-step verification. Asks for a step-up first. */
export function InviteDialog({ onInvited, onClose }: { onInvited: (i: PendingInvite) => void; onClose: () => void }) {
  const adminFetch = useAdminFetch();
  const [email, setEmail] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [fieldError, setFieldError] = useState<string | undefined>();
  const [busy, setBusy] = useState(false);
  const [sent, setSent] = useState<PendingInvite | null>(null);

  async function invite(e: FormEvent) {
    e.preventDefault();
    if (!email.trim()) {
      setFieldError("enter their email address");
      return;
    }
    setBusy(true);
    setError(null);
    setFieldError(undefined);
    try {
      const inv = await adminFetch<PendingInvite>("/api/admin/admins/invites", { json: { email: email.trim() } });
      setSent(inv);
      onInvited(inv);
    } catch (err) {
      if (err instanceof ApiError) {
        setFieldError(err.errors?.email);
        setError(err.errors?.email ? null : err.detail);
      } else {
        setError("couldn't send the invite — try again");
      }
    } finally {
      setBusy(false);
    }
  }

  if (sent) {
    return (
      <AdminDialog title="invite sent" onClose={onClose}
        description={<>we emailed <span className="font-medium text-ink">{sent.email}</span> a link to set up their account. it works once, for 72 hours.</>}>
        <div className="flex justify-end"><AdminButton onClick={onClose}>done</AdminButton></div>
      </AdminDialog>
    );
  }

  return (
    <AdminDialog title="invite an admin" onClose={busy ? () => {} : onClose}
      description="they'll get full access to the back room: orders, refunds, customers and settings.">
      <form onSubmit={invite} noValidate className="space-y-4">
        <AdminField id="invite-email" label="their email" type="email" autoComplete="off" maxLength={254} value={email} error={fieldError}
          onChange={(e) => setEmail(e.target.value)} />
        <FormAlert message={error} />
        <div className="flex justify-end gap-2">
          <AdminButton variant="secondary" onClick={onClose} disabled={busy}>cancel</AdminButton>
          <button type="submit" disabled={busy} className={adminButton("primary")}>{busy ? "sending…" : "send invite"}</button>
        </div>
      </form>
    </AdminDialog>
  );
}
