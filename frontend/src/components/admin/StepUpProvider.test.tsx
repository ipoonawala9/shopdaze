import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { StepUpProvider, useStepUp } from "./StepUpProvider";

let pending: Promise<boolean> = Promise.resolve(false);
function Trigger() {
  const { request } = useStepUp();
  return <button type="button" onClick={() => { pending = request(); }}>delete something</button>;
}

describe("StepUpProvider", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("submitsPasswordOrCode", async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn().mockResolvedValue(new Response(null, { status: 204 }));
    vi.stubGlobal("fetch", fetchMock);
    render(<StepUpProvider><Trigger /></StepUpProvider>);

    // A password goes as { password }.
    await user.click(screen.getByRole("button", { name: "delete something" }));
    const field = await screen.findByLabelText(/your password or a code from your authenticator app/i);
    await user.type(field, "correct horse battery");
    await user.click(screen.getByRole("button", { name: "confirm" }));
    await expect(pending).resolves.toBe(true);
    expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({ password: "correct horse battery" });
    expect(fetchMock.mock.calls[0][0]).toBe("/api/admin/auth/step-up");
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());

    // Six digits go as { code }.
    await user.click(screen.getByRole("button", { name: "delete something" }));
    await user.type(await screen.findByLabelText(/your password or a code/i), "123 456");
    await user.click(screen.getByRole("button", { name: "confirm" }));
    await expect(pending).resolves.toBe(true);
    expect(JSON.parse(fetchMock.mock.calls[1][1].body)).toEqual({ code: "123456" });
  });

  it("shows a wrong answer and resolves false on cancel", async () => {
    const user = userEvent.setup();
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(
      new Response(JSON.stringify({ status: 401, detail: "that didn't match" }), { status: 401, headers: { "Content-Type": "application/json" } }),
    ));
    render(<StepUpProvider><Trigger /></StepUpProvider>);

    await user.click(screen.getByRole("button", { name: "delete something" }));
    await user.type(await screen.findByLabelText(/your password or a code/i), "wrong password here");
    await user.click(screen.getByRole("button", { name: "confirm" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("that didn't match");
    await user.click(screen.getByRole("button", { name: "cancel" }));
    await expect(pending).resolves.toBe(false);
  });
});
