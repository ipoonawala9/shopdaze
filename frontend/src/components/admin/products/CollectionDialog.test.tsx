import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

// One router for the whole file: a new object per render would make adminFetch (and every effect using it) change each render.
vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/collections" };
});

import type { AdminCollectionView } from "@/lib/admin/types";
import { json, problem, renderAdmin, routeFetch, sent } from "@/test/admin";
import { CollectionDialog } from "./CollectionDialog";

const summer: AdminCollectionView = {
  id: "k-summer", slug: "summer", name: "summer", description: null, bannerUrl: null, sortOrder: 2, productCount: 4,
  isNew: false, discountPercent: null, state: "LIVE", teaser: null,
  updatedAt: "2026-12-01T10:15:30.123456Z",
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
    renderAdmin(<CollectionDialog collection={summer} onClose={vi.fn()} onSaved={onSaved} onReload={vi.fn()} />);

    expect(screen.queryByText(/off MRP/)).not.toBeInTheDocument();
    await user.type(screen.getByLabelText("discount %"), "25");
    expect(screen.getByText("prices in this collection show 25% off MRP")).toBeInTheDocument();
    await user.click(screen.getByRole("checkbox", { name: "mark as new" }));
    await user.click(screen.getByRole("button", { name: "save collection" }));

    await waitFor(() => expect(onSaved).toHaveBeenCalledTimes(1));
    expect(sent(fetchMock, "PUT", "/api/admin/collections/k-summer")).toEqual([{
      name: "summer", slug: "summer", description: "", bannerUrl: null, sortOrder: 2, isNew: true, discountPercent: 25, state: "LIVE", teaser: "",
      expectedUpdatedAt: "2026-12-01T10:15:30.123456Z", // verbatim, microseconds and all
    }]);
  });

  it("staleSaveShowsReload", async () => {
    const user = userEvent.setup();
    routeFetch({ "PUT /api/admin/collections/k-summer": () => problem(409, "this collection changed since you opened it — reload to see the latest") });
    const onReload = vi.fn();
    const onSaved = vi.fn();
    renderAdmin(<CollectionDialog collection={summer} onClose={vi.fn()} onSaved={onSaved} onReload={onReload} />);
    await user.click(screen.getByRole("button", { name: "save collection" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("this collection changed since you opened it");
    expect(screen.queryByRole("button", { name: "save collection" })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "reload" }));
    expect(onReload).toHaveBeenCalledTimes(1);
    expect(onSaved).not.toHaveBeenCalled();
  });

  it("newCollectionsSendNoVersion", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({ "POST /api/admin/collections": () => json(201, summer) });
    renderAdmin(<CollectionDialog onClose={vi.fn()} onSaved={vi.fn()} onReload={vi.fn()} />);
    await user.type(screen.getByLabelText("name"), "summer");
    await user.click(screen.getByRole("button", { name: "save collection" }));
    await waitFor(() => expect(sent(fetchMock, "POST", "/api/admin/collections")).toHaveLength(1));
    expect(sent(fetchMock, "POST", "/api/admin/collections")[0]).not.toHaveProperty("expectedUpdatedAt");
  });

  it("stateHintsSayWhatReallyHappens", () => {
    renderAdmin(<CollectionDialog collection={summer} onClose={vi.fn()} onSaved={vi.fn()} onReload={vi.fn()} />);
    // The state belongs to the collection's page: its products keep their own status.
    for (const name of [/^coming soon/, /^hidden/]) {
      expect(screen.getByRole("radio", { name })).toHaveAccessibleName(/products/);
    }
    expect(screen.queryByText(/can't be bought/)).not.toBeInTheDocument();
    expect(screen.queryByText(/nowhere on the shop/)).not.toBeInTheDocument();
    expect(screen.getAllByText(/drafts until launch/)).toHaveLength(1);
  });

  it("discountOutOfRangeShowsError", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({});
    renderAdmin(<CollectionDialog collection={summer} onClose={vi.fn()} onSaved={vi.fn()} onReload={vi.fn()} />);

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
