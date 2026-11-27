const inr = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 0 });

/** 127400 -> "₹1,274" (prices are stored in paise). */
export function formatPaise(paise: number): string {
  return inr.format(Math.round(paise / 100));
}
