"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect, useState } from "react";
import { BagIcon, MenuIcon, SearchIcon, UserIcon } from "@/components/ui/Icons";
import { NAV } from "@/lib/site";
import { Logo } from "./Logo";
import { MobileMenu } from "./MobileMenu";

export function Header({ onSearch, onBag, bagCount = 0 }: { onSearch?: () => void; onBag?: () => void; bagCount?: number }) {
  const pathname = usePathname();
  const [menuOpen, setMenuOpen] = useState(false);
  const [scrolled, setScrolled] = useState(false);

  useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 8);
    onScroll();
    window.addEventListener("scroll", onScroll, { passive: true });
    return () => window.removeEventListener("scroll", onScroll);
  }, []);

  const iconBtn = "relative rounded-full p-2 transition-colors hover:bg-blush";

  return (
    <header className={`sticky top-0 z-40 transition-[background-color,box-shadow] duration-300 ${scrolled ? "bg-cream/90 shadow-[0_1px_0_var(--color-line)] backdrop-blur" : "bg-cream"}`}>
      <div className="mx-auto grid max-w-7xl grid-cols-[1fr_auto_1fr] items-center gap-4 px-4 py-3 sm:px-6">
        <div className="flex items-center">
          <button type="button" className={`${iconBtn} lg:hidden`} aria-label="open menu" onClick={() => setMenuOpen(true)}>
            <MenuIcon />
          </button>
          <nav aria-label="main" className="hidden lg:block">
            <ul className="flex items-center gap-6 text-sm lowercase">
              {NAV.map((item) => {
                const active = item.href === "/shop" ? pathname === "/shop" : pathname.startsWith(item.href);
                return (
                  <li key={item.href}>
                    <Link
                      href={item.href}
                      aria-current={active ? "page" : undefined}
                      className={`relative py-1 transition-colors hover:text-pink-deep after:absolute after:inset-x-0 after:-bottom-0.5 after:h-px after:origin-left after:bg-pink-deep after:transition-transform after:duration-300 ${active ? "text-pink-deep after:scale-x-100" : "after:scale-x-0 hover:after:scale-x-100"}`}
                    >
                      {item.label}
                    </Link>
                  </li>
                );
              })}
            </ul>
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
      <MobileMenu open={menuOpen} onClose={() => setMenuOpen(false)} />
    </header>
  );
}
