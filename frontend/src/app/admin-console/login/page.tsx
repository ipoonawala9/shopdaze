import type { Metadata } from "next";
import { AuthCard } from "@/components/admin/AuthCard";
import { LoginForm } from "./LoginForm";

export const metadata: Metadata = { title: "sign in" };

export default function LoginPage() {
  return (
    <AuthCard title="sign in" subtitle="the shop's back room. admins only.">
      <LoginForm />
    </AuthCard>
  );
}
