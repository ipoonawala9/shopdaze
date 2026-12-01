"use client";

import Link from "next/link";
import { type FormEvent, useState } from "react";
import { Field, FormError } from "@/components/ui/Field";
import { ApiError, apiFetch } from "@/lib/api";

export function ForgotForm() {
  const [email, setEmail] = useState("");
  const [sent, setSent] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    try {
      await apiFetch("/api/auth/forgot-password", { json: { email } });
      setSent(true);
    } catch (err) {
      setError(err instanceof ApiError && err.status === 400 ? "enter a valid email address" : err instanceof ApiError ? err.detail : "couldn't send — try again");
    }
  }

  if (sent) {
    return (
      <div className="space-y-4 text-center">
        <p>if an account exists for <strong>{email}</strong>, we&apos;ve sent a reset link. it works for 30 minutes.</p>
        <Link href="/login" className="inline-block text-sm underline underline-offset-4">back to log in</Link>
      </div>
    );
  }
  return (
    <form onSubmit={submit} noValidate className="space-y-4">
      <FormError message={error} />
      <Field id="email" label="email" type="email" autoComplete="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
      <button type="submit" className="w-full rounded-full bg-ink py-3.5 text-sm lowercase text-cream hover:bg-pink-deep">send reset link</button>
    </form>
  );
}
