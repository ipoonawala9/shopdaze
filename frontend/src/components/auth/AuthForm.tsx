"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { type FormEvent, useState } from "react";
import { Field, FormError } from "@/components/ui/Field";
import { ApiError, apiFetch } from "@/lib/api";
import { safeNext } from "@/lib/auth";
import { syncAfterLogin } from "@/lib/cart-sync";
import { useAuth } from "./AuthProvider";

export function AuthForm({ mode }: { mode: "login" | "signup" }) {
  const router = useRouter();
  const params = useSearchParams();
  const { refresh } = useAuth();
  const [form, setForm] = useState({ fullName: "", email: "", password: "" });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const signup = mode === "signup";
  const next = safeNext(params.get("next"));

  const set = (k: keyof typeof form) => (e: { target: { value: string } }) => setForm((f) => ({ ...f, [k]: e.target.value }));

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setErrors({});
    setFormError(null);
    try {
      await apiFetch(signup ? "/api/auth/signup" : "/api/auth/login", {
        json: signup ? form : { email: form.email, password: form.password },
      });
      await refresh();
      await syncAfterLogin().catch(() => {}); // bring this device's bag and the account's bag together; never blocks login
      router.push(next);
    } catch (err) {
      if (err instanceof ApiError) {
        if (err.errors) setErrors(err.errors);
        if (!err.errors) {
          // Policy messages (e.g. password length or breach) belong under the password field.
          if (err.status === 400 && /password/i.test(err.detail)) setErrors({ password: err.detail });
          else setFormError(err.detail);
        }
      } else {
        setFormError("couldn't reach dazé — check your connection and try again");
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={submit} className="space-y-4" noValidate>
      <FormError message={formError} />
      {signup && <Field id="fullName" label="full name" autoComplete="name" required maxLength={80} value={form.fullName} onChange={set("fullName")} error={errors.fullName} />}
      <Field id="email" label="email" type="email" autoComplete="email" required maxLength={254} value={form.email} onChange={set("email")} error={errors.email} />
      <Field id="password" label="password" type="password" autoComplete={signup ? "new-password" : "current-password"} required maxLength={128}
        value={form.password} onChange={set("password")} error={errors.password} hint={signup ? "at least 10 characters" : undefined} />
      {!signup && (
        <p className="text-right text-sm"><Link href="/forgot-password" className="underline underline-offset-4 hover:text-pink-deep">forgot password?</Link></p>
      )}
      <button type="submit" disabled={busy} className="w-full rounded-full bg-ink py-3.5 text-sm lowercase text-cream hover:bg-pink-deep disabled:opacity-60">
        {signup ? "create account" : "log in"}
      </button>
      {signup && (
        <p className="text-center text-xs text-muted">
          by creating an account you agree to our <Link href="/policies/terms" className="underline">terms</Link> and{" "}
          <Link href="/policies/privacy" className="underline">privacy policy</Link>.
        </p>
      )}
      <p className="text-center text-sm">
        {signup ? "already have an account? " : "new here? "}
        <Link href={`${signup ? "/login" : "/signup"}${next !== "/account" ? `?next=${encodeURIComponent(next)}` : ""}`} className="underline underline-offset-4 hover:text-pink-deep">
          {signup ? "log in" : "create an account"}
        </Link>
      </p>
    </form>
  );
}
