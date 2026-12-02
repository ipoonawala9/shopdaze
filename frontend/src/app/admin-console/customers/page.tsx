import type { Metadata } from "next";
import { CustomersScreen } from "@/components/admin/customers/CustomerTable";

export const metadata: Metadata = { title: "customers" };

export default function CustomersPage() {
  return <CustomersScreen />;
}
