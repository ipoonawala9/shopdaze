import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/content/shipping" };
});

import type { SitePage } from "@/lib/admin/types";
import { problem, renderAdmin, routeFetch, sent } from "@/test/admin";
import { PageEditor } from "./PageEditor";

const page = (): SitePage => ({ key: "shipping", title: "shipping", bodyMarkdown: "we ship in 3 days.", updatedAt: "2026-12-01T10:15:30.123456Z" });

describe("PageEditor", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("previewUpdatesLive", async () => {
    const user = userEvent.setup();
    renderAdmin(<PageEditor page={page()} onSaved={vi.fn()} onReload={vi.fn()} />);
    const preview = screen.getByRole("region", { name: "preview" });
    expect(preview).toHaveTextContent("we ship in 3 days.");

    const body = screen.getByLabelText("page text");
    await user.clear(body);
    await user.type(body, "## returns{enter}{enter}within **7** days");
    expect(screen.getByRole("heading", { level: 2, name: "returns" })).toBeInTheDocument();
    expect(preview).toHaveTextContent("within 7 days");
    expect(preview).not.toHaveTextContent("we ship in 3 days.");
  });

  it("staleSaveShowsReload", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({
      "PUT /api/admin/content/shipping": () => problem(409, "this page changed since you opened it — reload to see the latest"),
    });
    const onReload = vi.fn();
    const onSaved = vi.fn();
    renderAdmin(<PageEditor page={page()} onSaved={onSaved} onReload={onReload} />);

    await user.type(screen.getByLabelText("page text"), " fast.");
    await user.click(screen.getByRole("button", { name: "save page" }));

    expect(sent(fetchMock, "PUT", "/api/admin/content/shipping")).toEqual([
      { title: "shipping", bodyMarkdown: "we ship in 3 days. fast.", expectedUpdatedAt: "2026-12-01T10:15:30.123456Z" },
    ]);
    expect(await screen.findByRole("alert")).toHaveTextContent("this page changed since you opened it");
    await user.click(screen.getByRole("button", { name: "reload" }));
    expect(onReload).toHaveBeenCalledTimes(1);
    expect(onSaved).not.toHaveBeenCalled();
  });
});
