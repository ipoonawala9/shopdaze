import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import type { ReactNode } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const push = vi.fn();
const replace = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ push, replace }), usePathname: () => "/k7Qp-2vX_9mLr4Tz/login" }));

import { AdminBaseProvider } from "@/lib/admin/base";
import LoginPage from "./page";

const wrap = (ui: ReactNode) => render(<AdminBaseProvider base="/k7Qp-2vX_9mLr4Tz">{ui}</AdminBaseProvider>);
const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

async function signIn() {
  const user = userEvent.setup();
  await user.type(screen.getByLabelText("email"), "founder@daze.in");
  await user.type(screen.getByLabelText("password"), "a long password");
  await user.click(screen.getByRole("button", { name: "sign in" }));
}

describe("admin login", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
    push.mockReset();
  });
  afterEach(() => vi.unstubAllGlobals());

  it("enrolRequiredShowsDetail", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(403, {
      status: 403, detail: "finish setting up 2-step verification from the link in your email", code: "ENROL_REQUIRED",
    })));
    wrap(<LoginPage />);
    await signIn();
    expect(await screen.findByRole("alert")).toHaveTextContent("finish setting up 2-step verification from the link in your email");
    expect(push).not.toHaveBeenCalled();
  });

  it("successGoesToVerify", async () => {
    const fetchMock = vi.fn().mockResolvedValue(json(200, { next: "VERIFY" }));
    vi.stubGlobal("fetch", fetchMock);
    wrap(<LoginPage />);
    await signIn();
    expect(fetchMock.mock.calls[0][0]).toBe("/api/admin/auth/login");
    expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({ email: "founder@daze.in", password: "a long password" });
    await vi.waitFor(() => expect(push).toHaveBeenCalledWith("/k7Qp-2vX_9mLr4Tz/verify"));
  });
});
