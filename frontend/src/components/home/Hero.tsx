"use client";

import { getImageProps } from "next/image";
import {
  type FocusEvent,
  type KeyboardEvent,
  type TouchEvent,
  useEffect,
  useRef,
  useState,
  useSyncExternalStore,
} from "react";
import { ButtonLink } from "@/components/ui/Button";
import { ChevronLeftIcon, ChevronRightIcon } from "@/components/ui/Icons";
import type { HeroSlide } from "@/lib/types";
import { NameTag } from "./NameTag";

/** How long each banner stays before the next one fades in. */
export const HERO_INTERVAL_MS = 7500;
const MOBILE_QUERY = "(max-width: 639px)";
const REDUCED_QUERY = "(prefers-reduced-motion: reduce)";
const SWIPE_MIN_PX = 40;

function subscribeReduced(onChange: () => void) {
  const m = window.matchMedia(REDUCED_QUERY);
  m.addEventListener?.("change", onChange);
  return () => m.removeEventListener?.("change", onChange);
}

/** True when the visitor asked for less motion. The server assumes not; the client corrects it on hydration. */
function usePrefersReducedMotion() {
  return useSyncExternalStore(subscribeReduced, () => window.matchMedia(REDUCED_QUERY).matches, () => false);
}

const noSubscription = () => () => {};

/** False on the server and during hydration, so a video never starts before reduced motion is known. */
function useMounted() {
  return useSyncExternalStore(noSubscription, () => true, () => false);
}

const control =
  "transition-colors duration-200 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-cream focus-visible:ring-4 focus-visible:ring-pink-deep/70";

/**
 * The home page's full-screen banners, as the shop sets them in the admin: photos or short videos, each with optional text
 * and buttons. With two or more it crossfades every 7.5 s, pausing while hovered or keyboard-focused and never moving by
 * itself for visitors who prefer reduced motion; arrows, dots and a swipe move it by hand.
 */
export function Hero({ slides }: { slides: HeroSlide[] }) {
  const count = slides.length;
  const many = count > 1;
  const [index, setIndex] = useState(0);
  const [hovered, setHovered] = useState(false);
  const [focused, setFocused] = useState(false);
  const reduced = usePrefersReducedMotion();
  const active = count ? index % count : 0;
  const playing = many && !hovered && !focused && !reduced;
  const videos = useRef<(HTMLVideoElement | null)[]>([]);
  const touch = useRef<{ x: number; y: number } | null>(null);

  useEffect(() => {
    if (!playing) return;
    const id = window.setTimeout(() => setIndex((i) => (i + 1) % count), HERO_INTERVAL_MS);
    return () => window.clearTimeout(id);
  }, [playing, active, count]);

  // Only the banner on screen plays; nothing plays for reduced motion (the poster shows instead).
  useEffect(() => {
    videos.current.forEach((v, i) => {
      if (!v) return;
      try {
        if (i === active && !reduced) {
          void v.play()?.catch(() => {});
        } else {
          v.pause();
        }
      } catch {
        // media playback isn't available (tests, old browsers): the poster stays
      }
    });
  }, [active, reduced]);

  if (!count) return null;

  const go = (to: number) => setIndex(((to % count) + count) % count);
  const next = () => go(active + 1);
  const prev = () => go(active - 1);

  const onFocus = (e: FocusEvent<HTMLElement>) => {
    let keyboard = true;
    try {
      keyboard = e.target.matches(":focus-visible");
    } catch {
      // selector unsupported: treat as keyboard focus and pause, the safe choice
    }
    if (keyboard) setFocused(true);
  };
  const onBlur = (e: FocusEvent<HTMLElement>) => {
    if (!e.currentTarget.contains(e.relatedTarget as Node | null)) setFocused(false);
  };
  const onKeyDown = (e: KeyboardEvent<HTMLElement>) => {
    if (!many) return;
    if (e.key === "ArrowRight") next();
    else if (e.key === "ArrowLeft") prev();
  };
  const onTouchStart = (e: TouchEvent<HTMLElement>) => {
    const t = e.touches[0];
    touch.current = t ? { x: t.clientX, y: t.clientY } : null;
  };
  const onTouchEnd = (e: TouchEvent<HTMLElement>) => {
    const start = touch.current;
    const t = e.changedTouches[0];
    touch.current = null;
    if (!many || !start || !t) return;
    const dx = t.clientX - start.x;
    const dy = t.clientY - start.y;
    if (Math.abs(dx) < SWIPE_MIN_PX || Math.abs(dx) < Math.abs(dy)) return;
    if (dx < 0) next();
    else prev();
  };

  return (
    <section
      aria-label="featured"
      aria-roledescription={many ? "carousel" : undefined}
      className="relative isolate -mt-[var(--header-h)] h-[calc(100svh-2rem)] min-h-[540px] w-full overflow-hidden bg-blush"
      onPointerEnter={(e) => setHovered(e.pointerType === "mouse")} // a tap "enters" but never leaves
      onPointerLeave={() => setHovered(false)}
      onFocus={onFocus}
      onBlur={onBlur}
      onKeyDown={onKeyDown}
      onTouchStart={onTouchStart}
      onTouchEnd={onTouchEnd}
    >
      <div aria-live={many && !playing ? "polite" : "off"} className="absolute inset-0">
        {slides.map((slide, i) => {
          const isActive = i === active;
          return (
            <div
              key={i}
              data-slide={i}
              role={many ? "group" : undefined}
              aria-roledescription={many ? "slide" : undefined}
              aria-label={many ? `${i + 1} of ${count}` : undefined}
              aria-hidden={!isActive}
              inert={!isActive}
              className={`absolute inset-0 transition-opacity duration-1000 ease-[var(--ease-soft)] ${
                isActive ? "z-10 opacity-100" : "z-0 opacity-0"
              }`}
            >
              <div
                className={`absolute inset-0 transition-transform duration-[8000ms] ease-out ${
                  isActive ? "scale-100" : "scale-[1.04]"
                }`}
              >
                <SlideMedia
                  slide={slide}
                  first={i === 0}
                  active={isActive}
                  reduced={reduced}
                  videoRef={(el) => {
                    videos.current[i] = el;
                  }}
                />
              </div>
              <div className="absolute inset-0 bg-gradient-to-t from-ink/65 via-ink/10 to-transparent" />
              {/* keeps the see-through menu readable */}
              <div className="absolute inset-x-0 top-0 h-48 bg-gradient-to-b from-ink/55 to-transparent" />
              <SlideText slide={slide} active={isActive} roomForDots={many} />
            </div>
          );
        })}
      </div>

      {many && (
        <>
          <button
            type="button"
            aria-label="previous slide"
            onClick={prev}
            className={`absolute left-3 top-1/2 z-20 grid size-11 -translate-y-1/2 place-items-center rounded-full bg-cream/80 text-ink backdrop-blur-sm hover:bg-cream sm:left-6 sm:size-12 ${control}`}
          >
            <ChevronLeftIcon />
          </button>
          <button
            type="button"
            aria-label="next slide"
            onClick={next}
            className={`absolute right-3 top-1/2 z-20 grid size-11 -translate-y-1/2 place-items-center rounded-full bg-cream/80 text-ink backdrop-blur-sm hover:bg-cream sm:right-6 sm:size-12 ${control}`}
          >
            <ChevronRightIcon />
          </button>
          <div className="absolute inset-x-0 bottom-5 z-20 flex justify-center gap-1 sm:bottom-7">
            {slides.map((_, i) => {
              const isActive = i === active;
              return (
                <button
                  key={i}
                  type="button"
                  aria-label={`show slide ${i + 1}`}
                  aria-current={isActive ? "true" : undefined}
                  onClick={() => go(i)}
                  className={`group grid h-6 min-w-6 place-items-center rounded-full px-1 ${control}`}
                >
                  <span
                    className={`relative block h-1.5 overflow-hidden rounded-full transition-all duration-500 ease-[var(--ease-soft)] ${
                      isActive ? "w-8 bg-cream/45" : "w-1.5 bg-cream/70 group-hover:bg-cream"
                    }`}
                  >
                    {isActive && !playing && <span className="absolute inset-0 rounded-full bg-cream" />}
                    {isActive && playing && (
                      <span
                        key={`${active}-playing`}
                        className="absolute inset-0 origin-left rounded-full bg-cream"
                        style={{ animation: `hero-progress ${HERO_INTERVAL_MS}ms linear forwards` }}
                      />
                    )}
                  </span>
                </button>
              );
            })}
          </div>
        </>
      )}

      <NameTag className="absolute right-6 top-40 z-20 hidden md:block lg:right-16" />
    </section>
  );
}

function SlideMedia({
  slide,
  first,
  active,
  reduced,
  videoRef,
}: {
  slide: HeroSlide;
  first: boolean;
  active: boolean;
  reduced: boolean;
  videoRef: (el: HTMLVideoElement | null) => void;
}) {
  const mounted = useMounted();
  const fit = "absolute inset-0 h-full w-full object-cover object-center sm:object-[50%_62%]";

  if (slide.mediaKind === "VIDEO") {
    return (
      <video
        ref={videoRef}
        muted
        playsInline
        loop
        autoPlay={mounted && !reduced}
        preload={active ? "auto" : "metadata"}
        poster={slide.posterUrl ?? undefined}
        aria-label={slide.alt}
        className={fit}
      >
        {slide.mobileMediaUrl && <source src={slide.mobileMediaUrl} media={MOBILE_QUERY} />}
        <source src={slide.mediaUrl} />
      </video>
    );
  }

  const common = { alt: slide.alt, fill: true, sizes: "100vw" } as const;
  const { props } = getImageProps({
    ...common,
    src: slide.mediaUrl,
    loading: first ? "eager" : "lazy",
    fetchPriority: first ? "high" : "auto",
  });
  const mobile = slide.mobileMediaUrl ? getImageProps({ ...common, src: slide.mobileMediaUrl }).props.srcSet : null;
  return (
    <picture>
      {mobile && <source media={MOBILE_QUERY} srcSet={mobile} />}
      {/* art direction needs <picture>; the props come from getImageProps, so Next still optimises the image */}
      <img {...props} alt={slide.alt} className={fit} />
    </picture>
  );
}

function SlideText({ slide, active, roomForDots }: { slide: HeroSlide; active: boolean; roomForDots: boolean }) {
  const hasHeading = Boolean(slide.headline || slide.headlineAccent);
  const buttons = [slide.primaryCta, slide.secondaryCta].filter((c): c is NonNullable<typeof c> => Boolean(c?.label && c?.href));
  if (!slide.eyebrow && !hasHeading && !buttons.length) return null;
  return (
    <div
      className={`absolute inset-x-0 bottom-0 mx-auto max-w-7xl px-4 sm:px-6 ${roomForDots ? "pb-16 sm:pb-20" : "pb-12 sm:pb-16"} transition-[opacity,translate] delay-300 duration-700 ease-[var(--ease-soft)] ${
        active ? "translate-y-0 opacity-100" : "translate-y-3 opacity-0"
      }`}
    >
      {slide.eyebrow && <p className="mb-3 text-sm lowercase tracking-wide text-cream/90">{slide.eyebrow}</p>}
      {hasHeading && (
        <h2 className="max-w-3xl text-[clamp(2.75rem,8vw,6.5rem)] leading-[0.95] lowercase text-cream">
          {slide.headline}
          {slide.headline && slide.headlineAccent && " "}
          {slide.headlineAccent && <span className="text-pink">{slide.headlineAccent}</span>}
        </h2>
      )}
      {buttons.length > 0 && (
        <div className={`flex flex-wrap gap-3 ${slide.eyebrow || hasHeading ? "mt-8" : ""}`}>
          {buttons.map((cta, n) => (
            <ButtonLink key={n} href={cta.href} variant={n === 0 ? "light" : "outlineLight"}>
              {cta.label}
            </ButtonLink>
          ))}
        </div>
      )}
    </div>
  );
}
