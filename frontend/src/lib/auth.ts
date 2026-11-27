export type Me = { id: string; email: string; fullName: string; phone: string | null; emailVerified: boolean };

/** Only same-site paths are allowed as a post-login destination (prevents open redirects). */
export function safeNext(raw: string | null | undefined, fallback = "/account"): string {
  if (!raw || !raw.startsWith("/") || raw.startsWith("//") || raw.startsWith("/\\")) return fallback;
  try {
    const base = "https://same-site.invalid";
    const url = new URL(raw, base);
    return url.origin === base ? `${url.pathname}${url.search}` : fallback;
  } catch {
    return fallback;
  }
}
