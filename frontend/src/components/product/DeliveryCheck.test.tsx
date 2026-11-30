import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { DeliveryCheck } from "./DeliveryCheck";

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });

const OPTIONS = [
  { method: "STANDARD", label: "standard", feePaise: 9900, estimate: "7–15 business days" },
  { method: "EXPRESS", label: "express", feePaise: 19900, estimate: "faster delivery" },
];

describe("DeliveryCheck", () => {
  beforeEach(() => localStorage.clear());
  afterEach(() => vi.unstubAllGlobals());

  it("shows an error for a short pincode without fetching", async () => {
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    render(<DeliveryCheck slug="avocado-set" />);
    await userEvent.type(screen.getByLabelText("check delivery to your pincode"), "56001");
    await userEvent.click(screen.getByRole("button", { name: "check" }));
    expect(screen.getByText("enter a valid 6-digit pincode")).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it("lists delivery options with fees for a serviceable pincode", async () => {
    const fetchMock = vi.fn().mockResolvedValue(json({ pincode: "560001", serviceable: true, options: OPTIONS }));
    vi.stubGlobal("fetch", fetchMock);
    render(<DeliveryCheck slug="avocado-set" />);
    await userEvent.type(screen.getByLabelText("check delivery to your pincode"), "560001");
    await userEvent.click(screen.getByRole("button", { name: "check" }));
    expect(await screen.findByText("delivers to 560001")).toBeInTheDocument();
    expect(screen.getByText("standard · 7–15 business days · ₹99")).toBeInTheDocument();
    expect(screen.getByText("express · faster delivery · ₹199")).toBeInTheDocument();
    expect(fetchMock.mock.calls[0][0]).toBe("/api/shipping/check?pincode=560001&slug=avocado-set");
    expect(localStorage.getItem("daze_pincode")).toBe("560001");
  });

  it("says when it can't deliver", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(json({ pincode: "190001", serviceable: false, options: [] })));
    render(<DeliveryCheck slug="avocado-set" />);
    await userEvent.type(screen.getByLabelText("check delivery to your pincode"), "190001");
    await userEvent.click(screen.getByRole("button", { name: "check" }));
    expect(await screen.findByText("we can't deliver to 190001 yet")).toBeInTheDocument();
  });

  it("prefills the last checked pincode", async () => {
    localStorage.setItem("daze_pincode", "400050");
    render(<DeliveryCheck slug="avocado-set" />);
    expect(await screen.findByDisplayValue("400050")).toBe(screen.getByLabelText("check delivery to your pincode"));
  });
});
