"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { Suspense } from "react";
import { NAV } from "@/lib/site";

const base =
  "relative py-1 transition-colors hover:text-pink-deep after:absolute after:inset-x-0 after:-bottom-0.5 after:h-px after:origin-left after:bg-pink-deep after:transition-transform after:duration-300";

function Links({ pathname }: { pathname: string | null }) {
  return (
    <ul className="flex items-center gap-5 whitespace-nowrap text-sm lowercase xl:gap-6">
      {NAV.map((item) => {
        const active = pathname !== null && (item.href === "/shop" ? pathname === "/shop" : pathname.startsWith(item.href));
        return (
          <li key={item.href}>
            <Link href={item.href} aria-current={active ? "page" : undefined}
              className={`${base} ${active ? "text-pink-deep after:scale-x-100" : "after:scale-x-0 hover:after:scale-x-100"}`}>
              {item.label}
            </Link>
          </li>
        );
      })}
    </ul>
  );
}

function ActiveLinks() {
  return <Links pathname={usePathname()} />;
}

/** Desktop nav. The active-page underline reads the URL, so it streams in; the plain links render first. */
export function NavLinks() {
  return (
    <Suspense fallback={<Links pathname={null} />}>
      <ActiveLinks />
    </Suspense>
  );
}
