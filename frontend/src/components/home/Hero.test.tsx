import { act, fireEvent, render, screen } from "@testing-library/react";
import { renderToString } from "react-dom/server";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { HeroSlide } from "@/lib/types";
import { Hero } from "./Hero";

function slide(n: number, extra: Partial<HeroSlide> = {}): HeroSlide {
  return {
    mediaKind: "IMAGE",
    mediaUrl: `/lifestyle/hero-${n}.webp`,
    mobileMediaUrl: null,
    posterUrl: null,
    alt: `slide ${n} photo`,
    eyebrow: null,
    headline: null,
    headlineAccent: null,
    primaryCta: { label: `shop ${n}`, href: "/shop" },
    secondaryCta: null,
    ...extra,
  };
}

function reducedMotion(on: boolean) {
  vi.spyOn(window, "matchMedia").mockImplementation((query: string) => ({
    matches: on && query.includes("prefers-reduced-motion"),
    media: query,
    onchange: null,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
    addListener: vi.fn(),
    removeListener: vi.fn(),
    dispatchEvent: vi.fn(),
  }));
}

/** The slide the visitor can see: the only one not hidden from assistive tech. */
function current() {
  const shown = document.querySelectorAll("[data-slide]:not([aria-hidden='true'])");
  expect(shown).toHaveLength(1);
  return shown[0].getAttribute("data-slide");
}

describe("Hero", () => {
  beforeEach(() => {
    reducedMotion(false);
    vi.spyOn(HTMLMediaElement.prototype, "play").mockResolvedValue(undefined);
    vi.spyOn(HTMLMediaElement.prototype, "pause").mockImplementation(() => {});
  });
  afterEach(() => vi.useRealTimers());

  it("singleSlideIsStaticAndFullScreen", () => {
    vi.useFakeTimers();
    render(<Hero slides={[slide(1)]} />);
    const section = screen.getByRole("region", { name: "featured" });
    expect(section.className).toContain("h-[calc(100svh-2rem)]");
    expect(section.className).toContain("-mt-[var(--header-h)]"); // the see-through header sits over it
    expect(screen.getByRole("img", { name: "slide 1 photo" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "shop 1" })).toHaveAttribute("href", "/shop");
    expect(screen.queryByRole("button", { name: /slide/ })).toBeNull();
    act(() => vi.advanceTimersByTime(20_000));
    expect(current()).toBe("0");
  });

  it("advancesEvery7500ms", () => {
    vi.useFakeTimers();
    render(<Hero slides={[slide(1), slide(2), slide(3)]} />);
    expect(current()).toBe("0");
    act(() => vi.advanceTimersByTime(7_499));
    expect(current()).toBe("0");
    act(() => vi.advanceTimersByTime(1));
    expect(current()).toBe("1");
    act(() => vi.advanceTimersByTime(7_500));
    expect(current()).toBe("2");
    act(() => vi.advanceTimersByTime(7_500));
    expect(current()).toBe("0");
  });

  it("pausesWhileHovered", () => {
    vi.useFakeTimers();
    render(<Hero slides={[slide(1), slide(2)]} />);
    const region = screen.getByRole("region", { name: "featured" });
    fireEvent.pointerEnter(region, { pointerType: "mouse" });
    act(() => vi.advanceTimersByTime(20_000));
    expect(current()).toBe("0");
    fireEvent.pointerLeave(region, { pointerType: "mouse" });
    act(() => vi.advanceTimersByTime(7_500));
    expect(current()).toBe("1");
  });

  it("aTapDoesNotPauseIt", () => {
    vi.useFakeTimers();
    render(<Hero slides={[slide(1), slide(2)]} />);
    const region = screen.getByRole("region", { name: "featured" });
    // What a phone sends for a tap: touch pointer events, then emulated mouse events that never "leave".
    fireEvent.pointerEnter(region, { pointerType: "touch" });
    fireEvent.pointerLeave(region, { pointerType: "touch" });
    fireEvent.mouseEnter(region);
    act(() => vi.advanceTimersByTime(7_500));
    expect(current()).toBe("1");
  });

  it("arrowsAndDotsSwitchSlides", () => {
    render(<Hero slides={[slide(1), slide(2), slide(3)]} />);
    fireEvent.click(screen.getByRole("button", { name: "next slide" }));
    expect(current()).toBe("1");
    fireEvent.click(screen.getByRole("button", { name: "previous slide" }));
    fireEvent.click(screen.getByRole("button", { name: "previous slide" }));
    expect(current()).toBe("2");
    fireEvent.click(screen.getByRole("button", { name: "show slide 1" }));
    expect(current()).toBe("0");
    expect(screen.getByRole("button", { name: "show slide 1" })).toHaveAttribute("aria-current", "true");
    expect(screen.getByRole("button", { name: "show slide 2" })).not.toHaveAttribute("aria-current");
  });

  it("swipeSwitchesSlides", () => {
    render(<Hero slides={[slide(1), slide(2)]} />);
    const region = screen.getByRole("region", { name: "featured" });
    fireEvent.touchStart(region, { touches: [{ clientX: 300, clientY: 100 }] });
    fireEvent.touchEnd(region, { changedTouches: [{ clientX: 120, clientY: 110 }] });
    expect(current()).toBe("1");
    fireEvent.touchStart(region, { touches: [{ clientX: 100, clientY: 100 }] });
    fireEvent.touchEnd(region, { changedTouches: [{ clientX: 300, clientY: 100 }] });
    expect(current()).toBe("0");
  });

  it("reducedMotionDoesNotAdvance", () => {
    reducedMotion(true);
    vi.useFakeTimers();
    render(<Hero slides={[slide(1), slide(2)]} />);
    act(() => vi.advanceTimersByTime(30_000));
    expect(current()).toBe("0");
    fireEvent.click(screen.getByRole("button", { name: "next slide" }));
    expect(current()).toBe("1");
  });

  it("videoSlideIsMutedInlineWithPoster", () => {
    const { container } = render(
      <Hero slides={[slide(1, {
        mediaKind: "VIDEO",
        mediaUrl: "https://res.cloudinary.com/daze/video/upload/q_auto/v1/daze/site/a.mp4",
        mobileMediaUrl: "https://res.cloudinary.com/daze/video/upload/q_auto/v1/daze/site/a-mobile.mp4",
        posterUrl: "https://res.cloudinary.com/daze/video/upload/so_0,f_jpg,q_auto/v1/daze/site/a.jpg",
      })]} />,
    );
    const video = container.querySelector("video")!;
    expect(video).not.toBeNull();
    expect(video.muted).toBe(true);
    expect(video).toHaveAttribute("playsinline");
    expect(video).toHaveAttribute("loop");
    expect(video.autoplay).toBe(true);
    expect(video).toHaveAttribute("poster", "https://res.cloudinary.com/daze/video/upload/so_0,f_jpg,q_auto/v1/daze/site/a.jpg");
    expect(video).toHaveAttribute("aria-label", "slide 1 photo");
    expect(HTMLMediaElement.prototype.play).toHaveBeenCalled();
    const sources = video.querySelectorAll("source");
    expect(sources[0]).toHaveAttribute("media", "(max-width: 639px)");
    expect(sources[0].getAttribute("src")).toContain("a-mobile.mp4");
    expect(sources[1].getAttribute("src")).toContain("a.mp4");
  });

  it("noHeadlineRendersNoHeading", () => {
    render(<Hero slides={[slide(1, { primaryCta: null })]} />);
    expect(screen.queryByRole("heading")).toBeNull();
    expect(screen.queryByRole("link")).toBeNull();
  });

  it("rendersTextAndButtonsWhenSet", () => {
    render(<Hero slides={[slide(1, {
      eyebrow: "collection 1 · what's on the menu?",
      headline: "summer, but make it",
      headlineAccent: "dazé",
      secondaryCta: { label: "see the menu", href: "/collections/whats-on-the-menu" },
    })]} />);
    expect(screen.getByRole("heading", { name: "summer, but make it dazé" })).toBeInTheDocument();
    expect(screen.getByText("collection 1 · what's on the menu?")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "see the menu" })).toHaveAttribute("href", "/collections/whats-on-the-menu");
  });

  it("hiddenSlidesAreNotFocusable", () => {
    render(<Hero slides={[slide(1), slide(2)]} />);
    expect(screen.getAllByRole("link")).toHaveLength(1);
    expect(screen.getByRole("link", { name: "shop 1" })).toBeInTheDocument();
  });

  it("dotsAreAtLeast24px", () => {
    render(<Hero slides={[slide(1), slide(2)]} />);
    const dot = screen.getByRole("button", { name: "show slide 1" });
    expect(dot.className).toContain("min-w-6");
    expect(dot.className).toContain("h-6");
  });

  it("noAutoplayAttributeBeforeMount", () => {
    const video = slide(1, { mediaKind: "VIDEO", mediaUrl: "https://res.cloudinary.com/d/video/upload/a.mp4", posterUrl: "/p.jpg" });
    expect(renderToString(<Hero slides={[video]} />)).not.toMatch(/autoplay/i);
  });
});
