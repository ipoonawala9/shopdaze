import type { Metadata } from "next";
import { AccountNav } from "@/components/account/AccountNav";
import { AddressList } from "@/components/account/AddressList";
import { RequireAuth } from "@/components/auth/RequireAuth";

export const metadata: Metadata = { title: "your account", robots: { index: false } };

export default function Page() {
  return (
    <div className="mx-auto max-w-3xl px-4 pt-12 sm:px-6">
      <h1 className="mb-6 text-4xl lowercase">your account</h1>
      <AccountNav current="/account/addresses" />
      <RequireAuth>
        <div>
          <AddressList />
        </div>
      </RequireAuth>
    </div>
  );
}
