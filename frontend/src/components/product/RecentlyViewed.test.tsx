import { render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { ProductCardData } from "@/lib/types";

vi.mock("./ProductCard", () => ({ ProductCard: ({ product }: { product: ProductCardData }) => <p>{product.name}</p> }));
import { RecentlyViewed } from "./RecentlyViewed";

describe("RecentlyViewed", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    sessionStorage.clear();
  });

  it("recentlyViewedSkipsThisProduct", async () => {
    sessionStorage.setItem("daze_recent", JSON.stringify(["cherry-berry-top", "lemonade-set", "avocado-set"]));
    const fetchMock = vi.fn<(url: string) => Promise<Response>>(async () => new Response(JSON.stringify({
      items: [{ slug: "lemonade-set", name: "lemonade set" }, { slug: "avocado-set", name: "avocado set" }],
      total: 2, page: 0, pageSize: 2, facets: { sizes: [], colours: [], minPrice: 0, maxPrice: 0 },
    }), { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);
    render(<RecentlyViewed slug="cherry-berry-top" />);
    expect(await screen.findByRole("heading", { name: "recently viewed" })).toBeInTheDocument();
    expect(fetchMock.mock.calls[0][0]).toBe("/api/products?slugs=lemonade-set%2Cavocado-set");
    expect(screen.getByText("avocado set")).toBeInTheDocument();
  });

  it("recentlyViewedHiddenWhenEmpty", async () => {
    sessionStorage.setItem("daze_recent", JSON.stringify(["cherry-berry-top"]));
    const fetchMock = vi.fn();
    vi.stubGlobal("fetch", fetchMock);
    const { container } = render(<RecentlyViewed slug="cherry-berry-top" />);
    await new Promise((r) => setTimeout(r, 20));
    expect(fetchMock).not.toHaveBeenCalled();
    expect(container).toBeEmptyDOMElement();
  });

  it("hiddenWhenTheRequestFails", async () => {
    sessionStorage.setItem("daze_recent", JSON.stringify(["lemonade-set"]));
    const fetchMock = vi.fn(async () => new Response("{}", { status: 503 }));
    vi.stubGlobal("fetch", fetchMock);
    const { container } = render(<RecentlyViewed slug="cherry-berry-top" />);
    await waitFor(() => expect(fetchMock).toHaveBeenCalled());
    expect(container).toBeEmptyDOMElement();
  });
});
