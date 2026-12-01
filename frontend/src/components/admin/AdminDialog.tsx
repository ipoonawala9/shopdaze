"use client";

import { type ReactNode, useId, useRef, useState } from "react";
import { useFocusTrap } from "@/components/ui/useFocusTrap";
import { ApiError } from "@/lib/api";
import { AdminButton, FormAlert } from "./AdminUi";

/** The console's dialog: a sheet from the bottom on a phone, a centred card from 640 px. Esc and the backdrop close it. */
export function AdminDialog({ title, description, onClose, children, wide = false }: {
  title: ReactNode; description?: ReactNode; onClose: () => void; children: ReactNode; wide?: boolean;
}) {
  const panel = useRef<HTMLDivElement>(null);
  const id = useId();
  useFocusTrap(panel, true, onClose);
  return (
    <div className="fixed inset-0 z-50 flex items-end justify-center sm:items-center sm:p-6">
      <div className="absolute inset-0 bg-ink/40" onClick={onClose} aria-hidden="true" />
      <div ref={panel} role="dialog" aria-modal="true" aria-labelledby={`${id}-title`} tabIndex={-1}
        className={`relative max-h-[92dvh] w-full overflow-y-auto rounded-t-2xl border border-ink/10 bg-cream p-5 shadow-2xl sm:rounded-2xl sm:p-6 ${wide ? "sm:max-w-2xl" : "sm:max-w-md"}`}>
        <h2 id={`${id}-title`} className="font-display text-xl lowercase">{title}</h2>
        {description && <div className="mt-1 text-sm text-muted">{description}</div>}
        <div className="mt-5">{children}</div>
      </div>
    </div>
  );
}

/**
 * "Are you sure?" for one action. The button stays disabled while the request runs, and a refusal (a 409's detail, say)
 * shows inside the dialog.
 */
export function ConfirmDialog({ title, description, confirmLabel, onConfirm, onClose, danger = false }: {
  title: string; description?: ReactNode; confirmLabel: string; onConfirm: () => Promise<void>; onClose: () => void; danger?: boolean;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function confirm() {
    setBusy(true);
    setError(null);
    try {
      await onConfirm();
      onClose();
    } catch (e) {
      setError(e instanceof ApiError ? e.detail : "that didn't work — try again");
      setBusy(false);
    }
  }

  return (
    <AdminDialog title={title} description={description} onClose={busy ? () => {} : onClose}>
      <FormAlert message={error} />
      <div className="mt-4 flex justify-end gap-2">
        <AdminButton variant="secondary" onClick={onClose} disabled={busy}>cancel</AdminButton>
        <AdminButton onClick={confirm} disabled={busy} className={danger ? "!bg-ink hover:!bg-pink-deep" : ""}>
          {busy ? "working…" : confirmLabel}
        </AdminButton>
      </div>
    </AdminDialog>
  );
}
