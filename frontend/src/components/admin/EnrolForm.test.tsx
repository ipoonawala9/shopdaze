import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("qrcode", () => ({ default: { toDataURL: vi.fn().mockResolvedValue("data:image/png;base64,AAAA") } }));

import { EnrolForm } from "./EnrolForm";

const SECRET = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP";
const CODES = Array.from({ length: 10 }, (_, i) => `abcde-${String(i).padStart(5, "0")}`);

describe("EnrolForm", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("showsGroupedKey", async () => {
    render(<EnrolForm token="tok" enrol={{ secret: SECRET, otpauthUri: `otpauth://totp/Daz%C3%A9:a@b.com?secret=${SECRET}` }} onDone={vi.fn()} />);
    expect(screen.getByText(/can't scan\? enter this key:/i)).toBeInTheDocument();
    expect(screen.getByText("JBSW Y3DP EHPK 3PXP JBSW Y3DP EHPK 3PXP")).toBeInTheDocument();
    expect(await screen.findByRole("img", { name: /qr code/i })).toHaveAttribute("src", "data:image/png;base64,AAAA");
  });

  it("continueNeedsSavedCheckbox", async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn().mockResolvedValue(
      new Response(JSON.stringify({ recoveryCodes: CODES }), { status: 200, headers: { "Content-Type": "application/json" } }),
    );
    vi.stubGlobal("fetch", fetchMock);
    const onDone = vi.fn();
    render(<EnrolForm token="tok" enrol={{ secret: SECRET, otpauthUri: "otpauth://totp/x" }} onDone={onDone} />);

    await user.type(screen.getByLabelText(/6-digit code/i), "123456");
    await user.click(screen.getByRole("button", { name: "turn on 2-step verification" }));
    expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({ token: "tok", code: "123456" });

    expect(await screen.findByText(CODES[0])).toBeInTheDocument();
    expect(screen.getAllByRole("listitem")).toHaveLength(10);
    const proceed = screen.getByRole("button", { name: "continue" });
    expect(proceed).toBeDisabled();
    await user.click(proceed);
    expect(onDone).not.toHaveBeenCalled();

    await user.click(screen.getByRole("checkbox", { name: /i've saved these somewhere safe/i }));
    expect(proceed).toBeEnabled();
    await user.click(proceed);
    expect(onDone).toHaveBeenCalledTimes(1);
  });
});
