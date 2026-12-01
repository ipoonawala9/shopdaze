/**
 * The console lives at `/admin-console` inside the app but is only reachable at `/{ADMIN_PATH}`, a secret set in the
 * environment. The proxy rewrites the secret path in and makes the real one a plain 404. Defence in depth, not the
 * control: every admin API call still needs a verified admin session.
 */
export const ADMIN_INTERNAL = "/admin-console";

const VALID_ADMIN_PATH = /^[A-Za-z0-9_-]{16,64}$/;

export type AdminRoute = { kind: "admin"; target: string } | { kind: "hidden" } | { kind: "pass" };

/** 16–64 URL-safe characters, and never one that starts like the internal path (which is always hidden). */
export function isValidAdminPath(adminPath: string | undefined): adminPath is string {
  return typeof adminPath === "string" && VALID_ADMIN_PATH.test(adminPath)
    && !adminPath.toLowerCase().startsWith(ADMIN_INTERNAL.slice(1));
}

function decoded(pathname: string): string {
  try {
    return decodeURIComponent(pathname);
  } catch {
    return pathname;
  }
}

export function resolveAdminRoute(pathname: string, adminPath: string | undefined): AdminRoute {
  // Compare the internal path loosely (decoded, any case), so no spelling of it reaches the console directly.
  if (decoded(pathname).toLowerCase().startsWith(ADMIN_INTERNAL)) return { kind: "hidden" };
  if (!isValidAdminPath(adminPath)) return { kind: "pass" };

  const prefix = `/${adminPath}`;
  if (pathname === prefix || pathname.startsWith(`${prefix}/`)) {
    return { kind: "admin", target: ADMIN_INTERNAL + pathname.slice(prefix.length) };
  }
  return { kind: "pass" };
}
