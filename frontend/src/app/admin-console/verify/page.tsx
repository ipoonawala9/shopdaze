import type { Metadata } from "next";
import { AuthCard } from "@/components/admin/AuthCard";
import { VerifyForm } from "./VerifyForm";

export const metadata: Metadata = { title: "verify" };

export default function VerifyPage() {
  return (
    <AuthCard title="2-step verification" subtitle="enter the 6-digit code from your authenticator app">
      <VerifyForm />
    </AuthCard>
  );
}
