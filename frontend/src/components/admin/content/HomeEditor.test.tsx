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
  updatedAt: "2026-12-01T10:15:30.123456Z",
});

describe("HomeEditor", () => {
  beforeEach(() => {
    document.cookie = "XSRF-TOKEN=t; path=/";
  });
  afterEach(() => vi.unstubAllGlobals());

  it("maxSixSlides", async () => {
    const user = userEvent.setup();
    renderAdmin(<HomeEditor home={home(5)} onSaved={vi.fn()} onReload={vi.fn()} />);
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
    renderAdmin(<HomeEditor home={home(2)} onSaved={vi.fn()} onReload={vi.fn()} />);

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

  it("switchingKindClearsItsMedia", async () => {
    const user = userEvent.setup();
    const clip = "https://res.cloudinary.com/daze/video/upload/v3/daze/site/v1.mp4";
    renderAdmin(<HomeEditor home={{ ...home(1), heroSlides: [{ ...slide(1), mobileMediaUrl: "/hero/1-phone.jpg" }] }} onSaved={vi.fn()} onReload={vi.fn()} />);
    const kind = screen.getByLabelText("banner type");

    // photo → video: nothing of the photo is left to save as a "video"
    await user.selectOptions(kind, "VIDEO");
    expect(screen.getByLabelText("photo or video")).toHaveValue("");
    expect(screen.getByLabelText(/^phone version/)).toHaveValue("");
    expect(screen.getByLabelText("still frame")).toHaveValue("");
    expect(screen.getByText("add a photo or video to see the banner")).toBeInTheDocument();

    // video → photo: the clip and its still go too
    await user.type(screen.getByLabelText("photo or video"), clip);
    await user.type(screen.getByLabelText("still frame"), clip.replace(".mp4", ".jpg"));
    await user.selectOptions(kind, "IMAGE");
    expect(screen.getByLabelText("photo or video")).toHaveValue("");
    await user.selectOptions(kind, "VIDEO");
    expect(screen.getByLabelText("still frame")).toHaveValue("");
  });

  it("staleSaveShowsReload", async () => {
    const user = userEvent.setup();
    const fetchMock = routeFetch({
      "PUT /api/admin/home": () => problem(409, "the home page changed since you opened it — reload to see the latest"),
    });
    const onReload = vi.fn();
    const onSaved = vi.fn();
    renderAdmin(<HomeEditor home={home(1)} onSaved={onSaved} onReload={onReload} />);

    await user.click(screen.getByRole("button", { name: "save home page" }));
    const body = sent(fetchMock, "PUT", "/api/admin/home")[0] as Record<string, unknown>;
    expect(body.expectedUpdatedAt).toBe("2026-12-01T10:15:30.123456Z");
    expect(body).not.toHaveProperty("updatedAt");
    expect(await screen.findByRole("alert")).toHaveTextContent("the home page changed since you opened it");
    await user.click(screen.getByRole("button", { name: "reload" }));
    expect(onReload).toHaveBeenCalledTimes(1);
    expect(onSaved).not.toHaveBeenCalled();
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
      "PUT /api/admin/home": (_u, init) => json(200, { ...JSON.parse(String(init.body)), updatedAt: "2026-12-01T10:16:00.000002Z" }),
    });
    const { unmount } = renderAdmin(<HomeEditor home={home(1)} onSaved={vi.fn()} onReload={vi.fn()} />);

    await user.upload(screen.getByLabelText("upload photo or video"), new File(["x"], "clip.mp4", { type: "video/mp4" }));
    await waitFor(() => expect(screen.getByLabelText("still frame")).toHaveValue(posterUrl));
    expect(sent(fetchMock, "POST", "/api/admin/uploads/site-image")).toEqual([{ kind: "VIDEO" }]);
    expect(sent(fetchMock, "POST", "/api/admin/uploads/verify")).toEqual([{ image, folder: "site", kind: "VIDEO" }]);

    await user.click(screen.getByRole("button", { name: "save home page" }));
    const body = sent(fetchMock, "PUT", "/api/admin/home")[0] as HomeSettings;
    expect(body.heroSlides[0]).toEqual({ ...slide(1), mediaKind: "VIDEO", mediaUrl: url, posterUrl });

    // a second save goes out on the version the first one got back
    await screen.findByText(/^saved/);
    await user.click(screen.getByRole("button", { name: "save home page" }));
    const versions = (sent(fetchMock, "PUT", "/api/admin/home") as { expectedUpdatedAt: string }[]).map((b) => b.expectedUpdatedAt);
    expect(versions).toEqual(["2026-12-01T10:15:30.123456Z", "2026-12-01T10:16:00.000002Z"]);

    unmount();
    expect(signal?.aborted).toBe(true);
  });
});
