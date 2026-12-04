import type { Metadata } from "next";
import { ModelRuns } from "@/components/admin/models/ModelRuns";

export const metadata: Metadata = { title: "suggestions" };

export default function ModelsPage() {
  return <ModelRuns />;
}
