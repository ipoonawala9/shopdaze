"use client";

import { useEffect, useState } from "react";
import { apiFetch } from "@/lib/api";
import type { Suggestion } from "@/lib/types";

/** Debounced suggestions (200 ms). Fewer than 2 characters shows nothing. */
export function useSuggestions(query: string) {
  const [results, setResults] = useState<{ q: string; items: Suggestion[] }>({ q: "", items: [] });
  const q = query.trim();

  useEffect(() => {
    if (q.length < 2) return;
    let cancelled = false;
    const timer = setTimeout(() => {
      apiFetch<Suggestion[]>(`/api/search/suggest?q=${encodeURIComponent(q)}`)
        .then((items) => !cancelled && setResults({ q, items }))
        .catch(() => !cancelled && setResults({ q, items: [] }));
    }, 200);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [q]);

  // While a new query is loading, keep showing the previous results rather than flashing empty.
  return q.length < 2 ? [] : results.items;
}
