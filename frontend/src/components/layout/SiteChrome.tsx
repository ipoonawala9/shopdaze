"use client";

import { type ReactNode, useEffect, useState } from "react";
import { CartDrawer } from "@/components/cart/CartDrawer";
import { SearchOverlay } from "@/components/search/SearchOverlay";
import { useBagDrawer, useCart } from "@/lib/cart-store";
import { Header } from "./Header";

/** Client wrapper that owns the header's overlays: search and the bag drawer. */
export function SiteChrome({ children, categories, drawerCategories }: { children: ReactNode; categories?: ReactNode; drawerCategories?: ReactNode }) {
  const [searchOpen, setSearchOpen] = useState(false);
  const bagOpen = useBagDrawer((s) => s.open);
  const setBagOpen = useBagDrawer((s) => s.setOpen);
  const bagCount = useCart((s) => s.items.reduce((n, i) => n + i.qty, 0));

  useEffect(() => {
    // The bag lives in localStorage; load it after hydration so server and client HTML match.
    void useCart.persist.rehydrate();
  }, []);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement;
      const typing = target.isContentEditable || ["INPUT", "TEXTAREA", "SELECT"].includes(target.tagName);
      if (e.key === "/" && !typing) {
        e.preventDefault();
        setSearchOpen(true);
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  return (
    <>
      <Header onSearch={() => setSearchOpen(true)} onBag={() => setBagOpen(true)} bagCount={bagCount} categories={categories} drawerCategories={drawerCategories} />
      {children}
      <SearchOverlay open={searchOpen} onClose={() => setSearchOpen(false)} />
      <CartDrawer open={bagOpen} onClose={() => setBagOpen(false)} />
    </>
  );
}
