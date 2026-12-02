import { DIAL_CODES } from "./dial-codes";

/** When several places share a code, the one a bare number most likely belongs to. */
const MAIN: Record<string, string> = { "1": "US", "7": "RU", "44": "GB" };

const dialOf = (iso: string) => DIAL_CODES.find((d) => d.iso === iso)?.dial ?? "91";
const compact = (raw: string) => raw.replace(/[\s\-().]/g, "").replace(/^00/, "+");

/** Splits a stored number ("+919284830809") into its country and the rest. A number without a country code is Indian. */
export function splitPhone(e164: string | null): { iso: string; national: string } {
  const s = compact(e164 ?? "");
  if (!s.startsWith("+")) return { iso: "IN", national: s };
  const digits = s.slice(1);
  for (let n = 4; n > 0; n--) {
    const dial = digits.slice(0, n);
    const matches = DIAL_CODES.filter((d) => d.dial === dial);
    if (matches.length) return { iso: MAIN[dial] ?? matches[0].iso, national: digits.slice(n) };
  }
  return { iso: "IN", national: digits };
}

/** Joins the chosen country and what was typed; a pasted country code or leading 0 isn't doubled. Null when empty. */
export function joinPhone(iso: string, national: string): string | null {
  let s = compact(national);
  if (!s) return null;
  if (s.startsWith("+")) return s;
  const dial = dialOf(iso);
  if (iso === "IN" && s.length === 12 && s.startsWith("91")) s = s.slice(2);
  s = s.replace(/^0/, "");
  return `+${dial}${s}`;
}

/** A plausible full number; the server has the last word. */
export function isPhone(e164: string): boolean {
  return e164.startsWith("+91") ? /^\+91[6-9]\d{9}$/.test(e164) : /^\+[1-9]\d{6,14}$/.test(e164);
}

/** The 10-digit part of a +91 number, for a delivery address; "" for any other country. */
export function indianNational(e164: string): string {
  const { iso, national } = splitPhone(e164);
  return e164.startsWith("+") && iso === "IN" ? national : "";
}
