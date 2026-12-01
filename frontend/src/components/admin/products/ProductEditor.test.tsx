import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

// One router for the whole file: a new object per render would make adminFetch (and every effect using it) change each render.
vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/products/p-1" };
});

import { problem, renderAdmin, routeFetch, sent } from "@/test/admin";
import { OPTIONS, product } from "./fixtures";
import { ProductEditor } from "./ProductEditor";

describe("ProductEditor", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("showsPercentOff", async () => {
    const user = userEvent.setup();
    renderAdmin(<ProductEditor product={product()} options={OPTIONS} onSaved={vi.fn()} onReload={vi.fn()} />);
    // ₹2,500 MRP, ₹2,000 sale
    expect(screen.getByText("20% off")).toBeInTheDocument();

    const sale = screen.getByLabelText("sale price (₹)");
    await user.clear(sale);
    await user.type(sale, "1875");
    expect(screen.getByText("25% off")).toBeInTheDocument();

    await user.clear(sale);
    await user.type(sale, "2500");
    expect(screen.queryByText(/% off/)).not.toBeInTheDocument();
  });

  it("slugReadOnlyAfterPublishWithReason", () => {
    const { unmount } = renderAdmin(<ProductEditor product={product()} options={OPTIONS} onSaved={vi.fn()} onReload={vi.fn()} />);
    expect(screen.getByLabelText("link")).not.toHaveAttribute("readonly");
    unmount();

    renderAdmin(<ProductEditor product={product({ status: "ACTIVE", firstPublishedAt: "2026-11-20T09:00:00Z" })} options={OPTIONS}
      onSaved={vi.fn()} onReload={vi.fn()} />);
    const slug = screen.getByLabelText("link");
    expect(slug).toHaveAttribute("readonly");
    expect(slug).toHaveAccessibleDescription(/can't change once a product has been published/);
  });

  it("staleSaveShowsReload", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({
      "PUT /api/admin/products/p-1": () =>
        problem(409, "this product changed since you opened it — reload to see the latest"),
    });
    const onReload = vi.fn();
    const onSaved = vi.fn();
    renderAdmin(<ProductEditor product={product()} options={OPTIONS} onSaved={onSaved} onReload={onReload} />);

    await user.click(screen.getByRole("button", { name: "save changes" }));

    const body = sent(fetchMock, "PUT", "/api/admin/products/p-1")[0] as Record<string, unknown>;
    expect(body.expectedUpdatedAt).toBe("2026-12-01T10:15:30.123456Z");
    expect(body.mrpPaise).toBe(250000);
    expect(body.salePricePaise).toBe(200000);
    expect(body.collectionIds).toEqual(["k-summer"]);

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent("this product changed since you opened it");
    await user.click(screen.getByRole("button", { name: "reload" }));
    expect(onReload).toHaveBeenCalledTimes(1);
    expect(onSaved).not.toHaveBeenCalled();
  });
});
