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

/**
 * `apiFetch` for the console: a 401 outside the sign-in routes sends the admin to sign in again, and a 403
 * `STEP_UP_REQUIRED` asks for the password or a code and then retries the request once.
 */
export function createAdminFetch({ onUnauthorised, requestStepUp }: Deps): AdminFetch {
  async function call<T>(path: string, init?: ApiInit): Promise<T> {
    try {
      return await apiFetch<T>(path, init);
    } catch (e) {
      if (e instanceof ApiError && e.status === 401 && !isAuthRoute(path)) onUnauthorised();
      throw e;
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
