import type { Metadata } from "next";
import { RequireAuth } from "@/components/auth/RequireAuth";
import { CheckoutFlow } from "@/components/checkout/CheckoutFlow";

export const metadata: Metadata = { title: "checkout", robots: { index: false } };

export default function CheckoutPage() {
  return (
    <div className="mx-auto max-w-6xl px-4 pt-10 sm:px-6">
      <h1 className="mb-8 text-4xl lowercase sm:text-5xl">checkout</h1>
      <RequireAuth>
        <CheckoutFlow />
      </RequireAuth>
    </div>
  );
}
