import { type NextRequest, NextResponse } from "next/server";
import { ADMIN_GATE_HEADER, adminGateValue } from "@/lib/admin/gate";
import { resolveAdminRoute } from "@/lib/admin/route";

/** No route matches this, so rewriting here renders the storefront's normal 404 page with a 404 status. */
const NO_SUCH_PAGE = "/_daze-not-found";

const CONSOLE_HEADERS = {
  "X-Robots-Tag": "noindex, nofollow",
  "Cache-Control": "no-store",
  "Referrer-Policy": "no-referrer",
};

/** The incoming request headers without any client-sent gate; null when there was none to remove. */
function withoutGate(request: NextRequest): Headers | null {
  if (!request.headers.has(ADMIN_GATE_HEADER)) return null;
  const headers = new Headers(request.headers);
  headers.delete(ADMIN_GATE_HEADER);
  return headers;
}

function notFoundPage(request: NextRequest) {
  const headers = withoutGate(request);
  return NextResponse.rewrite(new URL(NO_SUCH_PAGE, request.url), headers ? { request: { headers } } : undefined);
}

/**
 * The admin console's secret path: `/{ADMIN_PATH}/…` is served from `/admin-console/…` with a gate header only the
 * server can compute, and `/admin-console` itself is the normal 404. With `ADMIN_PATH` unset or invalid (or no
 * `PROXY_SECRET` to sign the gate), the console is off. Everything else passes, minus any client-sent gate header.
 */
export function proxy(request: NextRequest) {
  const adminPath = process.env.ADMIN_PATH;
  const route = resolveAdminRoute(request.nextUrl.pathname, adminPath);

  if (route.kind === "pass") {
    const headers = withoutGate(request);
    return headers ? NextResponse.next({ request: { headers } }) : NextResponse.next();
  }
  const secret = process.env.PROXY_SECRET;
  if (route.kind === "hidden" || !secret || !adminPath) return notFoundPage(request);

  const headers = new Headers(request.headers);
  headers.set(ADMIN_GATE_HEADER, adminGateValue(adminPath, secret));
  const target = request.nextUrl.clone();
  target.pathname = route.target;
  const response = NextResponse.rewrite(target, { request: { headers } });
  for (const [name, value] of Object.entries(CONSOLE_HEADERS)) response.headers.set(name, value);
  return response;
}

export const config = {
  matcher: [
    // Skips the API proxy, the revalidation hook, Next's own files and anything with a file extension…
    "/((?!api(?:/|$)|internal(?:/|$)|_next/|.*\\.[^/]+$).*)",
    // …except under the internal path, which always goes through here so it can never be reached directly.
    "/admin-console",
    "/admin-console/:path*",
  ],
};
