import { apiFetch } from "./api";
import { getConsent } from "./consent";
import { recentlyViewed } from "./recently-viewed";

export type EventType = "VIEW" | "ADD_TO_CART";

/** Records a browsing signal for recommendations, only with "accept all" consent. Fire and forget. */
export function track(type: EventType, slug: string): void {
  try {
    if (getConsent() !== "all") return;
    apiFetch<void>("/api/events", { json: { type, slug } }).catch(() => {});
  } catch {
    // never let analytics break the page
  }
}

/** Consent withdrawn: the API forgets this browser's events and the long-lived recently viewed list goes. */
export async function forgetBrowsing(): Promise<void> {
  recentlyViewed.clearLocal();
  try {
    await apiFetch<void>("/api/events/forget", { method: "POST" });
  } catch {
    // retried the next time they choose "essential only"
  }
}
