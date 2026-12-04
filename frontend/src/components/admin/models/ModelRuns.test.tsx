import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/models" };
});

import { json, problem, renderAdmin, routeFetch, sent } from "@/test/admin";
import { ModelRuns } from "./ModelRuns";

const run = (extra: Record<string, unknown> = {}) => ({
  id: 7, startedAt: "2026-12-04T21:45:00Z", finishedAt: "2026-12-04T21:45:02Z", status: "KEPT", actors: 340, eligibleActors: 120,
  interactions: 2100, baskets: 64, precisionLearned: 0.18, recallLearned: 0.72, precisionBaseline: 0.2, recallBaseline: 0.8,
  note: "needs 200 shoppers with 3+ pieces; has 120", ...extra,
});

describe("ModelRuns", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("latestRunHeadline", async () => {
    routeFetch({
      "GET /api/admin/models": () => json(200, { minEligibleActors: 200, runs: [run(), run({ id: 6, status: "SKIPPED", actors: null, eligibleActors: null, precisionLearned: null, recallLearned: null, precisionBaseline: null, recallBaseline: null, note: "nothing changed since the last run" })] }),
    });
    renderAdmin(<ModelRuns />);
    const latest = await screen.findByRole("region", { name: "latest run" });
    expect(latest).toHaveTextContent("kept the current suggestions");
    expect(latest).toHaveTextContent("120 of 200");
    expect(latest).toHaveTextContent("18%");
    expect(latest).toHaveTextContent("20%");
    expect(latest).toHaveTextContent("needs 200 shoppers with 3+ pieces; has 120");
    const table = screen.getByRole("table", { name: "recent runs" });
    expect(within(table).getAllByRole("row")).toHaveLength(3);
    expect(table).toHaveTextContent("nothing changed since the last run");
  });

  it("runNowNeedsStepUpAndRefreshes", async () => {
    const user = userEvent.setup();
    let posts = 0;
    let lists = 0;
    const fetchMock = routeFetch({
      "GET /api/admin/models": () => {
        lists += 1;
        return json(200, { minEligibleActors: 200, runs: lists === 1 ? [run()] : [run({ id: 8, status: "PUBLISHED", note: null, eligibleActors: 260 }), run()] });
      },
      "POST /api/admin/models/run": () => {
        posts += 1;
        return posts === 1 ? problem(403, "confirm it's you to continue", { code: "STEP_UP_REQUIRED" }) : new Response(null, { status: 202 });
      },
      "POST /api/admin/auth/step-up": () => new Response(null, { status: 204 }),
    });
    renderAdmin(<ModelRuns pollMs={10} />);
    await user.click(await screen.findByRole("button", { name: "run now" }));
    const dialog = await screen.findByRole("dialog");
    await user.type(within(dialog).getByLabelText(/password/i), "monsoon-in-pune-2026");
    await user.click(within(dialog).getByRole("button", { name: /confirm/i }));
    expect(await screen.findByText("using what shoppers did")).toBeInTheDocument();
    expect(sent(fetchMock, "POST", "/api/admin/models/run")).toHaveLength(2);
  });

  it("emptyStateBeforeTheFirstRun", async () => {
    routeFetch({ "GET /api/admin/models": () => json(200, { minEligibleActors: 200, runs: [] }) });
    renderAdmin(<ModelRuns />);
    expect(await screen.findByText(/no runs yet/)).toBeInTheDocument();
  });
});
