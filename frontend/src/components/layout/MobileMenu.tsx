"use client";

import Link from "next/link";
import { Drawer } from "@/components/ui/Drawer";
import { NAV, POLICIES, SITE } from "@/lib/site";

export function MobileMenu({ open, onClose }: { open: boolean; onClose: () => void }) {
  return (
    <Drawer open={open} onClose={onClose} title="menu" side="left">
      <nav aria-label="mobile">
        <ul className="space-y-1">
          {NAV.map((item) => (
            <li key={item.href}>
              <Link href={item.href} onClick={onClose} className="block py-3 font-display text-2xl lowercase hover:text-pink-deep">
                {item.label}
              </Link>
            </li>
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
