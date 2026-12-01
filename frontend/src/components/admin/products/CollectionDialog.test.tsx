import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

// One router for the whole file: a new object per render would make adminFetch (and every effect using it) change each render.
vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/collections" };
});

import type { AdminCollectionView } from "@/lib/admin/types";
import { json, renderAdmin, routeFetch, sent } from "@/test/admin";
import { CollectionDialog } from "./CollectionDialog";

const summer: AdminCollectionView = {
  id: "k-summer", slug: "summer", name: "summer", description: null, bannerUrl: null, sortOrder: 2, productCount: 4,
  isNew: false, discountPercent: null, state: "LIVE", teaser: null,
};

describe("CollectionDialog", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("discountShowsEffectLine", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({ "PUT /api/admin/collections/k-summer": () => json(200, { ...summer, discountPercent: 25, isNew: true }) });
    const onSaved = vi.fn();
    renderAdmin(<CollectionDialog collection={summer} onClose={vi.fn()} onSaved={onSaved} />);

    expect(screen.queryByText(/off MRP/)).not.toBeInTheDocument();
    await user.type(screen.getByLabelText("discount %"), "25");
    expect(screen.getByText("prices in this collection show 25% off MRP")).toBeInTheDocument();
    await user.click(screen.getByRole("checkbox", { name: "mark as new" }));
    await user.click(screen.getByRole("button", { name: "save collection" }));

    await waitFor(() => expect(onSaved).toHaveBeenCalledTimes(1));
    expect(sent(fetchMock, "PUT", "/api/admin/collections/k-summer")).toEqual([{
      name: "summer", slug: "summer", description: "", bannerUrl: null, sortOrder: 2, isNew: true, discountPercent: 25, state: "LIVE", teaser: "",
    }]);
  });

  it("discountOutOfRangeShowsError", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({});
    renderAdmin(<CollectionDialog collection={summer} onClose={vi.fn()} onSaved={vi.fn()} />);

    const discount = screen.getByLabelText("discount %");
    await user.type(discount, "95");
    expect(screen.getByText("the discount is 1% to 90%, or blank for none")).toBeInTheDocument();
    expect(discount).toHaveAttribute("aria-invalid", "true");
    expect(screen.queryByText(/off MRP/)).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "save collection" }));
    expect(fetchMock).not.toHaveBeenCalled();

    await user.clear(discount);
    await user.type(discount, "0");
    expect(screen.getByText("the discount is 1% to 90%, or blank for none")).toBeInTheDocument();
    await user.clear(discount);
    expect(screen.queryByText("the discount is 1% to 90%, or blank for none")).not.toBeInTheDocument();
  });
});
