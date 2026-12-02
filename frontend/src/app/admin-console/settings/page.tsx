import type { Metadata } from "next";
import { SettingsScreen } from "@/components/admin/settings/SettingsScreen";

export const metadata: Metadata = { title: "settings" };

export default function SettingsPage() {
  return <SettingsScreen />;
}
