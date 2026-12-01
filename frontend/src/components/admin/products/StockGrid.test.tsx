import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

// One router for the whole file: a new object per render would make adminFetch (and every effect using it) change each render.
vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/products/p-1" };
});

import { json, problem, renderAdmin, routeFetch, sent } from "@/test/admin";
import { product } from "./fixtures";
import { StockGrid } from "./StockGrid";

describe("StockGrid", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("conflictUpdatesExpected", async () => {
    const user = userEvent.setup();
    let calls = 0;
    const fetchMock = routeFetch({
      "PUT /api/admin/variants/v-s/stock": () => {
        calls += 1;
        return calls === 1
          ? problem(409, "stock changed to 7 since you opened this — check and try again", { current: 7 })
          : json(200, { id: "v-s", size: "S", sku: "DZ-AVOCADOSET-S", stock: 9, held: 1 });
      },
    });
    renderAdmin(<StockGrid variants={product().variants} />);

    const row = screen.getByRole("group", { name: "size S" });
    const input = within(row).getByLabelText("new stock for S");
    await user.clear(input);
    await user.type(input, "9");
    await user.click(within(row).getByRole("button", { name: "save S" }));

    expect(await within(row).findByText("now 7 — check and save again")).toBeInTheDocument();
    expect(sent(fetchMock, "PUT", "/api/admin/variants/v-s/stock")[0]).toEqual({ expected: 5, stock: 9 });

    await user.click(within(row).getByRole("button", { name: "save S" }));
    await vi.waitFor(() => expect(sent(fetchMock, "PUT", "/api/admin/variants/v-s/stock")[1]).toEqual({ expected: 7, stock: 9 }));
    expect(await within(row).findByText("saved")).toBeInTheDocument();
    // The other sizes are untouched.
    expect(sent(fetchMock, "PUT", "/api/admin/variants/v-xs/stock")).toHaveLength(0);
  });
});
