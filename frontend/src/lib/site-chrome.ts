import "server-only";
import { connection } from "next/server";
import { serverFetch } from "@/lib/server-api";
import type { SiteChrome } from "@/lib/types";

/**
 * The shop's announcement, hero banners and footer details (GET /api/site, cached with the catalogue tag). Returns null
 * when the API can't be reached, so the shell still renders with its defaults.
 */
export async function getSiteChrome(): Promise<SiteChrome | null> {
  await connection();
  try {
    return await serverFetch<SiteChrome>("/api/site");
  } catch (e) {
    console.error("site chrome unavailable", e);
    return null;
  }
}
