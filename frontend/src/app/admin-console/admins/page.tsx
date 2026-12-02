import type { Metadata } from "next";
import { AdminsScreen } from "@/components/admin/admins/AdminsScreen";

export const metadata: Metadata = { title: "admins" };

export default function AdminsPage() {
  return <AdminsScreen />;
}
