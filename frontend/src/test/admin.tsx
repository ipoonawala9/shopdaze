import { render } from "@testing-library/react";
import type { ReactNode } from "react";
import { vi } from "vitest";
import { StepUpProvider } from "@/components/admin/StepUpProvider";
import { AdminBaseProvider } from "@/lib/admin/base";

/** Console test helpers. Each test file still mocks `next/navigation` itself (vi.mock is hoisted per file). */

export const BASE = "/k7Qp-2vX_9mLr4Tz";

export function renderAdmin(ui: ReactNode) {
  return render(
    <AdminBaseProvider base={BASE}>
      <StepUpProvider>{ui}</StepUpProvider>
    </AdminBaseProvider>,
  );
}

export const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

export const problem = (status: number, detail: string, extra: Record<string, unknown> = {}) =>
  new Response(JSON.stringify({ status, detail, ...extra }), { status, headers: { "Content-Type": "application/problem+json" } });

type Handler = (url: string, init: RequestInit & { body?: string }) => Response | Promise<Response>;

/** A fetch stub that answers by method and path; a fresh Response every call. Unmatched calls answer 404. */
export function routeFetch(routes: Record<string, Handler>) {
  const mock = vi.fn(async (input: RequestInfo | URL, init: RequestInit = {}) => {
    const url = String(input);
    const method = (init.method ?? "GET").toUpperCase();
    const path = url.split("?")[0];
    const handler = routes[`${method} ${url}`] ?? routes[`${method} ${path}`];
    if (!handler) return problem(404, `no route for ${method} ${url}`);
    return handler(url, init as RequestInit & { body?: string });
  });
  vi.stubGlobal("fetch", mock);
  return mock;
}

/** The JSON bodies sent to `method path`, in order. */
export function sent(mock: ReturnType<typeof routeFetch>, method: string, path: string): unknown[] {
  return mock.mock.calls
    .filter(([u, i]) => String(u).split("?")[0] === path && ((i as RequestInit | undefined)?.method ?? "GET").toUpperCase() === method)
    .map(([, i]) => JSON.parse(String((i as RequestInit).body ?? "null")));
}
