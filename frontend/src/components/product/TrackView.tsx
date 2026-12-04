"use client";

import { useEffect } from "react";
import { track } from "@/lib/events";
import { recentlyViewed } from "@/lib/recently-viewed";

/** Records a product view (with consent) and adds it to recently viewed. Renders nothing. */
export function TrackView({ slug }: { slug: string }) {
  useEffect(() => {
    track("VIEW", slug);
    recentlyViewed.push(slug);
  }, [slug]);
  return null;
}
