import type { Metadata } from "next";
import { OverviewScreen } from "@/components/admin/overview/OverviewCards";

// The layout's title template only reaches child segments, and this page shares the layout's segment.
export const metadata: Metadata = { title: { absolute: "overview · dazé admin" } };

export default function OverviewPage() {
  return <OverviewScreen />;
}
