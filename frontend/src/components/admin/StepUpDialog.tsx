"use client";

import { type FormEvent, useRef, useState } from "react";
import { ApiError, apiFetch } from "@/lib/api";
import { useFocusTrap } from "@/components/ui/useFocusTrap";
import { AdminButton, AdminField, FormAlert, adminButton } from "./AdminUi";

const SIX_DIGITS = /^\d{6}$/;

/** "Confirm it's you": the account password or a current authenticator code, valid for 5 minutes of sensitive actions. */
export function StepUpDialog({ onDone }: { onDone: (ok: boolean) => void }) {
  const panel = useRef<HTMLDivElement>(null);
  const [value, setValue] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  useFocusTrap(panel, true, () => onDone(false));

  async function submit(e: FormEvent) {
    e.preventDefault();
    const compact = value.replace(/\s/g, "");
    // Passwords are at least 10 characters, so six digits can only be a code.
    const json = SIX_DIGITS.test(compact) ? { code: compact } : { password: value };
    setBusy(true);
    setError(null);
    try {
      await apiFetch<void>("/api/admin/auth/step-up", { json });
      onDone(true);
    } catch (err) {
      setError(err instanceof ApiError ? err.detail : "couldn't check that — try again");
      setBusy(false);
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-end justify-center sm:items-center sm:p-6">
      <div className="absolute inset-0 bg-ink/40" onClick={() => onDone(false)} aria-hidden="true" />
      <div ref={panel} role="dialog" aria-modal="true" aria-labelledby="step-up-title" tabIndex={-1}
        className="relative w-full rounded-t-2xl border border-ink/10 bg-cream p-6 shadow-2xl sm:max-w-md sm:rounded-2xl">
        <h2 id="step-up-title" className="font-display text-xl lowercase">confirm it&apos;s you</h2>
        <p className="mt-1 text-sm text-muted">this change needs a fresh check. it lasts 5 minutes.</p>
        <form onSubmit={submit} className="mt-5 space-y-4">
          <AdminField id="step-up-secret" label="your password or a code from your authenticator app" type="password"
            autoComplete="current-password" required maxLength={128} value={value} onChange={(e) => setValue(e.target.value)} />
          <FormAlert message={error} />
          <div className="flex justify-end gap-2">
            <AdminButton variant="secondary" onClick={() => onDone(false)}>cancel</AdminButton>
            <button type="submit" disabled={busy || !value} className={adminButton("primary")}>{busy ? "checking…" : "confirm"}</button>
          </div>
        </form>
      </div>
    </div>
  );
}
