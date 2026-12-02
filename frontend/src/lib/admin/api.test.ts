import { renderHook } from "@testing-library/react";
import { createElement, type ReactNode } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const replace = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ replace, push: vi.fn() }), usePathname: () => "/k7Qp-2vX_9mLr4Tz/orders" }));

import { ApiError } from "@/lib/api";
import { StepUpProvider } from "@/components/admin/StepUpProvider";
import { createAdminFetch, useAdminFetch } from "./api";
import { AdminBaseProvider } from "./base";

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/problem+json" } });
}

// The providers take children through createElement's rest argument (kept out of props for react/no-children-prop).
type WithChildren<P = object> = P & { children: ReactNode };

const stepUpRequired = () => json(403, { status: 403, detail: "confirm it's you to continue", code: "STEP_UP_REQUIRED" });

describe("adminFetch", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
    replace.mockReset();
  });
  afterEach(() => vi.unstubAllGlobals());

  it("stepUpThenRetry", async () => {
    const fetchMock = vi.fn().mockResolvedValueOnce(stepUpRequired()).mockResolvedValueOnce(json(200, { ok: true }));
    vi.stubGlobal("fetch", fetchMock);
    const requestStepUp = vi.fn().mockResolvedValue(true);
    const adminFetch = createAdminFetch({ onUnauthorised: vi.fn(), requestStepUp });

    await expect(adminFetch("/api/admin/orders/DZ-1/refunds", { json: { amountPaise: 10000 } })).resolves.toEqual({ ok: true });
    expect(requestStepUp).toHaveBeenCalledTimes(1);
    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(fetchMock.mock.calls[1][1].body).toBe(JSON.stringify({ amountPaise: 10000 }));
  });

  it("retries only once", async () => {
    const fetchMock = vi.fn().mockImplementation(async () => stepUpRequired());
    vi.stubGlobal("fetch", fetchMock);
    const requestStepUp = vi.fn().mockResolvedValue(true);
    const adminFetch = createAdminFetch({ onUnauthorised: vi.fn(), requestStepUp });

    await expect(adminFetch("/api/admin/settings/shipping", { method: "PUT", json: {} })).rejects.toMatchObject({ status: 403 });
    expect(requestStepUp).toHaveBeenCalledTimes(1);
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it("cancelStepUpThrows", async () => {
    const fetchMock = vi.fn().mockResolvedValue(stepUpRequired());
    vi.stubGlobal("fetch", fetchMock);
    const adminFetch = createAdminFetch({ onUnauthorised: vi.fn(), requestStepUp: vi.fn().mockResolvedValue(false) });

    const err: unknown = await adminFetch("/api/admin/admins/invite", { json: { email: "a@b.com" } }).catch((e) => e);
    expect(err).toBeInstanceOf(ApiError);
    expect((err as ApiError).status).toBe(403);
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("aForbiddenCallRechecksTheSession", async () => {
    // Signed in on the shop in another tab: the shared session is now a customer's.
    let meStatus = 403;
    const fetchMock = vi.fn().mockImplementation(async (url: string) =>
      url === "/api/admin/me" && meStatus === 200 ? json(200, { id: "a-1" }) : json(403, { status: 403, detail: "forbidden" }));
    vi.stubGlobal("fetch", fetchMock);
    const onUnauthorised = vi.fn();
    const requestStepUp = vi.fn();
    const adminFetch = createAdminFetch({ onUnauthorised, requestStepUp });

    await expect(adminFetch("/api/admin/orders")).rejects.toMatchObject({ status: 403 });
    await vi.waitFor(() => expect(onUnauthorised).toHaveBeenCalledTimes(1));
    expect(fetchMock.mock.calls.map(([u]) => u)).toEqual(["/api/admin/orders", "/api/admin/me"]);
    expect(requestStepUp).not.toHaveBeenCalled();

    // Still an admin (the call itself is what's refused): stays where it is.
    onUnauthorised.mockReset();
    meStatus = 200;
    await expect(adminFetch("/api/admin/orders")).rejects.toMatchObject({ status: 403 });
    await vi.waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(4));
    expect(onUnauthorised).not.toHaveBeenCalled();

    // A refusal on the sign-in routes belongs to the form.
    await expect(adminFetch("/api/admin/auth/verify", { json: { code: "000000" } })).rejects.toMatchObject({ status: 403 });
    expect(fetchMock).toHaveBeenCalledTimes(5);
    expect(onUnauthorised).not.toHaveBeenCalled();
  });

  it("aForbiddenMeGoesToLogin", async () => {
    const fetchMock = vi.fn().mockImplementation(async () => json(403, { status: 403, detail: "forbidden" }));
    vi.stubGlobal("fetch", fetchMock);
    const onUnauthorised = vi.fn();
    const adminFetch = createAdminFetch({ onUnauthorised, requestStepUp: vi.fn() });
    await expect(adminFetch("/api/admin/me")).rejects.toMatchObject({ status: 403 });
    expect(onUnauthorised).toHaveBeenCalledTimes(1);
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("unauthorisedRedirectsToLogin", async () => {
    vi.stubGlobal("fetch", vi.fn().mockImplementation(async () => json(401, { status: 401, detail: "sign in" })));
    const wrapper = ({ children }: { children: ReactNode }) =>
      createElement(AdminBaseProvider, { base: "/k7Qp-2vX_9mLr4Tz" } as WithChildren<{ base: string }>,
        createElement(StepUpProvider, {} as WithChildren, children));
    const { result } = renderHook(() => useAdminFetch(), { wrapper });

    await expect(result.current("/api/admin/orders")).rejects.toMatchObject({ status: 401 });
    expect(replace).toHaveBeenCalledWith("/k7Qp-2vX_9mLr4Tz/login");

    replace.mockReset();
    // A wrong password or code on the sign-in routes is shown on the form, never redirected.
    await expect(result.current("/api/admin/auth/verify", { json: { code: "000000" } })).rejects.toMatchObject({ status: 401 });
    expect(replace).not.toHaveBeenCalled();
  });
});
