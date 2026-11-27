import Link from "next/link";
import { type ProductFilters, toSearchParams } from "@/lib/filters";

export function Pagination({ basePath, filters, page, pageSize, total, extra = {} }: { basePath: string; filters: ProductFilters; page: number; pageSize: number; total: number; extra?: Record<string, string> }) {
  const pages = Math.ceil(total / pageSize);
  if (pages <= 1) return null;
  const href = (p: number) => {
    const sp = toSearchParams({ ...filters, page: p });
    for (const [k, v] of Object.entries(extra)) sp.set(k, v);
    const qs = sp.toString();
    return qs ? `${basePath}?${qs}` : basePath;
  };
  return (
    <nav aria-label="pages" className="mt-12 flex items-center justify-center gap-4 text-sm lowercase">
      {page > 0 ? <Link href={href(page - 1)} className="rounded-full border border-line px-5 py-2 hover:border-ink">previous</Link> : <span />}
      <span className="text-muted">page {page + 1} of {pages}</span>
      {page < pages - 1 ? <Link href={href(page + 1)} className="rounded-full border border-line px-5 py-2 hover:border-ink">next</Link> : <span />}
    </nav>
  );
}
