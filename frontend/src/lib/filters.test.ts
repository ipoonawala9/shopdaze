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

  it("drops numbers the API would reject (huge or exponent overflow)", () => {
    expect(parseFilters(new URLSearchParams("page=1e12&minPrice=1e30&maxPrice=50000"))).toEqual({ maxPrice: 50000 });
  });

  it("builds the API query with category and collection", () => {
    const q = toApiQuery({ sizes: ["S"], sort: "newest" }, { category: "sets" });
    expect(new URLSearchParams(q).get("category")).toBe("sets");
    expect(new URLSearchParams(q).get("sizes")).toBe("S");
    expect(new URLSearchParams(q).get("sort")).toBe("newest");
  });
});
