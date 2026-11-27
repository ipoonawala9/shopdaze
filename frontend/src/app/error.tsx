"use client";

import Link from "next/link";
import { useEffect } from "react";

/** Branded fallback for unexpected failures (e.g. the API is briefly unreachable). Never shows technical details. */
export default function ErrorPage({ error, reset }: { error: Error & { digest?: string }; reset: () => void }) {
  useEffect(() => {
    console.error(error);
  }, [error]);

  return (
    <div className="mx-auto max-w-xl px-4 py-28 text-center sm:px-6">
      <p className="font-script text-6xl text-pink-deep">oh no</p>
      <h1 className="mt-2 text-3xl lowercase">something went wrong on our side</h1>
      <p className="mt-3 text-muted">it&apos;s usually a blip. try again, or keep browsing — your bag is saved.</p>
      <div className="mt-8 flex justify-center gap-3">
        <button type="button" onClick={reset} className="rounded-full bg-ink px-6 py-3 text-sm lowercase text-cream hover:bg-pink-deep">try again</button>
        <Link href="/shop" className="rounded-full border border-ink px-6 py-3 text-sm lowercase hover:bg-ink hover:text-cream">go to the shop</Link>
      </div>
    </div>
  );
}
