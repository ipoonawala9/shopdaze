import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { ProductCardData } from "@/lib/types";

const { serverFetch } = vi.hoisted(() => ({ serverFetch: vi.fn() }));
vi.mock("@/lib/server-api", () => ({ serverFetch }));
vi.mock("./ProductCard", () => ({ ProductCard: ({ product }: { product: ProductCardData }) => <p>{product.name}</p> }));
import { RecommendationRows } from "./RecommendationRows";

const card = (slug: string) => ({ slug, name: slug.replaceAll("-", " ") }) as ProductCardData;

describe("RecommendationRows", () => {
  it("showsBothRowsInOrder", async () => {
    serverFetch.mockResolvedValue({ completeTheLook: [card("pina-colada-pants")], youMayAlsoLike: [card("avocado-set"), card("lemonade-set")] });
    render(await RecommendationRows({ slug: "cherry-berry-top" }));
    expect(serverFetch).toHaveBeenCalledWith("/api/products/cherry-berry-top/recommendations");
    const headings = screen.getAllByRole("heading").map((h) => h.textContent);
    expect(headings).toEqual(["complete the look", "you may also like"]);
    expect(screen.getByText("pina colada pants")).toBeInTheDocument();
    expect(screen.getByText("lemonade set")).toBeInTheDocument();
  });

  it("hidesEmptyCompleteTheLook", async () => {
    serverFetch.mockResolvedValue({ completeTheLook: [], youMayAlsoLike: [card("avocado-set")] });
    render(await RecommendationRows({ slug: "lemonade-set" }));
    expect(screen.queryByRole("heading", { name: "complete the look" })).not.toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "you may also like" })).toBeInTheDocument();
  });

  it("rendersNothingWhenTheApiFails", async () => {
    serverFetch.mockRejectedValue(new Error("api 503"));
    const { container } = render(await RecommendationRows({ slug: "lemonade-set" }));
    expect(container).toBeEmptyDOMElement();
  });
});
