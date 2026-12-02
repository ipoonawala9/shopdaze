import type { Metadata } from "next";
import { ContentScreen } from "@/components/admin/content/ContentScreens";

export const metadata: Metadata = { title: "content" };

export default function ContentPage() {
  return <ContentScreen />;
}
