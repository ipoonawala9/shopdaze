import Link from "next/link";
import type { ReactNode } from "react";
import { InstagramIcon } from "@/components/ui/Icons";
import { CookieChoices } from "./CookieChoices";
import { POLICIES, SHOP_LINKS, SITE } from "@/lib/site";
import type { SiteFooter } from "@/lib/types";

/** `legal` comes from the business settings; null (API unreachable, or while loading) shows the brand name. */
export function Footer({ newsletter, legal }: { newsletter?: ReactNode; legal: SiteFooter | null }) {
  const legalName = legal?.legalName || SITE.name;
  const linkCls = "transition-colors hover:text-pink-deep";
  return (
    <footer className="mt-24 border-t border-line bg-blush/60">
      <div className="mx-auto grid max-w-7xl gap-10 px-4 py-14 sm:px-6 md:grid-cols-2 lg:grid-cols-[1.4fr_1fr_1fr_1fr]">
        <div className="max-w-sm">
          <p className="font-display text-3xl lowercase">dazé</p>
          <p className="mt-3 text-sm leading-relaxed text-muted">
            playful prints, fun colours and easy silhouettes — and every parcel packed with your name on it.
          </p>
          {newsletter && <div className="mt-6">{newsletter}</div>}
        </div>

        <div>
          <h2 className="mb-4 text-sm lowercase">shop</h2>
          <ul className="space-y-2 text-sm lowercase text-muted">
            {SHOP_LINKS.map((n) => (
              <li key={n.href}><Link href={n.href} className={linkCls}>{n.label}</Link></li>
            ))}
          </ul>
        </div>

        <div>
          <h2 className="mb-4 text-sm lowercase">help</h2>
          <ul className="space-y-2 text-sm lowercase text-muted">
            {POLICIES.map((p) => (
              <li key={p.href}><Link href={p.href} className={linkCls}>{p.label}</Link></li>
            ))}
            <li><Link href="/about" className={linkCls}>about us</Link></li>
            <li><Link href="/track" className={linkCls}>track your order</Link></li>
            <li><Link href="/contact" className={linkCls}>contact</Link></li>
            <li><CookieChoices className={linkCls} /></li>
          </ul>
        </div>

        <div>
          <h2 className="mb-4 text-sm lowercase">say hi</h2>
          <ul className="space-y-2 text-sm text-muted">
            <li><a href={`mailto:${SITE.email}`} className={linkCls}>{SITE.email}</a></li>
            <li><a href={SITE.phoneHref} className={linkCls}>{SITE.phoneDisplay}</a></li>
            <li>
              <a href={SITE.instagram} target="_blank" rel="noopener noreferrer" className={`inline-flex items-center gap-2 ${linkCls}`}>
                <InstagramIcon width={18} height={18} /> instagram {SITE.instagramHandle}
              </a>
            </li>
          </ul>
        </div>
      </div>
      <div className="border-t border-line">
        <div className="mx-auto max-w-7xl space-y-1 px-4 py-5 text-xs text-muted sm:px-6">
          <p>© 2026 {legalName}. Dazé is a registered company.</p>
          {legal?.registrationLine && <p>{legal.registrationLine}</p>}
          {legal?.registeredAddress && <p className="whitespace-pre-line">{legal.registeredAddress}</p>}
          <p>Prices in INR.</p>
        </div>
      </div>
    </footer>
  );
}
