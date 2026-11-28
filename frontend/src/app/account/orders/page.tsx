import type { Metadata } from "next";
import { AccountNav } from "@/components/account/AccountNav";
import { OrderList } from "@/components/account/OrderList";
import { RequireAuth } from "@/components/auth/RequireAuth";

export const metadata: Metadata = { title: "your orders", robots: { index: false } };

export default function Page() {
  return (
    <div className="mx-auto max-w-3xl px-4 pt-12 sm:px-6">
      <h1 className="mb-6 text-4xl lowercase">your account</h1>
      <AccountNav current="/account/orders" />
      <RequireAuth>
        <OrderList />
      </RequireAuth>
    </div>
  );
}
