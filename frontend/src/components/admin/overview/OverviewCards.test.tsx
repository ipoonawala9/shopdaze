import { screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz" };
});

import type { Overview } from "@/lib/admin/types";
import { renderAdmin } from "@/test/admin";
import { OverviewCards } from "./OverviewCards";

const overview = (): Overview => ({
  revenue: {
    today: { grossPaise: 500000, refundedPaise: 120050, orders: 3 },
    last7Days: { grossPaise: 2000000, refundedPaise: 0, orders: 11 },
    last30Days: { grossPaise: 9000000, refundedPaise: 250000, orders: 40 },
  },
  ordersByStatus: { PAID: 4 },
  toPack: 4, needsAttention: 1, exchangesWaiting: 2, pendingRefunds: 0,
  lowStock: [{ productName: "avo dress", slug: "avo-dress", size: "M", free: 1 }],
  topProducts: [{ name: "cherry top", slug: "cherry-top", qty: 9, revenuePaise: 1800000 }],
  funnel: { viewed: 200, addedToBag: 30, ordered: 6 },
});

describe("OverviewCards", () => {
  it("netIsGrossMinusRefunded", () => {
    renderAdmin(<OverviewCards overview={overview()} />);
    const today = screen.getByRole("region", { name: "today" });
    // ₹5,000 gross − ₹1,200.50 refunded
    expect(within(today).getByTestId("net")).toHaveTextContent("₹3,799.50");
    expect(today).toHaveTextContent("₹5,000");
    expect(today).toHaveTextContent("₹1,200.50");
    expect(today).toHaveTextContent("3 orders");

    const month = screen.getByRole("region", { name: "last 30 days" });
    expect(within(month).getByTestId("net")).toHaveTextContent("₹87,500");

    expect(screen.getByRole("link", { name: /4\s*to pack/ })).toHaveAttribute("href", "/k7Qp-2vX_9mLr4Tz/orders");
    expect(screen.getByRole("link", { name: /1\s*needs attention/ })).toHaveAttribute("href", "/k7Qp-2vX_9mLr4Tz/orders?tab=needs-attention");
    expect(screen.getByRole("link", { name: /0\s*pending refunds/ })).toHaveAttribute("href", "/k7Qp-2vX_9mLr4Tz/orders?tab=pending-refunds");
  });
  it("funnelShowsPercentages", () => {
    renderAdmin(<OverviewCards overview={overview()} />);
    const funnel = screen.getByRole("region", { name: "shopper funnel" });
    expect(within(funnel).getByText("200")).toBeInTheDocument();
    expect(funnel).toHaveTextContent("15% of viewers");
    expect(funnel).toHaveTextContent("only shoppers who accepted cookies are counted in the first two");
  });

  it("paidStepHasNoShareBecauseItCountsEveryBuyer", () => {
    // most shoppers decline cookies, so buyers can outnumber the bag adders who were counted
    renderAdmin(<OverviewCards overview={{ ...overview(), funnel: { viewed: 40, addedToBag: 2, ordered: 9 } }} />);
    const funnel = screen.getByRole("region", { name: "shopper funnel" });
    expect(funnel).not.toHaveTextContent("of bag adders");
    expect(funnel).not.toHaveTextContent("450%");
  });

  it("funnelWithNoViewsShowsDashes", () => {
    renderAdmin(<OverviewCards overview={{ ...overview(), funnel: { viewed: 0, addedToBag: 0, ordered: 2 } }} />);
    const funnel = screen.getByRole("region", { name: "shopper funnel" });
    expect(funnel).not.toHaveTextContent("NaN");
    expect(funnel).not.toHaveTextContent("Infinity");
  });
});
