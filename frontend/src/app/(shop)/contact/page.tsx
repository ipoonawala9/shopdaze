import type { Metadata } from "next";
import Link from "next/link";
import { SITE } from "@/lib/site";

export const metadata: Metadata = { title: "contact" };

export default function ContactPage() {
  const card = "rounded-3xl border border-line bg-white/60 p-6";
  return (
    <div className="mx-auto max-w-3xl px-4 pt-12 sm:px-6">
      <h1 className="text-5xl lowercase">say hi</h1>
      <p className="mt-3 text-muted">questions about sizing, an order or an exchange? we usually reply within a day.</p>
      <div className="mt-10 grid gap-4 sm:grid-cols-2">
        <a href={`mailto:${SITE.email}`} className={`${card} hover:border-ink`}>
          <p className="text-xs lowercase text-muted">email</p>
          <p className="mt-1 font-medium">{SITE.email}</p>
        </a>
        <a href={SITE.phoneHref} className={`${card} hover:border-ink`}>
          <p className="text-xs lowercase text-muted">phone</p>
          <p className="mt-1 font-medium">{SITE.phoneDisplay}</p>
        </a>
        <a href={SITE.instagram} target="_blank" rel="noopener noreferrer" className={`${card} hover:border-ink sm:col-span-2`}>
          <p className="text-xs lowercase text-muted">instagram</p>
          <p className="mt-1 font-medium">{SITE.instagramHandle}</p>
        </a>
      </div>
      <div className={`${card} mt-4`}>
        <h2 className="text-xl lowercase">need a different size?</h2>
        <p className="mt-2 text-sm leading-relaxed text-muted">
          email us within 48 hours of delivery with your order number and the size you need. the piece should be unworn, unwashed and with its tags on.{" "}
          <Link href="/policies/returns-exchanges" className="text-pink-deep underline">full exchange policy</Link>
        </p>
      </div>
    </div>
  );
}
