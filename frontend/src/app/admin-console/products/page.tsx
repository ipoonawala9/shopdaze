import type { Metadata } from "next";
import { AdminLink } from "@/components/admin/AdminLink";
import { PageTitle, adminButton } from "@/components/admin/AdminUi";
import { ProductTable } from "@/components/admin/products/ProductTable";

export const metadata: Metadata = { title: "products" };

export default function ProductsPage() {
  return (
    <div className="space-y-6">
      <PageTitle meta="everything in the shop, newest edit first."
        actions={<AdminLink href="/products/new" className={adminButton("primary")}>new product</AdminLink>}>
        products
      </PageTitle>
      <ProductTable />
    </div>
  );
}
