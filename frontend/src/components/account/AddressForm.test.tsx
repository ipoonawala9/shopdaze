import { act, fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const { lookupPincode } = vi.hoisted(() => ({ lookupPincode: vi.fn() }));
vi.mock("@/lib/pincodes", () => ({ lookupPincode }));
import { AddressForm } from "./AddressForm";

describe("AddressForm", () => {
  beforeEach(() => { lookupPincode.mockReset().mockResolvedValue(null); });
  afterEach(() => vi.unstubAllGlobals());

  it("checks the pincode before calling the API", async () => {
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    render(<AddressForm onSaved={() => {}} />);
    await userEvent.type(screen.getByLabelText("full name"), "Disha Jain");
    await userEvent.type(screen.getByLabelText("mobile number"), "9284830809");
    await userEvent.type(screen.getByLabelText("address line 1"), "12 Rose Villa");
    await userEvent.type(screen.getByLabelText("city"), "Mumbai");
    await userEvent.selectOptions(screen.getByLabelText("state"), "Maharashtra");
    await userEvent.type(screen.getByLabelText("pincode"), "40005");
    await userEvent.click(screen.getByRole("button", { name: "save address" }));
    expect(screen.getByText("enter a valid 6-digit pincode")).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();
  });

  const pin = (value: string) => fireEvent.change(screen.getByLabelText("pincode"), { target: { value } });
  const city = () => screen.getByLabelText("city") as HTMLInputElement;
  const state = () => screen.getByLabelText("state") as HTMLSelectElement;
  const settle = () => act(async () => { await Promise.resolve(); });

  it("fillsCityAndState", async () => {
    lookupPincode.mockResolvedValue({ city: "Pune", state: "Maharashtra" });
    render(<AddressForm onSaved={() => {}} />);
    pin("41103");
    expect(lookupPincode).not.toHaveBeenCalled();
    pin("411037");
    await settle();
    expect(city().value).toBe("Pune");
    expect(state().value).toBe("Maharashtra");
    expect(screen.getByText(/we filled in Pune, Maharashtra/)).toBeInTheDocument();
  });

  it("aNewPincodeReplacesWhatWasFilled", async () => {
    lookupPincode.mockResolvedValueOnce({ city: "Pune", state: "Maharashtra" }).mockResolvedValueOnce({ city: "Bengaluru", state: "Karnataka" });
    render(<AddressForm onSaved={() => {}} />);
    pin("411037"); await settle();
    pin("560001"); await settle();
    expect([city().value, state().value]).toEqual(["Bengaluru", "Karnataka"]);
  });

  it("unknownPincodeLeavesFields", async () => {
    render(<AddressForm onSaved={() => {}} />);
    fireEvent.change(city(), { target: { value: "Goa town" } });
    pin("999999"); await settle();
    expect(city().value).toBe("Goa town");
    expect(state().value).toBe("");
    expect(screen.queryByText(/we filled in/)).toBeNull();
  });

  it("unknownPincodeClearsWhatWeFilled", async () => {
    lookupPincode.mockResolvedValueOnce({ city: "Pune", state: "Maharashtra" }).mockResolvedValueOnce(null);
    render(<AddressForm onSaved={() => {}} />);
    pin("411037"); await settle();
    pin("999999"); await settle();
    expect([city().value, state().value]).toEqual(["", ""]); // Pune belonged to the old pincode
  });

  it("failedLoadLeavesFields", async () => {
    lookupPincode.mockRejectedValue(new Error("nope"));
    render(<AddressForm onSaved={() => {}} />);
    pin("411037"); await settle();
    expect(city().value).toBe("");
    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("staleAnswerIgnored", async () => {
    let slow!: (v: { city: string; state: string }) => void;
    lookupPincode.mockReturnValueOnce(new Promise((r) => { slow = r; })).mockResolvedValueOnce({ city: "Bengaluru", state: "Karnataka" });
    render(<AddressForm onSaved={() => {}} />);
    pin("411037");
    pin("560001"); await settle();
    await act(async () => slow({ city: "Pune", state: "Maharashtra" }));
    expect([city().value, state().value]).toEqual(["Bengaluru", "Karnataka"]);
  });

  it("typedCityIsKept", async () => {
    lookupPincode.mockResolvedValueOnce({ city: "Pune", state: "Maharashtra" }).mockResolvedValueOnce({ city: "Bengaluru", state: "Karnataka" });
    render(<AddressForm onSaved={() => {}} />);
    pin("411037"); await settle();
    fireEvent.change(city(), { target: { value: "Pimpri" } });
    pin("560001"); await settle();
    expect(city().value).toBe("Pimpri");
    expect(state().value).toBe("Karnataka"); // still the one we filled
  });
});
