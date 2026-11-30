import { describe, expect, it } from "vitest";
import { formatDateTime, formatPaise } from "./format";

describe("formatPaise", () => {
  it("formats paise as whole rupees with Indian grouping", () => {
    expect(formatPaise(127400)).toBe("₹1,274");
    expect(formatPaise(10000000)).toBe("₹1,00,000");
    expect(formatPaise(0)).toBe("₹0");
  });
});

describe("formatDateTime", () => {
  it("shows day, month and time in India time, lowercase", () => {
    expect(formatDateTime("2026-12-03T13:10:00Z")).toBe("3 dec, 6:40 pm");
    expect(formatDateTime("2026-12-02T03:35:00Z")).toBe("2 dec, 9:05 am");
  });
});
