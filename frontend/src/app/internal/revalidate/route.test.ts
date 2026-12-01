// @vitest-environment node
import { NextRequest } from "next/server";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const { revalidateTag } = vi.hoisted(() => ({ revalidateTag: vi.fn() }));
vi.mock("next/cache", () => ({ revalidateTag }));

import { POST } from "./route";

const SECRET = "s3cret-s3cret-s3cret-s3cret-s3cret";

function request(secret: string | null, body: unknown) {
  const headers: Record<string, string> = { "content-type": "application/json" };
  if (secret !== null) headers["x-daze-proxy-secret"] = secret;
  return new NextRequest("http://shop.test/internal/revalidate", { method: "POST", headers, body: JSON.stringify(body) });
}

describe("internal revalidate route", () => {
  beforeEach(() => {
    vi.stubEnv("PROXY_SECRET", SECRET);
    revalidateTag.mockReset();
  });
  afterEach(() => vi.unstubAllEnvs());

  it("wrongSecretIs404", async () => {
    for (const secret of ["wrong", SECRET + "x", "", null]) {
      const res = await POST(request(secret, { tag: "catalog" }));
      expect(res.status).toBe(404);
    }
    expect(revalidateTag).not.toHaveBeenCalled();
  });

  it("unknownTagIs404", async () => {
    const res = await POST(request(SECRET, { tag: "orders" }));
    expect(res.status).toBe(404);
    expect((await POST(request(SECRET, {}))).status).toBe(404);
    expect(revalidateTag).not.toHaveBeenCalled();
  });

  it("goodRequestRevalidates", async () => {
    const res = await POST(request(SECRET, { tag: "catalog" }));
    expect(res.status).toBe(200);
    expect(revalidateTag).toHaveBeenCalledWith("catalog", { expire: 0 });
  });

  it("is 404 when the secret is not configured", async () => {
    vi.stubEnv("PROXY_SECRET", "");
    expect((await POST(request("", { tag: "catalog" }))).status).toBe(404);
    expect(revalidateTag).not.toHaveBeenCalled();
  });
});
