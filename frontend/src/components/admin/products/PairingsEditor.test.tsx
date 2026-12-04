import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/products/p-top" };
});

import { json, renderAdmin, routeFetch, sent } from "@/test/admin";
import { PairingsEditor } from "./PairingsEditor";

const row = (id: string, name: string, status = "ACTIVE") => ({
  id, slug: name.toLowerCase().replaceAll(" ", "-"), name, status, salePricePaise: 90000, pricePaise: 90000, mrpPaise: 90000,
  stockTotal: 5, imageUrl: `/img/${id}.webp`, updatedAt: "2026-12-01T10:00:00Z",
});
const pin = (id: string, name: string, status = "ACTIVE") => ({ productId: id, slug: name.toLowerCase().replaceAll(" ", "-"), name, status, imageUrl: null });

const catalogue = [
  row("p-top", "Cherry Berry Top"), row("p-pants", "Pina Colada Pants"), row("p-set", "Avocado Set"),
  row("p-lem", "Lemonade Set"), row("p-dress", "Rosie Sip Mini Dress"), row("p-van", "Vanilla Latte Mini Dress"),
  row("p-old", "Old Top", "ARCHIVED"),
];

describe("PairingsEditor", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("addsReordersAndSaves", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({
      "GET /api/admin/products/p-top/pairings": () => json(200, [pin("p-pants", "Pina Colada Pants")]),
      "GET /api/admin/products": (u) => {
        const q = new URL(u, "http://x").searchParams.get("q")!.toLowerCase();
        const items = catalogue.filter((c) => c.name.toLowerCase().includes(q));
        return json(200, { items, page: 0, size: 20, total: items.length });
      },
      "PUT /api/admin/products/p-top/pairings": (_u, init) => {
        const ids = (JSON.parse(String(init.body)) as { productIds: string[] }).productIds;
        return json(200, ids.map((id) => pin(id, catalogue.find((c) => c.id === id)!.name)));
      },
    });
    renderAdmin(<PairingsEditor productId="p-top" />);

    expect(await screen.findByText("Pina Colada Pants")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "save pairings" })).toBeDisabled();

    await user.type(screen.getByRole("searchbox", { name: "find a piece to pin" }), "set");
    expect(await screen.findByRole("button", { name: "pin Avocado Set" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "pin Cherry Berry Top" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "pin Pina Colada Pants" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "pin Old Top" })).not.toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "pin Avocado Set" }));
    await user.click(screen.getByRole("button", { name: "move Avocado Set up" }));
    await user.click(screen.getByRole("button", { name: "save pairings" }));

    expect(await screen.findByText("saved")).toBeInTheDocument();
    expect(sent(fetchMock, "PUT", "/api/admin/products/p-top/pairings")).toEqual([{ productIds: ["p-set", "p-pants"] }]);

    await user.click(screen.getByRole("button", { name: "remove Pina Colada Pants" }));
    expect(screen.queryByRole("button", { name: "remove Pina Colada Pants" })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "save pairings" })).toBeEnabled();
  });

  it("stopsAtFour", async () => {
    const user = userEvent.setup();
    routeFetch({
      "GET /api/admin/products/p-top/pairings": () => json(200, [
        pin("p-pants", "Pina Colada Pants"), pin("p-set", "Avocado Set"), pin("p-lem", "Lemonade Set"), pin("p-dress", "Rosie Sip Mini Dress"),
      ]),
      "GET /api/admin/products": () => json(200, { items: catalogue, page: 0, size: 20, total: catalogue.length }),
    });
    renderAdmin(<PairingsEditor productId="p-top" />);
    expect(await screen.findByText("Rosie Sip Mini Dress")).toBeInTheDocument();
    await user.type(screen.getByRole("searchbox", { name: "find a piece to pin" }), "dress");
    expect(await screen.findByRole("button", { name: "pin Vanilla Latte Mini Dress" })).toBeDisabled();
    expect(screen.getByText("4 pinned — remove one to pin another")).toBeInTheDocument();
  });
});
