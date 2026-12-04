"use client";

import Link from "next/link";
import { type Consent, setConsent, useConsentBannerOpen } from "@/lib/consent";
import { forgetBrowsing } from "@/lib/events";

export function CookieBanner() {
  const open = useConsentBannerOpen();
  if (!open) return null;

  const choose = (value: Consent) => {
    if (value === "essential") void forgetBrowsing();
    setConsent(value);
  };

  return (
    <div role="region" aria-label="cookie choices" className="fixed inset-x-3 bottom-3 z-50 mx-auto max-w-xl rounded-2xl border border-line bg-cream p-5 shadow-xl sm:inset-x-6">
      <p className="text-sm leading-relaxed">
        we use essential cookies to keep you signed in and your bag saved. with your ok, we also remember what you browse to suggest pieces you&apos;ll like.{" "}
        <Link href="/policies/privacy" className="underline underline-offset-2">privacy policy</Link>
      </p>
      <div className="mt-4 grid grid-cols-2 gap-3">
        <button type="button" onClick={() => choose("essential")} className="rounded-full border border-ink px-4 py-2.5 text-sm lowercase hover:bg-ink hover:text-cream">
          essential only
        </button>
        <button type="button" onClick={() => choose("all")} className="rounded-full border border-ink px-4 py-2.5 text-sm lowercase hover:bg-ink hover:text-cream">
          accept all
        </button>
      </div>
    </div>
  );
}
