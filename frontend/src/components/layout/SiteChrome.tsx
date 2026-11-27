"use client";

import type { ReactNode } from "react";
import { Header } from "./Header";

/** Client wrapper that owns the header's overlays (search, bag). Tasks 9–10 add them here. */
export function SiteChrome({ children }: { children: ReactNode }) {
  return (
    <>
      <Header />
      {children}
    </>
  );
}
