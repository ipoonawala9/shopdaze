import type { Metadata } from "next";
import { AccountNav } from "@/components/account/AccountNav";
import { DeleteAccountDialog } from "@/components/account/DeleteAccountDialog";
import { PasswordReset } from "@/components/account/PasswordReset";
import { RequireAuth } from "@/components/auth/RequireAuth";

export const metadata: Metadata = { title: "your account", robots: { index: false } };

export default function Page() {
  return (
    <div className="mx-auto max-w-3xl px-4 pt-12 sm:px-6">
      <h1 className="mb-6 text-4xl lowercase">your account</h1>
      <AccountNav current="/account/settings" />
      <RequireAuth>
        <div>
          <section className="space-y-3"><h2 className="text-xl lowercase">password</h2><PasswordReset /></section>
          <section className="mt-10 space-y-3 border-t border-line pt-8"><h2 className="text-xl lowercase">delete account</h2><p className="text-sm text-muted">order records we must keep for tax purposes stay, but no longer identify you.</p><DeleteAccountDialog /></section>
        </div>
      </RequireAuth>
    </div>
  );
}
