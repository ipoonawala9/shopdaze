import type { Metadata } from "next";
import { Suspense } from "react";
import { AuditScreen } from "@/components/admin/audit/AuditTable";

export const metadata: Metadata = { title: "audit log" };

// The filters live in the address, so the screen reads the request's query.
export default function AuditPage() {
  return (
    <Suspense fallback={<div aria-busy="true" className="h-64 animate-pulse rounded-xl bg-ink/5" />}>
      <AuditScreen />
    </Suspense>
  );
}
