import type { Metadata } from "next";
import { NewProductScreen } from "@/components/admin/products/ProductScreen";

export const metadata: Metadata = { title: "new product" };

export default function NewProductPage() {
  return <NewProductScreen />;
}
