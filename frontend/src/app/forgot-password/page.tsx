import type { Metadata } from "next";
import { AuthShell } from "@/components/auth/AuthShell";
import { ForgotForm } from "./ForgotForm";

export const metadata: Metadata = { title: "forgot password", robots: { index: false } };

export default function Page() {
  return (
    <AuthShell title="forgot your password?" subtitle="no worries — we'll email you a link to choose a new one.">
      <ForgotForm />
    </AuthShell>
  );
}
