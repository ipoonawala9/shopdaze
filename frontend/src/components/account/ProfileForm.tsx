"use client";

import { useRouter } from "next/navigation";
import { type FormEvent, useState } from "react";
import { useAuth } from "@/components/auth/AuthProvider";
import { VerifyBanner } from "@/components/auth/VerifyBanner";
import { Field, FormError } from "@/components/ui/Field";
import { ApiError, apiFetch } from "@/lib/api";
import type { Me } from "@/lib/auth";

export function ProfileForm() {
  const { me, refresh, logout } = useAuth();
  const router = useRouter();
  const [fullName, setFullName] = useState(me?.fullName ?? "");
  const [phone, setPhone] = useState(me?.phone ?? "");
  const [error, setError] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);
  if (!me) return null;

  async function submit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setSaved(false);
    try {
      await apiFetch<Me>("/api/account/profile", { method: "PUT", json: { fullName, phone: phone.trim() || null } });
      await refresh();
      setSaved(true);
    } catch (err) {
      setError(err instanceof ApiError ? err.detail : "couldn't save — try again");
    }
  }

  return (
    <div className="space-y-6">
      {!me.emailVerified && <VerifyBanner />}
      <form onSubmit={submit} noValidate className="space-y-4">
        <FormError message={error} />
        <Field id="fullName" label="full name" autoComplete="name" maxLength={80} value={fullName} onChange={(e) => setFullName(e.target.value)} />
        <Field id="email" label="email" value={me.email} disabled hint="email can't be changed yet — contact us if you need to." />
        <Field id="phone" label="mobile number (optional)" type="tel" autoComplete="tel-national" maxLength={16} value={phone} onChange={(e) => setPhone(e.target.value)} />
        <div className="flex items-center gap-4">
          <button type="submit" className="rounded-full bg-ink px-6 py-3 text-sm lowercase text-cream hover:bg-pink-deep">save changes</button>
          {saved && <span role="status" className="text-sm text-pink-deep">saved</span>}
        </div>
      </form>
      <button type="button" onClick={async () => { await logout(); router.push("/"); }} className="text-sm lowercase underline underline-offset-4">log out</button>
    </div>
  );
}
