import type { Metadata } from "next";
import { PageTitle } from "@/components/admin/AdminUi";

// The layout's title template only reaches child segments, and this page shares the layout's segment.
export const metadata: Metadata = { title: { absolute: "overview · dazé admin" } };

/** Placeholder until the overview screen lands (Task 11/12). */
export default function OverviewPage() {
  return (
    <PageTitle meta="sales, orders to pack and stock at a glance — coming next.">overview</PageTitle>
  );
}
