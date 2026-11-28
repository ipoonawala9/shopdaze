const inr = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 0 });

/** 127400 -> "₹1,274" (prices are stored in paise). */
export function formatPaise(paise: number): string {
  return inr.format(Math.round(paise / 100));
}

const dateFmt = new Intl.DateTimeFormat("en-IN", { day: "numeric", month: "short", year: "numeric", timeZone: "Asia/Kolkata" });

/** "2026-11-27T10:00:00Z" -> "27 nov 2026" (India time, lowercase to match the site's voice). */
export function formatDate(iso: string): string {
  return dateFmt.format(new Date(iso)).toLowerCase();
}
