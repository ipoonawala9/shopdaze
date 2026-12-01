import { headers } from "next/headers";
import { notFound } from "next/navigation";
import type { ReactNode } from "react";
import { AdminFrame } from "@/components/admin/AdminShell";
import { StepUpProvider } from "@/components/admin/StepUpProvider";
import { AdminBaseProvider } from "@/lib/admin/base";
import { ADMIN_GATE_HEADER, gateMatches } from "@/lib/admin/gate";

/**
 * Renders the console only for a request the proxy rewrote from the secret path (it carries the gate header, which
 * only the server can compute). Anything else that reaches `/admin-console` is a 404 and never sees `ADMIN_PATH`.
 * Reads the request, so it sits inside a Suspense boundary.
 */
export async function AdminGate({ children }: { children: ReactNode }) {
  const gate = (await headers()).get(ADMIN_GATE_HEADER);
  const adminPath = process.env.ADMIN_PATH;
  if (!gateMatches(gate, adminPath, process.env.PROXY_SECRET) || !adminPath) notFound();
  return (
    <AdminBaseProvider base={`/${adminPath}`}>
      <StepUpProvider>
        <AdminFrame>{children}</AdminFrame>
      </StepUpProvider>
    </AdminBaseProvider>
  );
}
