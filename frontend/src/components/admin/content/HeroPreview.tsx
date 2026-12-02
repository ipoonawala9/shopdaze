"use client";

import { useEffect, useRef, useState } from "react";
import { Hero } from "@/components/home/Hero";
import type { AdminHeroSlide } from "@/lib/admin/types";
import type { HeroCta, HeroSlide } from "@/lib/types";

export type PreviewMode = "desktop" | "phone";

/** The size the preview pretends to be, scaled to fit its column. */
const FRAMES: Record<PreviewMode, { w: number; h: number }> = {
  desktop: { w: 1280, h: 720 },
  phone: { w: 390, h: 760 },
};

/**
 * Only addresses the storefront can actually load are previewed: a path on this site or the shop's Cloudinary. Anything
 * else would make `next/image` throw (unknown host), and the API refuses it on save anyway.
 */
export function previewable(url: string | null | undefined): url is string {
  if (!url) return false;
  const u = url.trim();
  return (/^\/(?![/\\])[^?]*$/.test(u)) || u.startsWith("https://res.cloudinary.com/");
}

const cta = (c: AdminHeroSlide["primaryCta"]): HeroCta | null =>
  c?.label?.trim() && c.href?.trim() ? { label: c.label.trim(), href: c.href.trim() } : null;

/** The slide as the storefront's `Hero` takes it, with the one picture this frame would show. */
function toHeroSlide(s: AdminHeroSlide, mode: PreviewMode): HeroSlide | null {
  const media = mode === "phone" && previewable(s.mobileMediaUrl) ? s.mobileMediaUrl : s.mediaUrl;
  if (!previewable(media)) return null;
  return {
    mediaKind: s.mediaKind,
    mediaUrl: media.trim(),
    mobileMediaUrl: null, // the frame picks the crop above; the visitor's real screen width plays no part here
    posterUrl: s.mediaKind === "VIDEO" && previewable(s.posterUrl) ? s.posterUrl.trim() : null,
    alt: s.alt?.trim() || "banner preview",
    eyebrow: s.eyebrow?.trim() || null,
    headline: s.headline?.trim() || null,
    headlineAccent: s.headlineAccent?.trim() || null,
    primaryCta: cta(s.primaryCta),
    secondaryCta: cta(s.secondaryCta),
  };
}

/**
 * One banner drawn by the storefront's own `Hero`, in a desktop or phone-shaped frame scaled down to fit. It can't be
 * clicked (`inert`): the buttons would leave the console.
 */
export function HeroPreview({ slide, mode }: { slide: AdminHeroSlide; mode: PreviewMode }) {
  const box = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(0);
  const frame = FRAMES[mode];

  useEffect(() => {
    const el = box.current;
    if (!el) return;
    setWidth(el.clientWidth);
    if (typeof ResizeObserver === "undefined") return;
    const ro = new ResizeObserver(([entry]) => setWidth(entry.contentRect.width));
    ro.observe(el);
    return () => ro.disconnect();
  }, []);

  const hero = toHeroSlide(slide, mode);
  const maxW = mode === "phone" ? Math.min(width, 260) : width;
  const scale = maxW > 0 ? maxW / frame.w : 0;

  return (
    <div ref={box} className="w-full">
      <div className="mx-auto overflow-hidden rounded-lg bg-blush shadow-[0_1px_0_rgba(31,26,28,0.06),0_12px_32px_-16px_rgba(31,26,28,0.35)]"
        style={{ width: maxW || "100%", height: scale ? frame.h * scale : undefined, aspectRatio: scale ? undefined : `${frame.w} / ${frame.h}` }}>
        {hero ? (
          <div inert aria-hidden="true" style={{ width: frame.w, height: frame.h, transform: `scale(${scale})`, transformOrigin: "top left" }}
            className={`[&>section]:!h-full [&>section]:!min-h-0 ${mode === "phone" ? "[&_h2]:!text-[2.75rem] [&>section>:last-child]:!hidden" : ""}`}>
            <Hero key={hero.mediaUrl} slides={[hero]} />
          </div>
        ) : (
          <div className="grid h-full place-items-center p-6 text-center text-sm text-ink/60">
            {slide.mediaUrl ? "this address can't be previewed — upload the file here instead" : "add a photo or video to see the banner"}
          </div>
        )}
      </div>
    </div>
  );
}
