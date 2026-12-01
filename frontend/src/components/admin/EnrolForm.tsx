"use client";

import { type FormEvent, useState } from "react";
import { ApiError, apiFetch } from "@/lib/api";
import type { EnrolFinish, EnrolStart } from "@/lib/admin/types";
import { AdminField, FormAlert, adminButton } from "./AdminUi";
import { QrCode } from "./QrCode";
import { RecoveryCodes } from "./RecoveryCodes";

/** "JBSWY3DP…" → "JBSW Y3DP …", easier to type into an authenticator app by hand. */
export function groupKey(secret: string): string {
  return (secret.match(/.{1,4}/g) ?? []).join(" ");
}

/** Scan (or type) the new authenticator secret, prove it with a code, then keep the recovery codes. */
export function EnrolForm({ token, enrol, onDone }: { token: string; enrol: EnrolStart; onDone: () => void }) {
  const [code, setCode] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [codes, setCodes] = useState<string[] | null>(null);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const res = await apiFetch<EnrolFinish>("/api/admin/auth/enrol/finish", { json: { token, code: code.replace(/\s/g, "") } });
      setCodes(res.recoveryCodes);
    } catch (err) {
      setError(err instanceof ApiError ? err.detail : "couldn't turn it on — try again");
    } finally {
      setBusy(false);
    }
  }

  if (codes) return <RecoveryCodes codes={codes} onContinue={onDone} />;

  return (
    <div>
      <h2 className="font-sans text-base font-semibold lowercase">set up 2-step verification</h2>
      <p className="mt-1 text-sm text-muted">scan this with an authenticator app (google authenticator, 1password, authy…).</p>
      <div className="mt-4 flex flex-col items-center gap-4 sm:flex-row sm:items-start">
        <QrCode value={enrol.otpauthUri} />
        <div className="min-w-0 text-sm">
          <p className="text-muted">can&apos;t scan? enter this key:</p>
          <code className="mt-1.5 block break-words font-mono text-[15px] leading-relaxed tracking-wide">{groupKey(enrol.secret)}</code>
        </div>
      </div>
      <form onSubmit={submit} className="mt-6 space-y-4 border-t border-ink/10 pt-5">
        <AdminField id="enrol-code" label="6-digit code from the app" inputMode="numeric" autoComplete="one-time-code" required
          maxLength={7} value={code} onChange={(e) => setCode(e.target.value)} className="tabular-nums" />
        <FormAlert message={error} />
        <button type="submit" disabled={busy} className={adminButton("primary", "w-full")}>
          {busy ? "checking…" : "turn on 2-step verification"}
        </button>
      </form>
    </div>
  );
}
