"use client";

import { reopenConsent } from "@/lib/consent";

/** Footer link that brings the cookie banner back, so consent is as easy to change as to give. */
export function CookieChoices({ className }: { className?: string }) {
  return (
    <button type="button" onClick={reopenConsent} className={`lowercase ${className ?? ""}`}>
      cookie choices
    </button>
  );
}
