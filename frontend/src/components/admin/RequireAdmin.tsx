"use client";

import { createContext, type ReactNode, useCallback, useContext, useEffect, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import type { AdminMe } from "@/lib/admin/types";

type AdminSession = { me: AdminMe; refresh: () => Promise<void> };

const AdminMeContext = createContext<AdminSession | null>(null);

/** The signed-in admin. Only inside `RequireAdmin`. */
export function useAdminMe(): AdminSession {
  const ctx = useContext(AdminMeContext);
  if (!ctx) throw new Error("useAdminMe needs RequireAdmin");
  return ctx;
}

/** Loads `/api/admin/me` before rendering the console; a 401 goes to sign-in (through `adminFetch`). */
export function RequireAdmin({ children, fallback }: { children: ReactNode; fallback?: ReactNode }) {
  const adminFetch = useAdminFetch();
  const [me, setMe] = useState<AdminMe | null>(null);
  const [error, setError] = useState<string | null>(null);

  const refresh = useCallback(async () => {
    try {
      setMe(await adminFetch<AdminMe>("/api/admin/me"));
      setError(null);
    } catch (e) {
      if (!(e instanceof ApiError && e.status === 401)) setError("couldn't reach the shop's server — refresh to try again");
    }
  }, [adminFetch]);

  useEffect(() => {
    let live = true;
    adminFetch<AdminMe>("/api/admin/me")
      .then((m) => live && setMe(m))
      .catch((e) => live && !(e instanceof ApiError && e.status === 401) && setError("couldn't reach the shop's server — refresh to try again"));
    return () => {
      live = false;
    };
  }, [adminFetch]);

  if (error) {
    return <main id="main" className="grid min-h-dvh place-items-center p-6"><p role="alert" className="text-sm text-muted">{error}</p></main>;
  }
  if (!me) return <>{fallback ?? null}</>;
  return <AdminMeContext.Provider value={{ me, refresh }}>{children}</AdminMeContext.Provider>;
}
