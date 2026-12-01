import { createHmac, timingSafeEqual } from "node:crypto";
import { isValidAdminPath } from "./route";

/**
 * The proxy's proof that a request came in through the secret path. Only the server can compute it (an HMAC of
 * `ADMIN_PATH` keyed with `PROXY_SECRET`); the proxy strips any copy a client sends and sets it on real console
 * rewrites, and the console layout renders nothing without it. node:crypto keeps this module off the client.
 */
export const ADMIN_GATE_HEADER = "x-daze-admin-gate";

export function adminGateValue(adminPath: string, secret: string): string {
  return createHmac("sha256", secret).update(`daze-admin-console:${adminPath}`).digest("base64url");
}

/** True only for the exact value for this `ADMIN_PATH` and `PROXY_SECRET`, compared in constant time. */
export function gateMatches(received: string | null | undefined, adminPath: string | undefined, secret: string | undefined): boolean {
  if (!received || !secret || !isValidAdminPath(adminPath)) return false;
  const expected = Buffer.from(adminGateValue(adminPath, secret));
  const actual = Buffer.from(received);
  return actual.length === expected.length && timingSafeEqual(actual, expected);
}
