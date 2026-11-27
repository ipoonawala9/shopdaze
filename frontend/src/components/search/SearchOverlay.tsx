"use client";

import { AnimatePresence, motion } from "framer-motion";
import Image from "next/image";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { type FormEvent, useRef, useState } from "react";
import { CloseIcon, SearchIcon } from "@/components/ui/Icons";
import { useFocusTrap } from "@/components/ui/useFocusTrap";
import { formatPaise } from "@/lib/format";
import { useSuggestions } from "./useSuggestions";

const POPULAR = ["sets", "mini dress", "stripes", "white"];

export function SearchOverlay({ open, onClose }: { open: boolean; onClose: () => void }) {
  const panel = useRef<HTMLDivElement>(null);
  const router = useRouter();
  const [query, setQuery] = useState("");
  const suggestions = useSuggestions(query);
  useFocusTrap(panel, open, onClose);

  function submit(e: FormEvent) {
    e.preventDefault();
    const q = query.trim();
    if (!q) return;
    onClose();
    router.push(`/search?${new URLSearchParams({ q }).toString()}`);
  }

  return (
    <AnimatePresence>
      {open && (
        <div className="fixed inset-0 z-50">
          <motion.div className="absolute inset-0 bg-ink/40" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} onClick={onClose} />
          <motion.div
            ref={panel} role="dialog" aria-modal="true" aria-label="search" tabIndex={-1}
            className="absolute inset-x-0 top-0 max-h-[85vh] overflow-y-auto bg-cream px-4 pb-8 pt-5 shadow-2xl sm:px-6"
            initial={{ y: "-100%" }} animate={{ y: 0 }} exit={{ y: "-100%" }} transition={{ duration: 0.35, ease: [0.22, 1, 0.36, 1] }}
          >
            <div className="mx-auto max-w-3xl">
              <form onSubmit={submit} role="search" className="flex items-center gap-3 border-b border-ink pb-3">
                <SearchIcon />
                <input
                  type="search" aria-label="search products" value={query} onChange={(e) => setQuery(e.target.value)}
                  placeholder="search for lemonade, stripes, white dress…" maxLength={100}
                  className="min-w-0 flex-1 bg-transparent font-display text-xl lowercase outline-none placeholder:text-muted/70 sm:text-2xl [&::-webkit-search-cancel-button]:appearance-none"
                />
                <button type="button" onClick={onClose} aria-label="close search" className="rounded-full p-2 hover:bg-blush"><CloseIcon /></button>
              </form>

              {suggestions.length > 0 ? (
                <ul className="mt-5 divide-y divide-line">
                  {suggestions.map((s) => (
                    <li key={s.slug}>
                      <Link href={`/products/${s.slug}`} onClick={onClose} className="flex items-center gap-4 py-3 hover:text-pink-deep">
                        <span className="relative h-16 w-12 shrink-0 overflow-hidden rounded-lg bg-blush">
                          {s.image && <Image src={s.image} alt="" fill sizes="48px" className="object-cover" />}
                        </span>
                        <span className="flex-1 text-sm lowercase">{s.name}</span>
                        <span className="text-sm">{formatPaise(s.salePrice)}</span>
                      </Link>
                    </li>
                  ))}
                </ul>
              ) : (
                <div className="mt-6">
                  <p className="text-xs lowercase text-muted">popular</p>
                  <div className="mt-2 flex flex-wrap gap-2">
                    {POPULAR.map((term) => (
                      <button key={term} type="button" onClick={() => setQuery(term)} className="rounded-full border border-line px-4 py-1.5 text-sm lowercase hover:border-ink">
                        {term}
                      </button>
                    ))}
                  </div>
                </div>
              )}
            </div>
          </motion.div>
        </div>
      )}
    </AnimatePresence>
  );
}
