"use client";

import { useRouter } from "next/navigation";
import { useMemo } from "react";
import { ApiError, apiFetch } from "@/lib/api";
import { useStepUp } from "@/components/admin/StepUpProvider";
import { useAdminBase } from "./base";

type ApiInit = Parameters<typeof apiFetch>[1];

export type AdminFetch = <T>(path: string, init?: ApiInit) => Promise<T>;

type Deps = {
  /** A signed-out (or timed-out) session: go back to the console's sign-in. */
  onUnauthorised: () => void;
  /** Asks for the password or a code; true once confirmed, false if cancelled. */
  requestStepUp: () => Promise<boolean>;
};

const isAuthRoute = (path: string) => path.startsWith("/api/admin/auth/");
const needsStepUp = (e: unknown): e is ApiError => e instanceof ApiError && e.status === 403 && e.body?.code === "STEP_UP_REQUIRED";

const ME = "/api/admin/me";

/**
 * `apiFetch` for the console: a 401 outside the sign-in routes sends the admin to sign in again, and a 403
 * `STEP_UP_REQUIRED` asks for the password or a code and then retries the request once. Any other 403 may mean the
 * session isn't an admin's any more (signed in on the shop in another tab, or 2-step verification not finished):
 * `/api/admin/me` says, and if that's refused too it's back to sign-in.
 */
export function createAdminFetch({ onUnauthorised, requestStepUp }: Deps): AdminFetch {
  async function call<T>(path: string, init?: ApiInit): Promise<T> {
    try {
      return await apiFetch<T>(path, init);
    } catch (e) {
      if (e instanceof ApiError && !isAuthRoute(path)) {
        if (e.status === 401 || (path === ME && e.status === 403 && !needsStepUp(e))) onUnauthorised();
        else if (e.status === 403 && !needsStepUp(e)) void recheck();
      }
      throw e;
    }
  }

  async function recheck() {
    try {
      await apiFetch(ME);
    } catch (e) {
      if (e instanceof ApiError && (e.status === 401 || e.status === 403)) onUnauthorised();
    }
  }

  return async function adminFetch<T>(path: string, init?: ApiInit): Promise<T> {
    try {
      return await call<T>(path, init);
    } catch (e) {
      if (!needsStepUp(e)) throw e;
      if (!(await requestStepUp())) throw e;
      return call<T>(path, init); // once only: a second refusal reaches the caller
    }
  };
}

/** `adminFetch` wired to the router, the console's base path and the step-up dialog. */
export function useAdminFetch(): AdminFetch {
  const router = useRouter();
  const base = useAdminBase();
  const { request } = useStepUp();
  return useMemo(
    () => createAdminFetch({ onUnauthorised: () => router.replace(`${base}/login`), requestStepUp: request }),
    [router, base, request],
  );
}
