"use client";

import Link from "next/link";
import { Fragment, type ReactNode } from "react";
import { Drawer } from "@/components/ui/Drawer";
import { NAV, POLICIES, SITE } from "@/lib/site";

export function MobileMenu({ open, onClose, categories }: { open: boolean; onClose: () => void; categories?: ReactNode }) {
  return (
    <Drawer open={open} onClose={onClose} title="menu" side="left">
      <nav aria-label="mobile">
        <ul className="space-y-1">
          {NAV.map((item) => (
            <Fragment key={item.href}>
              <li>
                <Link href={item.href} onClick={onClose} className="block py-3 font-display text-2xl lowercase hover:text-pink-deep">
                  {item.label}
                </Link>
              </li>
              {item.href === "/" && (
                // the slot's links don't know about the drawer, so a click on any of them closes it here
                <li onClick={(e) => { if ((e.target as HTMLElement).closest("a")) onClose(); }}>{categories}</li>
              )}
            </Fragment>
          ))}
          <li>
            <Link href="/account" onClick={onClose} className="block py-3 font-display text-2xl lowercase hover:text-pink-deep">account</Link>
          </li>
        </ul>
      </nav>
      <ul className="mt-8 space-y-2 border-t border-line pt-6 text-sm lowercase text-muted">
        {POLICIES.map((p) => (
          <li key={p.href}><Link href={p.href} onClick={onClose} className="hover:text-ink">{p.label}</Link></li>
        ))}
        <li><a href={`mailto:${SITE.email}`} className="hover:text-ink">{SITE.email}</a></li>
      </ul>
    </Drawer>
  );
}
