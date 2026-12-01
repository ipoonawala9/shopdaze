"use client";

import { createContext, type ReactNode, useContext } from "react";

/** The console's public base path, `/{ADMIN_PATH}`. Only the console's own pages ever receive it. */
const AdminBaseContext = createContext<string | null>(null);

export function AdminBaseProvider({ base, children }: { base: string; children: ReactNode }) {
  return <AdminBaseContext.Provider value={base}>{children}</AdminBaseContext.Provider>;
}

/** Links inside the console are built from this, never from `/admin-console`, which is always a 404 from outside. */
export function useAdminBase(): string {
  const base = useContext(AdminBaseContext);
  if (base === null) throw new Error("useAdminBase needs an AdminBaseProvider");
  return base;
}
