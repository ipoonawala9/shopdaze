import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/settings" };
});

import type { BusinessSettings } from "@/lib/admin/types";
import { json, renderAdmin, routeFetch, sent } from "@/test/admin";
import { BusinessSettingsForm } from "./BusinessSettingsForm";

const business = (): BusinessSettings => ({
  legalName: "Dazé Clothing LLP", registeredAddress: "12 Linking Rd\nMumbai", gstEnabled: false, gstin: null, registrationLine: "LLPIN AAA-1234",
  updatedAt: "2026-12-01T10:15:30.123456Z",
});

describe("BusinessSettingsForm", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("gstToggleDisabled", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({ "PUT /api/admin/settings/business": (_u, init) => json(200, JSON.parse(String(init.body))) });
    renderAdmin(<BusinessSettingsForm business={business()} onSaved={vi.fn()} onReload={vi.fn()} />);

    const gst = screen.getByRole("checkbox", { name: /charge GST/i });
    expect(gst).toBeDisabled();
    expect(gst).not.toBeChecked();
    expect(gst).toHaveAccessibleDescription(/GST invoices aren't built yet/);

    await user.type(screen.getByLabelText("GSTIN"), "27abcde1234f1z5");
    await user.click(screen.getByRole("button", { name: "save business details" }));
    expect(sent(fetchMock, "PUT", "/api/admin/settings/business")).toEqual([{
      legalName: "Dazé Clothing LLP", registeredAddress: "12 Linking Rd\nMumbai", registrationLine: "LLPIN AAA-1234", gstin: "27abcde1234f1z5", gstEnabled: false,
      expectedUpdatedAt: "2026-12-01T10:15:30.123456Z",
    }]);
  });
});
