import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { connection } from "next/server";
import { Suspense } from "react";
import { AdminFrame } from "@/components/admin/AdminShell";
import { StepUpProvider } from "@/components/admin/StepUpProvider";
import { AdminBaseProvider } from "@/lib/admin/base";
import { isValidAdminPath } from "@/lib/admin/route";

export const metadata: Metadata = {
  title: { default: "dazé admin", template: "%s · dazé admin" },
  robots: { index: false, follow: false },
  referrer: "no-referrer",
};

/**
 * The private console. Reached only through `/{ADMIN_PATH}` (see `proxy.ts`), so the base path is read per request and
 * handed to client code here, never baked into a bundle. No storefront chrome, cookie banner or analytics.
 */
async function Console({ children }: { children: React.ReactNode }) {
  await connection();
  const path = process.env.ADMIN_PATH;
  if (!isValidAdminPath(path)) notFound();
  return (
    <AdminBaseProvider base={`/${path}`}>
      <StepUpProvider>
        <AdminFrame>{children}</AdminFrame>
      </StepUpProvider>
    </AdminBaseProvider>
  );
}

export default function AdminConsoleLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <Suspense fallback={<div aria-busy="true" className="min-h-dvh bg-cream" />}>
      <Console>{children}</Console>
    </Suspense>
  );
}
