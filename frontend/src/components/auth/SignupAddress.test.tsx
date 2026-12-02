import { act, fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";

const push = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ push, replace: vi.fn() }), useSearchParams: () => new URLSearchParams("") }));
vi.mock("@/lib/pincodes", () => ({ lookupPincode: vi.fn().mockImplementation(async () => ({ city: "Pune", state: "Maharashtra" })) }));
import { AuthForm } from "./AuthForm";

const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });

function api(addressStatus: number) {
  document.cookie = "XSRF-TOKEN=t; path=/";
  const fetchMock = vi.fn().mockImplementation(async (url: string) => {
    if (url === "/api/account/addresses") return json(addressStatus, addressStatus === 201 ? { id: "a" } : { detail: "no" });
    return json(201, { id: "1", email: "riya@example.com", fullName: "Riya", phone: "+919284830809", emailVerified: false });
  });
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}
async function fillAccount() {
  await userEvent.type(screen.getByLabelText("full name"), "Riya Sharma");
  await userEvent.type(screen.getByLabelText("email"), "riya@example.com");
  await userEvent.type(screen.getByLabelText("mobile number"), "9284830809");
  await userEvent.type(screen.getByLabelText("password"), "summer-in-goa-2026");
}
async function fillAddress() {
  await userEvent.click(screen.getByRole("button", { name: /add your delivery address/ }));
  await userEvent.type(screen.getByLabelText("address line 1"), "12 Rose Villa");
  await act(async () => { fireEvent.change(screen.getByLabelText("pincode"), { target: { value: "411037" } }); });
}
const submit = () => userEvent.click(screen.getByRole("button", { name: "create account" }));
const bodies = (m: ReturnType<typeof api>, url: string) => m.mock.calls.filter(([u]) => u === url).map(([, init]) => JSON.parse(init.body));

describe("signup address", () => {
  afterEach(() => { vi.unstubAllGlobals(); push.mockReset(); });

  it("addressIsOptional", async () => {
    const m = api(201);
    render(<AuthForm mode="signup" />);
    await fillAccount();
    await userEvent.click(screen.getByRole("button", { name: /add your delivery address/ })); // opened but left empty
    await submit();
    await vi.waitFor(() => expect(push).toHaveBeenCalledWith("/account"));
    expect(bodies(m, "/api/account/addresses")).toEqual([]);
  });

  it("savesTheAddressAfterTheAccount", async () => {
    const m = api(201);
    render(<AuthForm mode="signup" />);
    await fillAccount();
    await fillAddress();
    expect(screen.getByLabelText("recipient's mobile number")).toHaveValue("9284830809");
    await submit();
    await vi.waitFor(() => expect(push).toHaveBeenCalledWith("/account"));
    expect(bodies(m, "/api/account/addresses")).toEqual([expect.objectContaining({
      name: "Riya Sharma", phone: "9284830809", line1: "12 Rose Villa", city: "Pune", state: "Maharashtra", pincode: "411037", isDefault: true })]);
  });

  it("aHalfFilledAddressIsCheckedBeforeSigningUp", async () => {
    const m = api(201);
    render(<AuthForm mode="signup" />);
    await fillAccount();
    await userEvent.click(screen.getByRole("button", { name: /add your delivery address/ }));
    await userEvent.type(screen.getByLabelText("address line 1"), "12 Rose Villa");
    await submit();
    expect(screen.getByText("enter a valid 6-digit pincode")).toBeInTheDocument();
    expect(bodies(m, "/api/auth/signup")).toEqual([]);
  });

  it("failedAddressStillFinishesSignup", async () => {
    api(400);
    render(<AuthForm mode="signup" />);
    await fillAccount();
    await fillAddress();
    await submit();
    expect(await screen.findByText(/your account is ready — we couldn't save the address/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "add it here" })).toHaveAttribute("href", "/account/addresses");
    expect(screen.queryByRole("button", { name: "create account" })).toBeNull();
  });
});
