"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { type FormEvent, useState } from "react";
import { Field, FormError } from "@/components/ui/Field";
import { ApiError, apiFetch } from "@/lib/api";

export function ResetForm() {
  const token = useSearchParams().get("token") ?? "";
  const [password, setPassword] = useState("");
  const [confirm, setConfirm] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [done, setDone] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setFormError(null);
    if (password !== confirm) return setErrors({ confirm: "the passwords don't match" });
    setErrors({});
    try {
      await apiFetch("/api/auth/reset-password", { json: { token, password } });
      setDone(true);
    } catch (err) {
      if (err instanceof ApiError && /password/i.test(err.detail)) setErrors({ password: err.detail });
      else setFormError(err instanceof ApiError ? err.detail : "couldn't reset — try again");
    }
  }

  if (!token) return <FormError message="this link is invalid or has expired — request a new one from the log in page." />;
  if (done) {
    return (
      <div className="space-y-4 text-center">
        <p>password updated — please log in. we signed you out on your other devices.</p>
        <Link href="/login" className="inline-block rounded-full bg-ink px-6 py-3 text-sm lowercase text-cream">log in</Link>
      </div>
    );
  }
  return (
    <form onSubmit={submit} noValidate className="space-y-4">
      <FormError message={formError} />
      <Field id="password" label="new password" type="password" autoComplete="new-password" maxLength={128} value={password} onChange={(e) => setPassword(e.target.value)} error={errors.password} hint="at least 10 characters" />
      <Field id="confirm" label="confirm new password" type="password" autoComplete="new-password" maxLength={128} value={confirm} onChange={(e) => setConfirm(e.target.value)} error={errors.confirm} />
      <button type="submit" className="w-full rounded-full bg-ink py-3.5 text-sm lowercase text-cream hover:bg-pink-deep">update password</button>
      {formError && <p className="text-center text-sm"><Link href="/forgot-password" className="underline">request a new link</Link></p>}
    </form>
  );
}
