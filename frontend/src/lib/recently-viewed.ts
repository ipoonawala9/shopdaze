import { getConsent } from "./consent";

const KEY = "daze_recent";
const MAX = 12;

/** With "accept all" the list survives visits (localStorage); otherwise it lasts for the tab (sessionStorage). */
function store(): Storage | null {
  try {
    return getConsent() === "all" ? window.localStorage : window.sessionStorage;
  } catch {
    return null;
  }
}

function read(s: Storage | null): string[] {
  try {
    const v: unknown = JSON.parse(s?.getItem(KEY) ?? "[]");
    return Array.isArray(v) ? v.filter((x): x is string => typeof x === "string").slice(0, MAX) : [];
  } catch {
    return [];
  }
}

export const recentlyViewed = {
  /** Newest first, no duplicates, at most 12 slugs. */
  list(): string[] {
    return read(store());
  },
  push(slug: string): void {
    const s = store();
    try {
      s?.setItem(KEY, JSON.stringify([slug, ...read(s).filter((x) => x !== slug)].slice(0, MAX)));
    } catch {
      // storage full or blocked: recently viewed is a nicety
    }
  },
  /** Consent withdrawn: drop the copy that outlives the tab. */
  clearLocal(): void {
    try {
      window.localStorage.removeItem(KEY);
    } catch {
      // blocked storage holds nothing to clear
    }
  },
};
