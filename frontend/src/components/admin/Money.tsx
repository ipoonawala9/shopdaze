const whole = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 0 });
const exact = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", minimumFractionDigits: 2, maximumFractionDigits: 2 });

/** 127400 → "₹1,274"; 12750 → "₹127.50". Amounts are integer paise. */
export function formatMoney(paise: number): string {
  return paise % 100 === 0 ? whole.format(paise / 100) : exact.format(paise / 100);
}

export function Money({ paise, className = "" }: { paise: number; className?: string }) {
  return <span className={`tabular-nums ${className}`}>{formatMoney(paise)}</span>;
}
