"use client";

import { useRouter } from "next/navigation";
import { type FormEvent, useState } from "react";
import { AdminField, FormAlert, adminButton } from "@/components/admin/AdminUi";
import { ApiError, apiFetch } from "@/lib/api";
import { useAdminBase } from "@/lib/admin/base";
import type { LoginStep } from "@/lib/admin/types";

export function LoginForm() {
  const router = useRouter();
  const base = useAdminBase();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await apiFetch<LoginStep>("/api/admin/auth/login", { json: { email, password } });
      router.push(`${base}/verify`);
    } catch (err) {
      // 401 is the one generic message; 403 ENROL_REQUIRED, 429 and 503 explain themselves.
      setError(err instanceof ApiError ? err.detail : "couldn't reach the shop — try again");
      setBusy(false);
    }
  }

  return (
    <form onSubmit={submit} className="space-y-4">
      <AdminField id="email" label="email" type="email" autoComplete="username" required maxLength={254} value={email} onChange={(e) => setEmail(e.target.value)} />
      <AdminField id="password" label="password" type="password" autoComplete="current-password" required maxLength={128} value={password} onChange={(e) => setPassword(e.target.value)} />
      <FormAlert message={error} />
      <button type="submit" disabled={busy} className={adminButton("primary", "w-full")}>{busy ? "signing in…" : "sign in"}</button>
    </form>
  );
}
