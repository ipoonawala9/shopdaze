"use client";

import { useEffect, useState } from "react";
import { apiFetch } from "@/lib/api";
import { recentlyViewed } from "@/lib/recently-viewed";
import type { ProductCardData, ProductPage } from "@/lib/types";
import { CardRow } from "./CardRow";

const SHOW = 8;

/** Pieces this browser looked at before this one (kept for the tab, or across visits with "accept all"). */
export function RecentlyViewed({ slug }: { slug: string }) {
  const [items, setItems] = useState<ProductCardData[]>([]);

  useEffect(() => {
    const slugs = recentlyViewed.list().filter((s) => s !== slug).slice(0, SHOW);
    if (!slugs.length) return;
    let live = true;
    apiFetch<ProductPage>(`/api/products?slugs=${encodeURIComponent(slugs.join(","))}`)
      .then((page) => live && setItems(page.items))
      .catch(() => {});
    return () => { live = false; };
  }, [slug]);

  return <CardRow title="recently viewed" products={items} className="mt-20" />;
}
