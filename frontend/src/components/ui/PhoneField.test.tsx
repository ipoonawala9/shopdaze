import { fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { PhoneField } from "./PhoneField";

describe("PhoneField", () => {
  it("changingCountryKeepsTheNumber", async () => {
    const onChange = vi.fn();
    render(<PhoneField id="phone" label="mobile number" value="+919284830809" onChange={onChange} />);
    expect(screen.getByLabelText("mobile number")).toHaveValue("9284830809");
    await userEvent.selectOptions(screen.getByLabelText("country code"), "AE");
    expect(onChange).toHaveBeenLastCalledWith("+9719284830809");
    expect(screen.getByLabelText("mobile number")).toHaveValue("9284830809");
  });

  it("typingEmitsE164AndNeverSwitchesCountryByItself", async () => {
    const onChange = vi.fn();
    render(<PhoneField id="phone" label="mobile number" value="" onChange={onChange} />);
    await userEvent.selectOptions(screen.getByLabelText("country code"), "US");
    await userEvent.type(screen.getByLabelText("mobile number"), "2462345678");
    expect(onChange).toHaveBeenLastCalledWith("+12462345678");
    expect(screen.getByLabelText("country code")).toHaveValue("US");
  });

  it("pastingAFullNumberPicksItsCountry", () => {
    const onChange = vi.fn();
    render(<PhoneField id="phone" label="mobile number" value="" onChange={onChange} />);
    fireEvent.change(screen.getByLabelText("mobile number"), { target: { value: "+971 50 123 4567" } });
    expect(onChange).toHaveBeenLastCalledWith("+971501234567");
    expect(screen.getByLabelText("country code")).toHaveValue("AE");
    expect(screen.getByLabelText("mobile number")).toHaveValue("501234567");
  });

  it("showsItsErrorOnTheNumber", () => {
    render(<PhoneField id="phone" label="mobile number" value="" onChange={() => {}} error="enter your mobile number" />);
    expect(screen.getByLabelText("mobile number")).toHaveAttribute("aria-invalid", "true");
    expect(screen.getByText("enter your mobile number")).toBeInTheDocument();
  });
});
