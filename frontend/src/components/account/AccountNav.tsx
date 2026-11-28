import Link from "next/link";

const LINKS = [
  { href: "/account/orders", label: "orders" },
  { href: "/account", label: "profile" },
  { href: "/account/addresses", label: "addresses" },
  { href: "/account/settings", label: "settings" },
];

export function AccountNav({ current }: { current: string }) {
  return (
    <nav aria-label="account" className="mb-8 flex gap-2 overflow-x-auto">
      {LINKS.map((l) => (
        <Link key={l.href} href={l.href} aria-current={current === l.href ? "page" : undefined}
          className={`rounded-full px-5 py-2 text-sm lowercase ${current === l.href ? "bg-ink text-cream" : "border border-line hover:border-ink"}`}>
          {l.label}
        </Link>
      ))}
    </nav>
  );
}
