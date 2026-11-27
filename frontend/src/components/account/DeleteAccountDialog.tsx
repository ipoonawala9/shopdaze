"use client";

import { useRouter } from "next/navigation";
import { type FormEvent, useState } from "react";
import { useAuth } from "@/components/auth/AuthProvider";
import { Field, FormError } from "@/components/ui/Field";
import { Modal } from "@/components/ui/Modal";
import { ApiError, apiFetch } from "@/lib/api";
import { useCart } from "@/lib/cart-store";

export function DeleteAccountDialog() {
  const [open, setOpen] = useState(false);
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const { refresh } = useAuth();
  const router = useRouter();

  async function submit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    try {
      await apiFetch("/api/account", { method: "DELETE", json: { password } });
      useCart.getState().clear();
      await refresh();
      router.push("/");
    } catch (err) {
      setError(err instanceof ApiError ? err.detail : "couldn't delete — try again");
    }
  }

  return (
    <>
      <button type="button" onClick={() => setOpen(true)} className="rounded-full border border-pink-deep px-6 py-3 text-sm lowercase text-pink-deep hover:bg-pink-deep hover:text-cream">
        delete my account
      </button>
      <Modal open={open} onClose={() => setOpen(false)} title="delete your account?">
        <form onSubmit={submit} className="space-y-4">
          <p className="text-sm text-muted">your profile and saved addresses are erased and you&apos;ll be logged out everywhere. this can&apos;t be undone.</p>
          <FormError message={error} />
          <Field id="delete-password" label="enter your password to confirm" type="password" autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} />
          <div className="flex gap-3">
            <button type="submit" disabled={!password} className="rounded-full bg-pink-deep px-6 py-3 text-sm lowercase text-cream disabled:opacity-50">delete account</button>
            <button type="button" onClick={() => setOpen(false)} className="rounded-full px-6 py-3 text-sm lowercase underline underline-offset-4">keep my account</button>
          </div>
        </form>
      </Modal>
    </>
  );
}
