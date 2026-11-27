import type { Metadata } from "next";
import { Suspense } from "react";
import { AuthShell } from "@/components/auth/AuthShell";
import { VerifyEmail } from "./VerifyEmail";

export const metadata: Metadata = { title: "confirm your email", robots: { index: false }, referrer: "no-referrer" };

export default function Page() {
  return (
    <AuthShell title="confirm your email">
      <Suspense>
        <VerifyEmail />
      </Suspense>
    </AuthShell>
  );
}
