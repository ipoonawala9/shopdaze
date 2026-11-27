import type { NextRequest } from "next/server";

/**
 * Same-origin proxy to the Spring Boot API. Adds the shared proxy secret and the real client IP,
 * so the API can refuse anything that didn't come through the storefront. Never forwards
 * provider webhooks (they go straight to the API) or test routes (unless explicitly enabled).
 */

const FORWARD_REQUEST_HEADERS = ["accept", "accept-language", "content-type", "cookie", "user-agent", "x-xsrf-token"];
const DROP_RESPONSE_HEADERS = new Set([
  "connection", "keep-alive", "transfer-encoding", "te", "trailer", "upgrade",
  "content-encoding", "content-length", "set-cookie",
]);
const MAX_BODY_BYTES = 1_000_000;

type Ctx = { params: Promise<{ path: string[] }> };

function notFound() {
  return Response.json({ status: 404, title: "Not Found", detail: "not found" }, { status: 404 });
}

function clientIp(req: NextRequest): string {
  const header = (process.env.CLIENT_IP_HEADER || "x-forwarded-for").toLowerCase();
  const raw = req.headers.get(header) ?? req.headers.get("x-real-ip") ?? "";
  return raw.split(",")[0].trim();
}

async function proxy(req: NextRequest, ctx: Ctx): Promise<Response> {
  const { path } = await ctx.params;
  if (!path?.length || path.some((s) => s === ".." || s === "." || s === "")) return notFound();
  if (path[0] === "webhooks") return notFound();
  if (path[0] === "test" && process.env.ENABLE_TEST_ROUTES !== "1") return notFound();

  const origin = process.env.API_ORIGIN;
  const secret = process.env.PROXY_SECRET;
  if (!origin || !secret) {
    return Response.json({ status: 503, detail: "the shop is temporarily unavailable" }, { status: 503 });
  }

  const headers = new Headers();
  for (const name of FORWARD_REQUEST_HEADERS) {
    const value = req.headers.get(name);
    if (value) headers.set(name, value);
  }
  headers.set("x-daze-proxy-secret", secret);
  const ip = clientIp(req);
  if (ip) headers.set("x-daze-client-ip", ip);

  let body: ArrayBuffer | undefined;
  if (req.method !== "GET" && req.method !== "HEAD") {
    body = await req.arrayBuffer();
    if (body.byteLength > MAX_BODY_BYTES) {
      return Response.json({ status: 413, detail: "request too large" }, { status: 413 });
    }
  }

  const target = `${origin}/api/${path.map(encodeURIComponent).join("/")}${req.nextUrl.search}`;
  let upstream: Response;
  try {
    upstream = await fetch(target, { method: req.method, headers, body, redirect: "manual", cache: "no-store" });
  } catch {
    return Response.json({ status: 502, detail: "the shop is temporarily unavailable" }, { status: 502 });
  }

  const out = new Headers();
  upstream.headers.forEach((value, name) => {
    if (!DROP_RESPONSE_HEADERS.has(name.toLowerCase())) out.set(name, value);
  });
  for (const cookie of upstream.headers.getSetCookie()) out.append("set-cookie", cookie);

  return new Response(upstream.body, { status: upstream.status, headers: out });
}

export { proxy as DELETE, proxy as GET, proxy as PATCH, proxy as POST, proxy as PUT };
