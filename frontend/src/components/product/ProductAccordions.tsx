import Link from "next/link";
import { Accordion } from "@/components/ui/Accordion";
import type { ProductDetail } from "@/lib/types";

export function ProductAccordions({ product }: { product: ProductDetail }) {
  return (
    <Accordion
      items={[
        { title: "description", content: product.description, open: true },
        { title: "fabric & care", content: product.fabricCare },
        { title: "size & fit", content: product.sizeFit },
        {
          title: "shipping & exchanges",
          content: (
            <>
              delivered in 7–15 business days, standard or express. no returns; size exchanges within 48 hours of delivery.{" "}
              <Link href="/policies/shipping" className="underline">shipping</Link> ·{" "}
              <Link href="/policies/returns-exchanges" className="underline">exchanges</Link>
            </>
          ),
        },
      ]}
    />
  );
}
