import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("next/navigation", () => {
  const router = { replace: vi.fn(), push: vi.fn() };
  return { useRouter: () => router, usePathname: () => "/k7Qp-2vX_9mLr4Tz/content/home" };
});

import type { AdminHeroSlide, HomeSettings } from "@/lib/admin/types";
import * as uploads from "@/lib/admin/uploads";
import { json, problem, renderAdmin, routeFetch, sent } from "@/test/admin";
import { HomeEditor } from "./HomeEditor";

const slide = (n: number): AdminHeroSlide => ({
  mediaKind: "IMAGE", mediaUrl: `/hero/${n}.jpg`, mobileMediaUrl: null, posterUrl: null, alt: `banner ${n}`, eyebrow: null,
  headline: `summer ${n}`, headlineAccent: null, primaryCta: { label: "shop", href: "/shop" }, secondaryCta: null,
});
const home = (slides: number): HomeSettings => ({
  announcement: { enabled: true, text: "free shipping over ₹1,999" },
  heroSlides: Array.from({ length: slides }, (_, i) => slide(i + 1)),
});

describe("HomeEditor", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("maxSixSlides", async () => {
    const user = userEvent.setup();
    renderAdmin(<HomeEditor home={home(5)} onSaved={vi.fn()} />);
    const banners = screen.getByRole("tablist", { name: "banners" });
    expect(within(banners).getAllByRole("tab")).toHaveLength(5);

    const add = screen.getByRole("button", { name: "add a banner" });
    await user.click(add);
    expect(within(banners).getAllByRole("tab")).toHaveLength(6);
    expect(add).toBeDisabled();
    expect(screen.getByText("6 of 6 banners — the most the home page shows")).toBeInTheDocument();
  });

  it("apiFieldErrorShownOnField", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({
      "PUT /api/admin/home": () => problem(400, "please check the highlighted fields", {
        errors: { "heroSlides[1].primaryCta.href": "use a link to a page on this site, starting with / (like /shop)", "announcement.text": "the announcement can be at most 120 characters" },
      }),
    });
    renderAdmin(<HomeEditor home={home(2)} onSaved={vi.fn()} />);

    await user.click(screen.getByRole("button", { name: "save home page" }));
    const body = sent(fetchMock, "PUT", "/api/admin/home")[0] as HomeSettings;
    expect(body.heroSlides).toHaveLength(2);
    expect(body.heroSlides[1].headline).toBe("summer 2");

    // The first banner with a problem opens, with the message on its field.
    expect(await screen.findByRole("tab", { name: /banner 2/, selected: true })).toBeInTheDocument();
    expect(screen.getByLabelText("first button link")).toHaveAccessibleDescription("use a link to a page on this site, starting with / (like /shop)");
    expect(screen.getByLabelText("first button link")).toHaveAttribute("aria-invalid", "true");
    expect(screen.getByLabelText("announcement text")).toHaveAccessibleDescription(/can be at most 120 characters/);
  });

  it("uploadedVideoIsVerifiedAndBringsItsStill", async () => {
    const user = userEvent.setup();
    const image = { publicId: "daze/site/v1", version: 3, format: "mp4", signature: "sig" };
    let signal: AbortSignal | undefined;
    vi.spyOn(uploads, "uploadToCloudinary").mockImplementation(async (_f, _t, _p, s) => {
      signal = s;
      return image;
    });
    const url = "https://res.cloudinary.com/daze/video/upload/v3/daze/site/v1.mp4";
    const posterUrl = "https://res.cloudinary.com/daze/video/upload/v3/daze/site/v1.jpg";
    const fetchMock = routeFetch({
      "POST /api/admin/uploads/site-image": () => json(200, { uploadUrl: "https://api.cloudinary.com/x", maxBytes: 1_000_000, kind: "VIDEO" }),
      "POST /api/admin/uploads/verify": () => json(200, { url, posterUrl }),
      "PUT /api/admin/home": (_u, init) => json(200, JSON.parse(String(init.body))),
    });
    const { unmount } = renderAdmin(<HomeEditor home={home(1)} onSaved={vi.fn()} />);

    await user.upload(screen.getByLabelText("upload photo or video"), new File(["x"], "clip.mp4", { type: "video/mp4" }));
    await waitFor(() => expect(screen.getByLabelText("still frame")).toHaveValue(posterUrl));
    expect(sent(fetchMock, "POST", "/api/admin/uploads/site-image")).toEqual([{ kind: "VIDEO" }]);
    expect(sent(fetchMock, "POST", "/api/admin/uploads/verify")).toEqual([{ image, folder: "site", kind: "VIDEO" }]);

    await user.click(screen.getByRole("button", { name: "save home page" }));
    const body = sent(fetchMock, "PUT", "/api/admin/home")[0] as HomeSettings;
    expect(body.heroSlides[0]).toEqual({ ...slide(1), mediaKind: "VIDEO", mediaUrl: url, posterUrl });

    unmount();
    expect(signal?.aborted).toBe(true);
  });
});
