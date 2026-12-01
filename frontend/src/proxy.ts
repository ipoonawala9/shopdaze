import { type NextRequest, NextResponse } from "next/server";
import { resolveAdminRoute } from "@/lib/admin/route";

/** No route matches this, so rewriting here renders the storefront's normal 404 page with a 404 status. */
const NO_SUCH_PAGE = "/_daze-not-found";

const CONSOLE_HEADERS = {
  "X-Robots-Tag": "noindex, nofollow",
  "Cache-Control": "no-store",
  "Referrer-Policy": "no-referrer",
};

/**
 * The admin console's secret path: `/{ADMIN_PATH}/…` is served from `/admin-console/…`, and `/admin-console` itself is
 * the normal 404. With `ADMIN_PATH` unset or invalid, the console is off. Everything else passes untouched.
 */
export function proxy(request: NextRequest) {
  const route = resolveAdminRoute(request.nextUrl.pathname, process.env.ADMIN_PATH);
  if (route.kind === "pass") return NextResponse.next();
  if (route.kind === "hidden") return NextResponse.rewrite(new URL(NO_SUCH_PAGE, request.url));

  const target = request.nextUrl.clone();
  target.pathname = route.target;
  const response = NextResponse.rewrite(target);
  for (const [name, value] of Object.entries(CONSOLE_HEADERS)) response.headers.set(name, value);
  return response;
}

export const config = {
  // Skips the API proxy, the revalidation hook, Next's own files and anything with a file extension.
  matcher: ["/((?!api(?:/|$)|internal(?:/|$)|_next/|.*\\.[^/]+$).*)"],
};
