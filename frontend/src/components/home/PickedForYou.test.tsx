import { render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { ProductCardData } from "@/lib/types";

vi.mock("@/components/product/ProductCard", () => ({ ProductCard: ({ product }: { product: ProductCardData }) => <p>{product.name}</p> }));
import { PickedForYou } from "./PickedForYou";

const reply = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

describe("PickedForYou", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    sessionStorage.clear();
  });

  it("pickedForYouSendsRecentAndTitlesByReason", async () => {
    sessionStorage.setItem("daze_recent", JSON.stringify(["lemonade-set", "cherry-berry-top"]));
    const fetchMock = vi.fn<(url: string) => Promise<Response>>(async () => reply({ reason: "picked for you", items: [{ slug: "avocado-set", name: "avocado set" }] }));
    vi.stubGlobal("fetch", fetchMock);
    render(<PickedForYou />);
    expect(await screen.findByRole("heading", { name: "picked for you" })).toBeInTheDocument();
    expect(fetchMock.mock.calls[0][0]).toBe("/api/recommendations/for-you?recent=lemonade-set%2Ccherry-berry-top");
    expect(screen.getByText("avocado set")).toBeInTheDocument();
  });

  it("titlesBestsellersWithNoHistory", async () => {
    const fetchMock = vi.fn<(url: string) => Promise<Response>>(async () => reply({ reason: "bestsellers", items: [{ slug: "pina-colada-pants", name: "pina colada pants" }] }));
    vi.stubGlobal("fetch", fetchMock);
    render(<PickedForYou />);
    expect(await screen.findByRole("heading", { name: "bestsellers" })).toBeInTheDocument();
    expect(fetchMock.mock.calls[0][0]).toBe("/api/recommendations/for-you");
  });

  it("pickedForYouHidesOnError", async () => {
    const fetchMock = vi.fn(async () => reply({ detail: "nope" }, 503));
    vi.stubGlobal("fetch", fetchMock);
    const { container } = render(<PickedForYou />);
    await waitFor(() => expect(fetchMock).toHaveBeenCalled());
    await waitFor(() => expect(container).toBeEmptyDOMElement());
  });
});
