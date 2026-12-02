import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/settings" };
});

import type { ShippingSettings } from "@/lib/admin/types";
import { json, problem, renderAdmin, routeFetch, sent } from "@/test/admin";
import { ShippingSettingsForm } from "./ShippingSettingsForm";

const PUT = "PUT /api/admin/settings/shipping";
const shipping = (): ShippingSettings => ({
  standardFeePaise: 9900, expressFeePaise: 19900, freeShippingThresholdPaise: 199900, markupPaise: 0, originPincode: "400050",
  pickupLocation: "Daze Bandra", returnAddress: "12 Linking Rd", packageLengthCm: 30, packageBreadthCm: 25, packageHeightCm: 5,
  updatedAt: "2026-12-01T10:15:30.123456Z",
});

describe("ShippingSettingsForm", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("sendsPaiseAndNullsForBlanks", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({
      [PUT]: (_u, init) => json(200, { ...JSON.parse(String(init.body)), updatedAt: "2026-12-01T10:16:00.000002Z" }),
    });
    renderAdmin(<ShippingSettingsForm shipping={shipping()} onSaved={vi.fn()} onReload={vi.fn()} />);

    const fill = async (label: string, value: string) => {
      await user.clear(screen.getByLabelText(label));
      if (value) await user.type(screen.getByLabelText(label), value);
    };
    await fill("standard delivery (₹)", "89.50");
    await fill("express delivery (₹)", "1,199");
    await fill("markup (₹)", "0.29"); // 0.29 * 100 is 28.999… in floats
    await fill("free standard delivery over (₹)", "");
    await fill("warehouse pincode", "");
    await fill("pickup location", "  ");
    await fill("return address", "");
    await user.click(screen.getByRole("button", { name: "save shipping settings" }));

    expect(sent(fetchMock, "PUT", "/api/admin/settings/shipping")).toEqual([{
      standardFeePaise: 8950, expressFeePaise: 119900, freeShippingThresholdPaise: null, markupPaise: 29, originPincode: null,
      pickupLocation: null, returnAddress: null, packageLengthCm: 30, packageBreadthCm: 25, packageHeightCm: 5,
      expectedUpdatedAt: "2026-12-01T10:15:30.123456Z",
    }]);
  });

  it("staleSaveShowsReload", async () => {
    const user = userEvent.setup();
    routeFetch({ [PUT]: () => problem(409, "these settings changed since you opened them — reload to see the latest") });
    const onReload = vi.fn();
    renderAdmin(<ShippingSettingsForm shipping={shipping()} onSaved={vi.fn()} onReload={onReload} />);
    await user.click(screen.getByRole("button", { name: "save shipping settings" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("these settings changed since you opened them");
    await user.click(screen.getByRole("button", { name: "reload" }));
    expect(onReload).toHaveBeenCalledTimes(1);
  });
});
