"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { Fragment, type ReactNode, Suspense } from "react";
import { NAV } from "@/lib/site";

const base =
  "relative py-1 transition-colors hover:text-pink-deep group-data-[overlay=true]/header:hover:text-pink after:absolute after:inset-x-0 after:-bottom-0.5 after:h-px after:origin-left after:bg-current after:transition-transform after:duration-300";

function Links({ pathname, categories }: { pathname: string | null; categories: ReactNode }) {
  return (
    <ul className="flex items-center gap-6 whitespace-nowrap text-sm lowercase xl:gap-8">
      {NAV.map((item) => {
        const active = pathname !== null && (item.href === "/" ? pathname === "/" : pathname.startsWith(item.href));
        return (
          <Fragment key={item.href}>
            <li>
              <Link href={item.href} aria-current={active ? "page" : undefined}
                className={`${base} ${active ? "text-pink-deep after:scale-x-100 group-data-[overlay=true]/header:text-cream" : "after:scale-x-0 hover:after:scale-x-100"}`}>
                {item.label}
              </Link>
            </li>
            {item.href === "/" && <li>{categories}</li>}
          </Fragment>
        );
      })}
    </ul>
  );
}

function ActiveLinks({ categories }: { categories: ReactNode }) {
  return <Links pathname={usePathname()} categories={categories} />;
}

/** Desktop nav. The active-page underline reads the URL, so it streams in; the plain links render first. */
export function NavLinks({ categories }: { categories: ReactNode }) {
  return (
    <Suspense fallback={<Links pathname={null} categories={categories} />}>
      <ActiveLinks categories={categories} />
    </Suspense>
  );
}
