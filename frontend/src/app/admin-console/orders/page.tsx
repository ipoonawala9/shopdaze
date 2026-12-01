import type { Metadata } from "next";
import { OrdersScreen } from "@/components/admin/orders/OrderTable";

export const metadata: Metadata = { title: "orders" };

export default function OrdersPage() {
  return <OrdersScreen />;
}
