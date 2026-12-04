import { serverFetch } from "@/lib/server-api";
import type { ProductRecommendations } from "@/lib/types";
import { CardRow } from "./CardRow";

/** "complete the look" and "you may also like" under a product. A failed load hides the rows, never the page. */
export async function RecommendationRows({ slug }: { slug: string }) {
  let recs: ProductRecommendations;
  try {
    recs = await serverFetch<ProductRecommendations>(`/api/products/${encodeURIComponent(slug)}/recommendations`);
  } catch {
    return null;
  }
  return (
    <>
      <CardRow title="complete the look" products={recs.completeTheLook} className="mt-20" />
      <CardRow title="you may also like" products={recs.youMayAlsoLike} className="mt-20" />
    </>
  );
}
