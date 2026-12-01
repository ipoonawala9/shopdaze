import type { Metadata } from "next";
import { CollectionsScreen } from "@/components/admin/products/CollectionsScreen";

export const metadata: Metadata = { title: "collections" };

export default function CollectionsPage() {
  return <CollectionsScreen />;
}
