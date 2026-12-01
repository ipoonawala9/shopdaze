import type { Metadata } from "next";
import { Suspense } from "react";
import { AdminGate } from "./AdminGate";

export const metadata: Metadata = {
  title: { default: "dazé admin", template: "%s · dazé admin" },
  robots: { index: false, follow: false },
  referrer: "no-referrer",
};

/**
 * The private console. Reached only through `/{ADMIN_PATH}` (see `proxy.ts`); `AdminGate` checks the proxy's gate
 * header per request before handing the base path to client code. No storefront chrome, cookie banner or analytics.
 */
export default function AdminConsoleLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <Suspense fallback={<div aria-busy="true" className="min-h-dvh bg-cream" />}>
      <AdminGate>{children}</AdminGate>
    </Suspense>
  );
}
