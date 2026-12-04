import { useSyncExternalStore } from "react";
import { readCookie } from "./cookies";

export type Consent = "essential" | "all";
const COOKIE = "daze_consent";
const EVENT = "daze:consent";
const MAX_AGE = 60 * 60 * 24 * 180;

export function getConsent(): Consent | null {
  const v = readCookie(COOKIE);
  return v === "essential" || v === "all" ? v : null;
}

/** True after "cookie choices" until a choice is made again. */
let reopened = false;

export function setConsent(value: Consent): void {
  reopened = false;
  const secure = typeof location !== "undefined" && location.protocol === "https:" ? "; Secure" : "";
  document.cookie = `${COOKIE}=${value}; Max-Age=${MAX_AGE}; Path=/; SameSite=Lax${secure}`;
  window.dispatchEvent(new CustomEvent(EVENT, { detail: value }));
}

function subscribe(onChange: () => void) {
  window.addEventListener(EVENT, onChange);
  return () => window.removeEventListener(EVENT, onChange);
}

/** Current consent in the browser; "pending" during server render (nothing is known yet). */
export function useConsent(): Consent | "unset" | "pending" {
  return useSyncExternalStore(subscribe, () => getConsent() ?? "unset", () => "pending");
}

/** "cookie choices" in the footer: show the banner again, keeping the current choice until a new one is made. */
export function reopenConsent(): void {
  reopened = true;
  window.dispatchEvent(new CustomEvent(EVENT));
}

/** Whether the cookie banner should show: nothing chosen yet, or reopened from the footer. */
export function useConsentBannerOpen(): boolean {
  return useSyncExternalStore(subscribe, () => reopened || getConsent() === null, () => false);
}
