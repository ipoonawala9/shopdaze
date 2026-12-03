import { existsSync, readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { INDIAN_STATES } from "./states";

const ok = (body: unknown) => new Response(JSON.stringify(body), { status: 200 });

describe("lookupPincode", () => {
  let lookupPincode: typeof import("./pincodes").lookupPincode;
  const fetchMock = vi.fn();
  beforeEach(async () => {
    vi.resetModules();
    fetchMock.mockReset();
    vi.stubGlobal("fetch", fetchMock);
    ({ lookupPincode } = await import("./pincodes"));
  });
  afterEach(() => vi.unstubAllGlobals());

  it("findsAPincode", async () => {
    fetchMock.mockResolvedValue(ok({ "411037": ["Pune", "Maharashtra"] }));
    expect(await lookupPincode("411037")).toEqual({ city: "Pune", state: "Maharashtra" });
    expect(fetchMock).toHaveBeenCalledWith("/pincodes/41.json");
  });

  it("unknownIsNull", async () => {
    fetchMock.mockResolvedValue(ok({}));
    expect(await lookupPincode("411999")).toBeNull();
    expect(await lookupPincode("41103")).toBeNull();
    expect(await lookupPincode("011037")).toBeNull();
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it("networkErrorIsNullAndRetried", async () => {
    fetchMock.mockRejectedValueOnce(new Error("offline")).mockResolvedValueOnce(new Response("", { status: 404 }))
      .mockResolvedValueOnce(ok({ "411037": ["Pune", "Maharashtra"] }));
    expect(await lookupPincode("411037")).toBeNull();
    expect(await lookupPincode("411037")).toBeNull();
    expect(await lookupPincode("411037")).not.toBeNull();
  });

  it("oneFetchPerPrefix", async () => {
    fetchMock.mockResolvedValue(ok({ "411037": ["Pune", "Maharashtra"], "411038": ["Pune", "Maharashtra"] }));
    await Promise.all([lookupPincode("411037"), lookupPincode("411038")]);
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });
});

describe("the committed pincode files", () => {
  it("realData", () => {
    const dir = path.resolve(__dirname, "../../public/pincodes");
    expect(existsSync(dir), "public/pincodes hasn't been generated — see docs/pincodes.md").toBe(true);
    const all: Record<string, [string, string]> = {};
    for (const f of readdirSync(dir).filter((n) => n.endsWith(".json"))) {
      const part = JSON.parse(readFileSync(path.join(dir, f), "utf8"));
      for (const pin of Object.keys(part)) expect(pin.slice(0, 2)).toBe(f.slice(0, 2));
      Object.assign(all, part);
    }
    expect(all["411037"]).toEqual(["Pune", "Maharashtra"]);
    expect(all["400050"]).toEqual(["Mumbai", "Maharashtra"]);
    expect(all["700107"], "a Kolkata pincode the directory files under the Andamans").toBeUndefined();
    expect(all["500108"]).toBeUndefined();
    expect(all["177001"]?.[0]).toBe("Hamirpur");
    expect(all["422001"]?.[0]).toBe("Nashik");
    expect(all["495001"]?.[0]).toBe("Bilaspur");
    expect(Object.keys(all).length).toBeGreaterThan(18_000);
    const states = new Set<string>(INDIAN_STATES);
    for (const [city, state] of Object.values(all)) {
      expect(states.has(state), state).toBe(true);
      expect(city).toMatch(/^[\x20-\x7E]{2,}$/);
    }
  });
});
