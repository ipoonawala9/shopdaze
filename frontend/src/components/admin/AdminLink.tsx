"use client";

import Link from "next/link";
import type { ComponentProps } from "react";
import { useAdminBase } from "@/lib/admin/base";

/** A link inside the console: `href` is relative to the console's base path ("/products/new"). */
export function AdminLink({ href, ...props }: Omit<ComponentProps<typeof Link>, "href"> & { href: string }) {
  const base = useAdminBase();
  return <Link href={`${base}${href}`} {...props} />;
}
