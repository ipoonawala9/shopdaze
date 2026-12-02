import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { Collection, ProductCardData, ProductPage } from "@/lib/types";

const { serverFetch } = vi.hoisted(() => ({ serverFetch: vi.fn() }));
vi.mock("@/lib/server-api", () => ({ serverFetch }));
vi.mock("next/server", () => ({ connection: async () => {} }));
vi.mock("@/components/product/ProductGrid", () => ({ ProductGrid: ({ products }: { products: ProductCardData[] }) => <p>{products.length} products</p> }));
import { FeaturedCollection, pickFeatured } from "./FeaturedCollection";

const c = (slug: string, extra: Partial<Collection> = {}): Collection => ({
  slug, name: slug, description: null, bannerUrl: null, isNew: false, discountPercent: null, state: "LIVE", teaser: null, ...extra,
});
const page = (n: number): ProductPage => ({
  items: Array.from({ length: n }, (_, i) => ({ slug: `p${i}` }) as ProductCardData), total: n, page: 0, pageSize: 6,
  facets: { sizes: [], colours: [], minPrice: 0, maxPrice: 0 },
});

describe("pickFeatured", () => {
  it("skipsComingSoonAndEmptyCollections", async () => {
    const load = vi.fn(async (slug: string) => page(slug === "full" ? 2 : 0));
    const picked = await pickFeatured([c("christmas", { state: "COMING_SOON" }), c("empty"), c("full")], load);
    expect(picked?.collection.slug).toBe("full");
    expect(load.mock.calls.map(([s]) => s)).toEqual(["empty", "full"]);
  });

  it("stopsAfterThree", async () => {
    const load = vi.fn(async () => page(0));
    expect(await pickFeatured([c("a"), c("b"), c("c"), c("d")], load)).toBeNull();
    expect(load).toHaveBeenCalledTimes(3);
  });
});

describe("FeaturedCollection", () => {
  it("titleIsTheCollectionNameWithNoKicker", async () => {
    serverFetch.mockImplementation(async (path: string) => path === "/api/collections"
      ? [c("whats-on-the-menu", { name: "what's on the menu?", discountPercent: 25 })] : page(6));
    const { container } = render(await FeaturedCollection());
    expect(screen.getByRole("heading", { name: "what's on the menu?" })).toBeInTheDocument();
    expect(screen.getByText("25% off")).toBeInTheDocument();
    expect(screen.getByText("6 products")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "see it all" })).toHaveAttribute("href", "/collections/whats-on-the-menu");
    expect(container.textContent).not.toMatch(/the drop|collection 1/);
  });

  it("noCollectionShowsTheNewestPieces", async () => {
    serverFetch.mockImplementation(async (path: string) => path === "/api/collections" ? [] : page(4));
    render(await FeaturedCollection());
    expect(screen.getByRole("heading", { name: "shop all" })).toBeInTheDocument();
    expect(serverFetch).toHaveBeenCalledWith("/api/products?sort=newest&pageSize=6");
    expect(screen.getByRole("link", { name: "see it all" })).toHaveAttribute("href", "/shop");
  });
});
