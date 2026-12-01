"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { type FormEvent, useState } from "react";
import { AdminField, FormAlert, adminButton } from "@/components/admin/AdminUi";
import { ApiError, apiFetch } from "@/lib/api";
import { useAdminBase } from "@/lib/admin/base";
import type { AdminMe } from "@/lib/admin/types";

export function VerifyForm() {
  const router = useRouter();
  const base = useAdminBase();
  const [recovery, setRecovery] = useState(false);
  const [code, setCode] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await apiFetch<AdminMe>("/api/admin/auth/verify", { json: { code: recovery ? code.trim() : code.replace(/\s/g, "") } });
      router.replace(base);
    } catch (err) {
      setError(err instanceof ApiError ? err.detail : "couldn't reach the shop — try again");
      setBusy(false);
    }
  }

  function toggle() {
    setRecovery((r) => !r);
    setCode("");
    setError(null);
  }

  return (
    <form onSubmit={submit} className="space-y-4">
      {recovery ? (
        <AdminField key="recovery" id="code" label="recovery code" hint="one of the 10 codes you saved, like abcde-12345. each works once."
          autoComplete="off" autoCapitalize="none" spellCheck={false} required maxLength={32} value={code} onChange={(e) => setCode(e.target.value)} className="font-mono" />
      ) : (
        <AdminField key="totp" id="code" label="6-digit code" inputMode="numeric" autoComplete="one-time-code" required maxLength={7}
          value={code} onChange={(e) => setCode(e.target.value)} className="tabular-nums" />
      )}
      <FormAlert message={error}>
        <Link href={`${base}/login`} className="mt-1 block text-ink underline underline-offset-2">back to sign in</Link>
      </FormAlert>
      <button type="submit" disabled={busy} className={adminButton("primary", "w-full")}>{busy ? "checking…" : "verify"}</button>
      <button type="button" onClick={toggle} className={adminButton("quiet", "w-full text-muted")}>
        {recovery ? "use the authenticator app instead" : "use a recovery code instead"}
      </button>
    </form>
  );
}
