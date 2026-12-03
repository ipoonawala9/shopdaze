"use client";

import Image from "next/image";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { type FocusEvent, type PointerEvent, useEffect, useId, useRef, useState } from "react";
import { useMenu } from "@/lib/menu-store";
import type { Category } from "@/lib/types";

const CLOSE_DELAY_MS = 300;

type Props = { categories: Category[]; variant: "bar" | "drawer" };

/** "categories": a dropdown under the header on desktop, an accordion in the mobile drawer. */
export function CategoriesMenu({ categories, variant }: Props) {
  const stocked = categories.filter((c) => c.productCount > 0);
  return variant === "bar" ? <BarMenu categories={stocked} /> : <DrawerMenu categories={stocked} />;
}

function Chevron({ open }: { open: boolean }) {
  return (
    <svg aria-hidden="true" width="10" height="10" viewBox="0 0 10 10" fill="none" stroke="currentColor" strokeWidth="1.5"
      strokeLinecap="round" strokeLinejoin="round" className={`transition-transform duration-200 ${open ? "rotate-180" : ""}`}>
      <path d="m2 3.5 3 3 3-3" />
    </svg>
  );
}

function BarMenu({ categories }: { categories: Category[] }) {
  const open = useMenu((s) => s.categoriesOpen);
  const setOpen = useMenu((s) => s.setCategoriesOpen);
  const pathname = usePathname();
  const root = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const closing = useRef<number | undefined>(undefined);
  const openedByHover = useRef(false);
  const panelId = useId();
  const tiles = categories.filter((c) => c.imageUrl).slice(0, 2);

  const stay = () => window.clearTimeout(closing.current);

  useEffect(() => {
    setOpen(false);
    return () => {
      window.clearTimeout(closing.current);
      setOpen(false);
    };
  }, [pathname, setOpen]);

  // Taps and clicks elsewhere don't always move focus, and a hover-opened panel has none, so both are watched for here.
  useEffect(() => {
    if (!open) return;
    const onPointerDown = (e: Event) => {
      if (!root.current?.contains(e.target as Node)) setOpen(false);
    };
    const onKeyDown = (e: globalThis.KeyboardEvent) => {
      if (e.key !== "Escape") return;
      if (root.current?.contains(document.activeElement)) button.current?.focus();
      setOpen(false);
    };
    document.addEventListener("pointerdown", onPointerDown);
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("pointerdown", onPointerDown);
      document.removeEventListener("keydown", onKeyDown);
    };
  }, [open, setOpen]);

  const onEnter = (e: PointerEvent) => {
    if (e.pointerType !== "mouse") return;
    stay();
    if (!open) {
      openedByHover.current = true;
      setOpen(true);
    }
  };
  const onLeave = (e: PointerEvent) => {
    if (e.pointerType !== "mouse") return;
    stay();
    closing.current = window.setTimeout(() => setOpen(false), CLOSE_DELAY_MS);
  };
  const onClick = () => {
    stay();
    // A mouse click lands right after its own hover opened the panel; that click shouldn't shut it.
    if (open && openedByHover.current) openedByHover.current = false;
    else setOpen(!open);
  };
  const onBlur = (e: FocusEvent<HTMLElement>) => {
    const to = e.relatedTarget as Node | null;
    if (to && !e.currentTarget.contains(to)) setOpen(false);
  };
  const close = () => setOpen(false);

  return (
    // As tall as the header, so there's no gap to cross on the way down to the panel.
    <div ref={root} onBlur={onBlur} onPointerEnter={onEnter} onPointerLeave={onLeave} className="h-[var(--header-h)]">
      <button ref={button} type="button" aria-expanded={open} aria-controls={panelId} onClick={onClick}
        className="flex h-full items-center gap-1.5 lowercase transition-colors hover:text-pink-deep group-data-[overlay=true]/header:hover:text-pink">
        categories <Chevron open={open} />
      </button>
      {open && (
        <div id={panelId} role="region" aria-label="categories"
          className="absolute inset-x-0 top-full border-t border-line bg-cream text-ink shadow-[0_24px_40px_-24px_rgb(31_26_28/0.25)]">
          <div className="mx-auto grid max-w-7xl grid-cols-[14rem_1fr] gap-10 px-6 py-8">
            <ul className="space-y-1 text-base">
              <li><PanelLink href="/shop" onClick={close}>shop all</PanelLink></li>
              {categories.map((c) => (
                <li key={c.slug}><PanelLink href={`/shop/${c.slug}`} onClick={close}>{c.name}</PanelLink></li>
              ))}
              <li className="pt-3 text-sm text-muted"><PanelLink href="/categories" onClick={close}>see all categories</PanelLink></li>
            </ul>
            {tiles.length > 0 && (
              <ul className="grid grid-cols-2 gap-4">
                {tiles.map((c) => (
                  <li key={c.slug}>
                    <Link href={`/shop/${c.slug}`} onClick={close} className="group/tile relative block aspect-[16/10] overflow-hidden rounded-2xl bg-blush">
                      <Image src={c.imageUrl!} alt="" fill sizes="30vw" className="object-cover transition-transform duration-700 ease-[var(--ease-soft)] group-hover/tile:scale-105" />
                      <span className="absolute inset-0 bg-gradient-to-t from-ink/55 to-transparent" />
                      <span className="absolute bottom-3 left-4 font-display text-2xl lowercase text-cream">{c.name}</span>
                    </Link>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>
      )}
    </div>
  );
}

function PanelLink({ href, onClick, children }: { href: string; onClick: () => void; children: string }) {
  return (
    <Link href={href} onClick={onClick} className="inline-block py-1 lowercase transition-colors hover:text-pink-deep">{children}</Link>
  );
}

function DrawerMenu({ categories }: { categories: Category[] }) {
  const [open, setOpen] = useState(false);
  const id = useId();
  const link = "block py-2 text-lg lowercase text-ink/80 hover:text-pink-deep";
  return (
    <div>
      <button type="button" aria-expanded={open} aria-controls={id} onClick={() => setOpen(!open)}
        className="flex w-full items-center justify-between py-3 font-display text-2xl lowercase hover:text-pink-deep">
        categories <Chevron open={open} />
      </button>
      {open && (
        <ul id={id} className="mb-2 border-l border-line pl-4">
          <li><Link href="/shop" className={link}>shop all</Link></li>
          {categories.map((c) => <li key={c.slug}><Link href={`/shop/${c.slug}`} className={link}>{c.name}</Link></li>)}
          <li><Link href="/categories" className={`${link} text-muted`}>see all categories</Link></li>
        </ul>
      )}
    </div>
  );
}
