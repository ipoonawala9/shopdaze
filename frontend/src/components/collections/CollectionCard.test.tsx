import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import type { Collection } from "@/lib/types";
import { CollectionCard } from "./CollectionCard";

const base: Collection = {
  slug: "whats-on-the-menu", name: "what's on the menu?", description: "our first drop", bannerUrl: "/lifestyle/group-1.webp",
  isNew: false, discountPercent: null, state: "LIVE", teaser: null,
};

describe("CollectionCard", () => {
  it("comingSoonShowsTeaserAndNoDiscountChip", () => {
    render(<CollectionCard collection={{ ...base, slug: "christmas", name: "christmas", state: "COMING_SOON", teaser: "dropping 20 december", isNew: true, discountPercent: 25 }} />);
    expect(screen.getByRole("link")).toHaveAttribute("href", "/collections/christmas");
    expect(screen.getByText("coming soon")).toBeInTheDocument();
    expect(screen.getByText("dropping 20 december")).toBeInTheDocument();
    expect(screen.queryByText(/% off/)).toBeNull();
    expect(screen.queryByText("new")).toBeNull();
  });

  it("newAndDiscountChips", () => {
    render(<CollectionCard collection={{ ...base, isNew: true, discountPercent: 25 }} />);
    expect(screen.getByText("new")).toBeInTheDocument();
    expect(screen.getByText("25% off")).toBeInTheDocument();
    expect(screen.queryByText("coming soon")).toBeNull();
    expect(screen.getByText("our first drop")).toBeInTheDocument();
  });

  it("aLaunchedCollectionDropsItsTeaser", () => {
    render(<CollectionCard collection={{ ...base, teaser: "coming soon" }} />);
    expect(screen.queryByText("coming soon")).toBeNull();
    expect(screen.getByText("our first drop")).toBeInTheDocument();
  });

  it("noBannerShowsName", () => {
    const { container } = render(<CollectionCard collection={{ ...base, bannerUrl: null }} />);
    expect(container.querySelector("img")).toBeNull();
    expect(screen.getByRole("heading", { name: "what's on the menu?" })).toBeInTheDocument();
  });
});
