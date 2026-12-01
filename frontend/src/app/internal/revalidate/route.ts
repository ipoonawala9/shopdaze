import { timingSafeEqual } from "node:crypto";
import { revalidateTag } from "next/cache";
import type { NextRequest } from "next/server";

/**
 * Called by the API after an admin changes the catalogue. Only the shared proxy secret opens it,
 * and only the "catalog" tag can be revalidated. Anything else looks like a page that isn't there.
 */

function notFound() {
  return Response.json({ status: 404, title: "Not Found", detail: "not found" }, { status: 404 });
}

function sameSecret(given: string | null, expected: string): boolean {
  if (!given) return false;
  const a = Buffer.from(given);
  const b = Buffer.from(expected);
  return a.length === b.length && timingSafeEqual(a, b);
}

export async function POST(req: NextRequest): Promise<Response> {
  const expected = process.env.PROXY_SECRET;
  if (!expected || !sameSecret(req.headers.get("x-daze-proxy-secret"), expected)) return notFound();

  let tag: unknown;
  try {
    tag = ((await req.json()) as { tag?: unknown } | null)?.tag;
  } catch {
    return notFound();
  }
  if (tag !== "catalog") return notFound();

  // { expire: 0 }: the next visitor gets fresh data, not a stale page (updateTag is Server Actions only).
  revalidateTag("catalog", { expire: 0 });
  return Response.json({ revalidated: true });
}
