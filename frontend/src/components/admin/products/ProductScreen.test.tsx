import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

// One router for the whole file: a new object per render would make adminFetch (and every effect using it) change each render.
vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/products/p-1" };
});

import { json, problem, renderAdmin, routeFetch, sent } from "@/test/admin";
import { OPTIONS, product } from "./fixtures";
import { ProductScreen } from "./ProductScreen";

const OPENED = "2026-12-01T10:15:30.123456Z";
const PUBLISHED = "2026-12-01T10:20:00.000001Z";

async function publish(user: ReturnType<typeof userEvent.setup>) {
  await user.click(await screen.findByRole("button", { name: "publish" }));
  await user.click(within(screen.getByRole("dialog")).getByRole("button", { name: "publish" }));
}

describe("ProductScreen", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("statusChangeSendsTheVersionAndTheEditorFollowsIt", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({
      "GET /api/admin/products/p-1": () => json(200, product({ updatedAt: OPENED })),
      "GET /api/admin/catalog/options": () => json(200, OPTIONS),
      "POST /api/admin/products/p-1/status": () => json(200, product({ status: "ACTIVE", firstPublishedAt: PUBLISHED, updatedAt: PUBLISHED })),
      "PUT /api/admin/products/p-1": () => json(200, product({ status: "ACTIVE", updatedAt: PUBLISHED })),
    });
    renderAdmin(<ProductScreen id="p-1" />);
    await publish(user);
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    expect(sent(fetchMock, "POST", "/api/admin/products/p-1/status")).toEqual([{ status: "ACTIVE", expectedUpdatedAt: OPENED }]);

    await user.click(screen.getByRole("button", { name: "save changes" }));
    await waitFor(() => expect(sent(fetchMock, "PUT", "/api/admin/products/p-1")).toHaveLength(1));
    expect(sent(fetchMock, "PUT", "/api/admin/products/p-1")[0]).toMatchObject({ expectedUpdatedAt: PUBLISHED });
  });

  it("aStaleStatusChangeIsRefusedAndTheEditorStaysStale", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({
      "GET /api/admin/products/p-1": () => json(200, product({ updatedAt: OPENED })),
      "GET /api/admin/catalog/options": () => json(200, OPTIONS),
      "POST /api/admin/products/p-1/status": () => problem(409, "this product changed since you opened it — reload to see the latest"),
      "PUT /api/admin/products/p-1": () => problem(409, "this product changed since you opened it — reload to see the latest"),
    });
    renderAdmin(<ProductScreen id="p-1" />);
    await publish(user);
    expect(await screen.findByText(/reload to see the latest/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "cancel" }));
    expect(screen.getByText("draft")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "save changes" }));
    await screen.findByText(/reloading shows the latest/);
    expect(sent(fetchMock, "PUT", "/api/admin/products/p-1")[0]).toMatchObject({ expectedUpdatedAt: OPENED });
  });
});
