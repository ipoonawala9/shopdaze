import type { Metadata } from "next";
import { AccountNav } from "@/components/account/AccountNav";
import { ProfileForm } from "@/components/account/ProfileForm";
import { RequireAuth } from "@/components/auth/RequireAuth";

export const metadata: Metadata = { title: "your account", robots: { index: false } };

export default function Page() {
  return (
    <div className="mx-auto max-w-3xl px-4 pt-12 sm:px-6">
      <h1 className="mb-6 text-4xl lowercase">your account</h1>
      <AccountNav current="/account" />
      <RequireAuth>
        <div>
          <ProfileForm />
        </div>
      </RequireAuth>
    </div>
  );
}
