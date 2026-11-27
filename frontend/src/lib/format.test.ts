import { describe, expect, it } from "vitest";
import { formatPaise } from "./format";

describe("formatPaise", () => {
  it("formats paise as whole rupees with Indian grouping", () => {
    expect(formatPaise(127400)).toBe("₹1,274");
    expect(formatPaise(10000000)).toBe("₹1,00,000");
    expect(formatPaise(0)).toBe("₹0");
  });
});
