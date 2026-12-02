import { describe, expect, it } from "vitest";
import { DIAL_CODES } from "./dial-codes";
import { isPhone, joinPhone, splitPhone } from "./phone";

describe("phone", () => {
  it("splitsIndia", () => {
    expect(splitPhone("+919284830809")).toEqual({ iso: "IN", national: "9284830809" });
    expect(splitPhone(null)).toEqual({ iso: "IN", national: "" });
    expect(splitPhone("9284830809")).toEqual({ iso: "IN", national: "9284830809" });
  });

  it("longestDialWins", () => {
    expect(splitPhone("+971501234567")).toEqual({ iso: "AE", national: "501234567" });
    expect(splitPhone("+12462345678").iso).toBe("BB");
    expect(splitPhone("+14155550132").iso).toBe("US");
    expect(splitPhone("+447700900123").iso).toBe("GB");
    expect(splitPhone("+79161234567").iso).toBe("RU");
  });

  it("pastedCountryCodeIsNotDoubled", () => {
    expect(joinPhone("IN", "+91 98765 43210")).toBe("+919876543210");
    expect(joinPhone("IN", "91 98765 43210")).toBe("+919876543210");
    expect(joinPhone("IN", "0091 98765 43210")).toBe("+919876543210");
    expect(joinPhone("IN", "+971 50 123 4567")).toBe("+971501234567");
    expect(joinPhone("IN", "9198765432")).toBe("+919198765432"); // a real 10-digit number that starts 91
  });

  it("stripsLeadingZero", () => {
    expect(joinPhone("IN", "098765-43210")).toBe("+919876543210");
    expect(joinPhone("GB", "07700 900123")).toBe("+447700900123");
    expect(joinPhone("IN", "  ")).toBeNull();
  });

  it("knowsAPlausibleNumber", () => {
    expect(isPhone("+919876543210")).toBe(true);
    expect(isPhone("+911234567890")).toBe(false);
    expect(isPhone("+971501234567")).toBe(true);
    expect(isPhone("+9198")).toBe(false);
    expect(isPhone("")).toBe(false);
  });

  it("dial codes are complete and unique", () => {
    expect(DIAL_CODES[0].iso).toBe("IN");
    expect(new Set(DIAL_CODES.map((d) => d.iso)).size).toBe(DIAL_CODES.length);
    expect(DIAL_CODES.length).toBeGreaterThan(190);
    for (const d of DIAL_CODES) expect(d.dial).toMatch(/^[1-9]\d{0,3}$/);
    const dial = (iso: string) => DIAL_CODES.find((d) => d.iso === iso)?.dial;
    expect([dial("IN"), dial("US"), dial("GB"), dial("AE"), dial("SG"), dial("AU")]).toEqual(["91", "1", "44", "971", "65", "61"]);
    const names = DIAL_CODES.slice(1).map((d) => d.name);
    expect(names).toEqual([...names].sort((a, b) => a.localeCompare(b, "en")));
  });
});
