"use client";

import { createContext, type ReactNode, useCallback, useContext, useEffect, useMemo, useState } from "react";
import { ApiError, apiFetch } from "@/lib/api";
import type { Me } from "@/lib/auth";

type AuthState = { me: Me | null; loading: boolean; refresh: () => Promise<void>; logout: (redirectTo?: string) => Promise<void> };

export const AuthContext = createContext<AuthState>({ me: null, loading: false, refresh: async () => {}, logout: async () => {} });

export function useAuth() {
  return useContext(AuthContext);
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [me, setMe] = useState<Me | null>(null);
  const [loading, setLoading] = useState(true);

  const refresh = useCallback(async () => {
    try {
      setMe(await apiFetch<Me>("/api/account/me"));
    } catch (e) {
      if (!(e instanceof ApiError && e.status === 401)) console.warn("could not load account");
      setMe(null);
    } finally {
      setLoading(false);
    }
  }, []);

  /** Ends the session. With a destination, does a full page load so no signed-in state survives in memory. */
  const logout = useCallback(async (redirectTo?: string) => {
    await apiFetch("/api/auth/logout", { method: "POST" }).catch(() => {});
    if (redirectTo) {
      window.location.assign(redirectTo);
      return;
    }
    setMe(null);
  }, []);

  useEffect(() => {
    let cancelled = false;
    apiFetch<Me>("/api/account/me")
      .then((m) => !cancelled && setMe(m))
      .catch(() => !cancelled && setMe(null))
      .finally(() => !cancelled && setLoading(false));
    return () => {
      cancelled = true;
    };
  }, []);

  const value = useMemo(() => ({ me, loading, refresh, logout }), [me, loading, refresh, logout]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
