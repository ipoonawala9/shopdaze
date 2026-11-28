import { readCookie } from "./cookies";

/** An error response from the Dazé API (RFC 9457 problem details). */
export class ApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly detail: string,
    public readonly errors?: Record<string, string>,
    /** The full problem response, for endpoints that return extra fields (e.g. the bag on a 409). */
    public readonly body?: Record<string, unknown>,
  ) {
    super(detail);
    this.name = "ApiError";
  }
}

type ApiInit = RequestInit & { json?: unknown };

const SAFE_METHODS = new Set(["GET", "HEAD", "OPTIONS"]);

async function ensureCsrfCookie(): Promise<string | null> {
  let token = readCookie("XSRF-TOKEN");
  if (!token) {
    await fetch("/api/csrf", { credentials: "same-origin" });
    token = readCookie("XSRF-TOKEN");
  }
  return token;
}

/** Browser-side call to the API through the same-origin proxy. Adds CSRF on state-changing requests. */
export async function apiFetch<T>(path: string, init: ApiInit = {}): Promise<T> {
  const { json, ...rest } = init;
  const method = (rest.method ?? (json !== undefined ? "POST" : "GET")).toUpperCase();
  const headers = new Headers(rest.headers);
  let body = rest.body;
  if (json !== undefined) {
    headers.set("Content-Type", "application/json");
    body = JSON.stringify(json);
  }
  if (!SAFE_METHODS.has(method)) {
    const token = await ensureCsrfCookie();
    if (token) headers.set("X-XSRF-TOKEN", token);
  }

  const res = await fetch(path, { ...rest, method, headers, body, credentials: "same-origin" });
  if (res.status === 204) return undefined as T;

  const contentType = res.headers.get("content-type") ?? "";
  const data = contentType.includes("json") ? await res.json().catch(() => null) : null;
  if (!res.ok) {
    throw new ApiError(res.status, data?.detail ?? "something went wrong — please try again", data?.errors, data ?? undefined);
  }
  return data as T;
}
