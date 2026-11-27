import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { AddressForm } from "./AddressForm";

describe("AddressForm", () => {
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
});
