/** Small formatting helpers for the console. Money is integer paise; dates show in India time. */

const RUPEES = /^\d{1,7}(\.\d{1,2})?$/;

/** "1,274.50" → 127450; blank or malformed → null. */
export function rupeesToPaise(input: string): number | null {
  const s = input.replace(/[,\s₹]/g, "");
  if (!RUPEES.test(s)) return null;
  const [whole, frac = ""] = s.split(".");
  return Number(whole) * 100 + Number(frac.padEnd(2, "0"));
}

/** 127450 → "1274.50"; 200000 → "2000" (for inputs: no grouping, no symbol). */
export function paiseToRupees(paise: number): string {
  const whole = Math.floor(paise / 100);
  const frac = paise % 100;
  return frac === 0 ? String(whole) : `${whole}.${String(frac).padStart(2, "0")}`;
}

/** Whole-number percent off MRP, or null when there's no discount. */
export function percentOff(mrpPaise: number | null, salePaise: number | null): number | null {
  if (!mrpPaise || salePaise === null || salePaise <= 0 || salePaise >= mrpPaise) return null;
  return Math.round(((mrpPaise - salePaise) / mrpPaise) * 100);
}

const dateTime = new Intl.DateTimeFormat("en-IN", { timeZone: "Asia/Kolkata", day: "numeric", month: "short", hour: "numeric", minute: "2-digit" });
const dateOnly = new Intl.DateTimeFormat("en-IN", { timeZone: "Asia/Kolkata", day: "numeric", month: "short", year: "numeric" });

/** "1 Dec, 3:45 pm" in India time. */
export function formatWhen(iso: string | null | undefined): string {
  if (!iso) return "";
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? "" : dateTime.format(d).toLowerCase();
}

export function formatDay(iso: string | null | undefined): string {
  if (!iso) return "";
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? "" : dateOnly.format(d).toLowerCase();
}

/** Today in India as yyyy-mm-dd (for date inputs' `min`). */
export function todayInIndia(now: Date = new Date()): string {
  return new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(now);
}

/** Comma- or space-separated tags → lowercase list without blanks or repeats. */
export function parseTags(input: string): string[] {
  return [...new Set(input.split(/[,\s]+/).map((t) => t.trim().toLowerCase()).filter(Boolean))];
}

const stamp = new Intl.DateTimeFormat("en-IN", {
  timeZone: "Asia/Kolkata", day: "numeric", month: "short", year: "numeric", hour: "numeric", minute: "2-digit", second: "2-digit",
});

/** "1 dec 2026, 3:45:12 pm" in India time, for the audit log. */
export function formatStamp(iso: string | null | undefined): string {
  if (!iso) return "";
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? "" : stamp.format(d).toLowerCase();
}
