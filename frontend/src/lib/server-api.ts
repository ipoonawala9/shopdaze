import "server-only";
import { cacheLife, cacheTag } from "next/cache";

export class NotFoundError extends Error {}

function config() {
  const origin = process.env.API_ORIGIN;
  const secret = process.env.PROXY_SECRET;
  if (!origin || !secret) throw new Error("API_ORIGIN and PROXY_SECRET must be set");
  return { origin, secret };
}

/** Uncached server-side call to the API. Throws NotFoundError on 404. */
export async function serverFetchFresh<T>(path: string): Promise<T> {
  const { origin, secret } = config();
  const res = await fetch(`${origin}${path}`, {
    headers: { "X-Daze-Proxy-Secret": secret, Accept: "application/json" },
    cache: "no-store",
  });
  if (res.status === 404) throw new NotFoundError(path);
  if (!res.ok) throw new Error(`api ${res.status} for ${path}`);
  return (await res.json()) as T;
}

/** Cached catalogue/content read (a few minutes), shared across visitors. Tag: "catalog". */
export async function serverFetch<T>(path: string): Promise<T> {
  "use cache";
  cacheLife("minutes");
  cacheTag("catalog");
  return serverFetchFresh<T>(path);
}
