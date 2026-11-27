import { parseFilters, toApiQuery } from "@/lib/filters";
import { serverFetch } from "@/lib/server-api";
import type { ProductPage } from "@/lib/types";
import { FilterBar } from "./FilterBar";
import { Pagination } from "./Pagination";
import { ProductGrid } from "./ProductGrid";

type SP = Record<string, string | string[] | undefined>;

export function toURLSearchParams(sp: SP): URLSearchParams {
  const out = new URLSearchParams();
  for (const [k, v] of Object.entries(sp)) {
    if (Array.isArray(v)) v.forEach((x) => out.append(k, x));
    else if (v !== undefined) out.set(k, v);
  }
  return out;
}

/** Filterable product listing. Rendered inside <Suspense> because it reads the URL. */
export async function ShopResults({ searchParams, basePath, category, collection, q }: { searchParams: Promise<SP>; basePath: string; category?: string; collection?: string; q?: string }) {
  const filters = parseFilters(toURLSearchParams(await searchParams));
  const page = await serverFetch<ProductPage>(`/api/products?${toApiQuery(filters, { category, collection, q })}`);
  return (
    <>
      <FilterBar facets={page.facets} filters={filters} total={page.total} />
      {page.items.length === 0 ? (
        <div className="py-20 text-center">
          <p className="font-display text-2xl lowercase">nothing matches those filters</p>
          <p className="mt-2 text-sm text-muted">try removing a size or colour.</p>
        </div>
      ) : (
        <ProductGrid products={page.items} />
      )}
      <Pagination basePath={basePath} filters={filters} page={page.page} pageSize={page.pageSize} total={page.total} extra={q ? { q } : {}} />
    </>
  );
}
