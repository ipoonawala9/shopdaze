import type { Metadata } from "next";
import { HomeScreen } from "@/components/admin/content/ContentScreens";

export const metadata: Metadata = { title: "home page" };

export default function ContentHomePage() {
  return <HomeScreen />;
}
