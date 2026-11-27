"use client";

import { useState } from "react";
import { useAuth } from "@/components/auth/AuthProvider";
import { apiFetch } from "@/lib/api";

/** Changing a password goes through the emailed reset link, which also signs out other devices. */
export function PasswordReset() {
  const { me } = useAuth();
  const [sent, setSent] = useState(false);
  if (!me) return null;
  return sent ? (
    <p className="text-sm text-pink-deep">we&apos;ve emailed a link to {me.email}.</p>
  ) : (
    <button type="button" onClick={async () => { await apiFetch("/api/auth/forgot-password", { json: { email: me.email } }).catch(() => {}); setSent(true); }}
      className="rounded-full border border-ink px-6 py-3 text-sm lowercase hover:bg-ink hover:text-cream">
      email me a password reset link
    </button>
  );
}
