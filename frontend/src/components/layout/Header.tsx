"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { type ReactNode, Suspense, useEffect, useState } from "react";
import { BagIcon, MenuIcon, SearchIcon, UserIcon } from "@/components/ui/Icons";
import { useMenu } from "@/lib/menu-store";
import { Logo } from "./Logo";
import { MobileMenu } from "./MobileMenu";
import { NavLinks } from "./NavLinks";

type Props = {
  onSearch?: () => void;
  onBag?: () => void;
  bagCount?: number;
  /** The "categories" item: a dropdown in the bar, an accordion in the mobile drawer. */
  categories?: ReactNode;
  drawerCategories?: ReactNode;
};

/** See-through over the home page's hero; solid everywhere else. Reads the URL, so the solid bar stands in until it's known. */
export function Header(props: Props) {
  return (
    <Suspense fallback={<HeaderBar {...props} home={false} />}>
      <HeaderWithPath {...props} />
    </Suspense>
  );
}

function HeaderWithPath(props: Props) {
  return <HeaderBar {...props} home={usePathname() === "/"} />;
}

function HeaderBar({ onSearch, onBag, bagCount = 0, categories, drawerCategories, home }: Props & { home: boolean }) {
  const [menuOpen, setMenuOpen] = useState(false);
  const [scrolled, setScrolled] = useState(false);
  const categoriesOpen = useMenu((s) => s.categoriesOpen);
  const plainTop = useMenu((s) => s.plainTop);
  const overlay = home && !plainTop && !scrolled && !categoriesOpen && !menuOpen;

  useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 8);
    onScroll();
    window.addEventListener("scroll", onScroll, { passive: true });
    return () => window.removeEventListener("scroll", onScroll);
  }, []);

  const iconBtn = "relative rounded-full p-2 transition-colors hover:bg-blush group-data-[overlay=true]/header:hover:bg-cream/20";
  const tone = overlay
    ? "bg-transparent text-cream"
    : scrolled && !categoriesOpen
      ? "bg-cream/90 text-ink shadow-[0_1px_0_var(--color-line)] backdrop-blur"
      : "bg-cream text-ink";

  return (
    <>
      <header data-overlay={overlay} className={`group/header sticky top-0 z-40 transition-[background-color,color,box-shadow] duration-300 ${tone}`}>
        <div className="mx-auto grid h-[var(--header-h)] max-w-7xl grid-cols-[1fr_auto_1fr] items-center gap-4 px-4 sm:px-6">
          <div className="flex items-center">
            <button type="button" className={`${iconBtn} lg:hidden`} aria-label="open menu" onClick={() => setMenuOpen(true)}>
              <MenuIcon />
            </button>
            <nav aria-label="main" className="hidden lg:block">
              <NavLinks categories={categories} />
            </nav>
          </div>

          <Logo />

          <div className="flex items-center justify-end gap-1">
            <button type="button" className={iconBtn} aria-label="search" onClick={onSearch}>
              <SearchIcon />
            </button>
            <Link href="/account" className={`${iconBtn} hidden sm:inline-flex`} aria-label="account">
              <UserIcon />
            </Link>
            <button type="button" className={iconBtn} aria-label={`bag, ${bagCount} ${bagCount === 1 ? "item" : "items"}`} onClick={onBag}>
              <BagIcon />
              {bagCount > 0 && (
                <span className="absolute -top-0.5 -right-0.5 grid h-4 min-w-4 place-items-center rounded-full bg-pink-deep px-1 text-[10px] font-semibold text-cream">
                  {bagCount}
                </span>
              )}
            </button>
          </div>
        </div>
      </header>
      {/* Outside <header>: a blurred bar would trap the drawer's fixed panel inside it. */}
      <MobileMenu open={menuOpen} onClose={() => setMenuOpen(false)} categories={drawerCategories} />
    </>
  );
}
