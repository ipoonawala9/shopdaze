"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useAdminBase } from "@/lib/admin/base";

export const ADMIN_SECTIONS = [
  { href: "", label: "overview" },
  { href: "/orders", label: "orders" },
  { href: "/products", label: "products" },
  { href: "/collections", label: "collections" },
  { href: "/exchanges", label: "exchanges" },
  { href: "/customers", label: "customers" },
  { href: "/content", label: "content" },
  { href: "/models", label: "suggestions" },
  { href: "/settings", label: "settings" },
  { href: "/admins", label: "admins" },
  { href: "/audit", label: "audit log" },
] as const;

/** The console's sections. `badges` carries attention counts (e.g. orders to pack) once screens supply them. */
export function AdminNav({ onNavigate, badges = {} }: { onNavigate?: () => void; badges?: Partial<Record<string, number>> }) {
  const base = useAdminBase();
  const pathname = usePathname() ?? "";
  // The browser shows /{base}/…; tolerate the internal spelling too in case a render sees the rewritten path.
  const here = pathname.startsWith(base) ? pathname.slice(base.length) : pathname.replace(/^\/admin-console/, "");

  return (
    <nav aria-label="console">
      <ul className="space-y-0.5">
        {ADMIN_SECTIONS.map(({ href, label }) => {
          const active = href === "" ? here === "" || here === "/" : here === href || here.startsWith(`${href}/`);
          const badge = badges[label];
          return (
            <li key={label}>
              <Link href={`${base}${href}`} onClick={onNavigate} aria-current={active ? "page" : undefined}
                className={`relative flex items-center justify-between rounded-lg px-3 py-2 text-sm lowercase transition-colors ${
                  active ? "bg-white font-medium text-ink shadow-[inset_0_0_0_1px_rgba(31,26,28,0.08)]" : "text-ink/70 hover:bg-white/60 hover:text-ink"}`}>
                {active && <span aria-hidden="true" className="absolute -left-3 top-2 bottom-2 w-0.5 rounded-full bg-ink" />}
                {label}
                {badge ? <span className="rounded-full bg-pink-deep px-1.5 text-[11px] font-semibold leading-5 text-cream tabular-nums">{badge}</span> : null}
              </Link>
            </li>
          );
        })}
      </ul>
    </nav>
  );
}
