"use client";

import { useEffect, useState } from "react";
import { CardRow } from "@/components/product/CardRow";
import { Section } from "@/components/ui/Section";
import { GridSkeleton } from "@/components/ui/Skeletons";
import { apiFetch } from "@/lib/api";
import { recentlyViewed } from "@/lib/recently-viewed";
import type { ForYou } from "@/lib/types";

/**
 * The home page's personal row, built from what this browser viewed recently (and the shopper's own history when
 * signed in). Fetched after the page loads so the cached home page stays the same for everyone.
 */
export function PickedForYou() {
  const [state, setState] = useState<ForYou | "loading" | "hidden">("loading");

  useEffect(() => {
    let live = true;
    const recent = recentlyViewed.list();
    const query = recent.length ? `?recent=${encodeURIComponent(recent.join(","))}` : "";
    apiFetch<ForYou>(`/api/recommendations/for-you${query}`)
      .then((r) => live && setState(r.items.length ? r : "hidden"))
      .catch(() => live && setState("hidden"));
    return () => { live = false; };
  }, []);

  if (state === "hidden") return null;
  if (state === "loading") {
    return <Section><div aria-hidden="true" className="mb-6 h-8 w-48 animate-pulse rounded bg-blush" /><GridSkeleton count={4} /></Section>;
  }
  return (
    <Section>
      <CardRow title={state.reason} products={state.items.slice(0, 4)} />
    </Section>
  );
}
