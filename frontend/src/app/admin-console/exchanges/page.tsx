import type { Metadata } from "next";
import { PageTitle } from "@/components/admin/AdminUi";
import { ExchangeQueue } from "@/components/admin/exchanges/ExchangeQueue";

export const metadata: Metadata = { title: "exchanges" };

export default function ExchangesPage() {
  return (
    <div className="space-y-6">
      <PageTitle meta="size swaps customers asked for. requests wait oldest first.">exchanges</PageTitle>
      <ExchangeQueue />
    </div>
  );
}
