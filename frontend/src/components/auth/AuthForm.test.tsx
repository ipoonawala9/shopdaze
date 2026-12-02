import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";

const push = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ push, replace: vi.fn() }), useSearchParams: () => new URLSearchParams("") }));

import { AuthForm } from "./AuthForm";

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/problem+json" } });

describe("AuthForm", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("shows the server's field error under the password field", async () => {
    document.cookie = "XSRF-TOKEN=t; path=/";
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(400, { detail: "please check the highlighted fields", errors: { password: "password must be 10–128 characters" } })));
    render(<AuthForm mode="signup" />);
    await userEvent.type(screen.getByLabelText("full name"), "Riya");
    await userEvent.type(screen.getByLabelText("email"), "riya@example.com");
    await userEvent.type(screen.getByLabelText("mobile number"), "9284830809");
    await userEvent.type(screen.getByLabelText("password"), "short");
    await userEvent.click(screen.getByRole("button", { name: "create account" }));
    const password = screen.getByLabelText("password");
    expect(await screen.findByText("password must be 10–128 characters")).toBeInTheDocument();
    expect(password).toHaveAttribute("aria-invalid", "true");
  });

  it("goes to the account page after logging in", async () => {
    document.cookie = "XSRF-TOKEN=t; path=/";
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json(200, { id: "1", email: "riya@example.com", fullName: "Riya", phone: null, emailVerified: true })));
    render(<AuthForm mode="login" />);
    await userEvent.type(screen.getByLabelText("email"), "riya@example.com");
    await userEvent.type(screen.getByLabelText("password"), "summer-in-goa-2026");
    await userEvent.click(screen.getByRole("button", { name: "log in" }));
    await vi.waitFor(() => expect(push).toHaveBeenCalledWith("/account"));
  });

  const fillSignup = async (phone: string | null) => {
    await userEvent.type(screen.getByLabelText("full name"), "Riya");
    await userEvent.type(screen.getByLabelText("email"), "riya@example.com");
    if (phone) await userEvent.type(screen.getByLabelText("mobile number"), phone);
    await userEvent.type(screen.getByLabelText("password"), "summer-in-goa-2026");
    await userEvent.click(screen.getByRole("button", { name: "create account" }));
  };

  it("signupNeedsAPhone", async () => {
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    render(<AuthForm mode="signup" />);
    await fillSignup(null);
    expect(screen.getByText("enter a valid mobile number with its country code")).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("sendsE164", async () => {
    document.cookie = "XSRF-TOKEN=t; path=/";
    const fetchMock = vi.fn().mockImplementation(async () => json(201, { id: "1", email: "riya@example.com", fullName: "Riya", phone: "+919284830809", emailVerified: false }));
    vi.stubGlobal("fetch", fetchMock);
    render(<AuthForm mode="signup" />);
    await fillSignup("092848 30809");
    await vi.waitFor(() => expect(push).toHaveBeenCalled());
    const call = fetchMock.mock.calls.find(([url]) => url === "/api/auth/signup")!;
    expect(JSON.parse(call[1].body)).toMatchObject({ phone: "+919284830809", email: "riya@example.com" });
  });

  it("showsTheServersPhoneErrorOnThePhone", async () => {
    document.cookie = "XSRF-TOKEN=t; path=/";
    vi.stubGlobal("fetch", vi.fn().mockImplementation(async () => json(400, { detail: "enter a valid mobile number with its country code" })));
    render(<AuthForm mode="signup" />);
    await fillSignup("9284830809");
    expect(await screen.findByText("enter a valid mobile number with its country code")).toBeInTheDocument();
    expect(screen.getByLabelText("mobile number")).toHaveAttribute("aria-invalid", "true");
  });
});
