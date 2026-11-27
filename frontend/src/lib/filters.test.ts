import { describe, expect, it } from "vitest";
import { parseFilters, toApiQuery, toSearchParams } from "./filters";

describe("filters", () => {
  it("round-trips through the URL without loss", () => {
    const f = { sizes: ["S", "M"], colours: ["white"], minPrice: 50000, sort: "price_asc" as const, page: 2 };
    expect(parseFilters(toSearchParams(f))).toEqual(f);
  });

  it("omits empty values", () => {
    expect(toSearchParams({ sizes: [], colours: [], page: 0 }).toString()).toBe("");
  });

  it("drops invalid values instead of failing", () => {
    const parsed = parseFilters(new URLSearchParams("sort=bogus&sizes=XXL,M&minPrice=abc&page=-3&onSale=true"));
    expect(parsed).toEqual({ sizes: ["M"], onSale: true });
  });

  it("builds the API query with category and collection", () => {
    const q = toApiQuery({ sizes: ["S"], sort: "newest" }, { category: "sets" });
    expect(new URLSearchParams(q).get("category")).toBe("sets");
    expect(new URLSearchParams(q).get("sizes")).toBe("S");
    expect(new URLSearchParams(q).get("sort")).toBe("newest");
  });
});
