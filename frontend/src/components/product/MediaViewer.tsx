"use client";

import Image from "next/image";
import { type TouchEvent, useEffect, useRef } from "react";
import { ChevronLeftIcon, ChevronRightIcon, CloseIcon } from "@/components/ui/Icons";
import { useFocusTrap } from "@/components/ui/useFocusTrap";

export type Media = { url: string; alt: string; kind?: "IMAGE" | "VIDEO"; posterUrl?: string | null };

const SWIPE_MIN_PX = 40;
const round = "absolute z-10 grid size-11 place-items-center rounded-full bg-cream/90 text-ink transition-colors hover:bg-cream focus-visible:outline-cream";

type Props = { media: Media[]; name: string; index: number | null; onIndex: (i: number) => void; onClose: () => void };

/** A product's photos and videos filling the screen. Closed while {@code index} is null. */
export function MediaViewer({ media, name, index, onIndex, onClose }: Props) {
  const panel = useRef<HTMLDivElement>(null);
  const touch = useRef<{ x: number; y: number } | null>(null);
  const open = index !== null && media.length > 0;
  const count = media.length;
  const many = count > 1;
  useFocusTrap(panel, open, onClose);

  useEffect(() => {
    if (!open || !many) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.target instanceof HTMLVideoElement) return; // the arrows seek there
      if (e.key === "ArrowRight") onIndex(((index ?? 0) + 1) % count);
      else if (e.key === "ArrowLeft") onIndex(((index ?? 0) - 1 + count) % count);
    };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [open, many, index, count, onIndex]);

  if (!open) return null;
  const item = media[Math.min(index, count - 1)];
  const next = () => onIndex((index + 1) % count);
  const previous = () => onIndex((index - 1 + count) % count);

  const zoomed = () => (window.visualViewport?.scale ?? 1) > 1.01; // a one-finger drag then pans the photo

  const onTouchStart = (e: TouchEvent) => {
    const t = e.touches[0];
    // a drag on a video is its own scrubber; two fingers are a pinch
    touch.current = t && e.touches.length === 1 && !zoomed() && !(e.target instanceof HTMLVideoElement) ? { x: t.clientX, y: t.clientY } : null;
  };
  const onTouchEnd = (e: TouchEvent) => {
    const start = touch.current;
    const t = e.changedTouches[0];
    touch.current = null;
    if (!many || !start || !t || zoomed()) return;
    const dx = t.clientX - start.x;
    if (Math.abs(dx) < SWIPE_MIN_PX || Math.abs(dx) < Math.abs(t.clientY - start.y)) return;
    if (dx < 0) next();
    else previous();
  };

  return (
    <div ref={panel} role="dialog" aria-modal="true" aria-label={name} tabIndex={-1} data-lenis-prevent
      className="fixed inset-0 z-[70] bg-ink" onTouchStart={onTouchStart} onTouchEnd={onTouchEnd}>
      <button type="button" aria-label="close" onClick={onClose} className={`${round} right-3 top-3 sm:right-6 sm:top-6`}><CloseIcon /></button>
      {item.kind === "VIDEO" ? <ViewerVideo key={item.url} item={item} /> : (
        <Image key={item.url} src={item.url} alt={item.alt} fill sizes="100vw" quality={75} priority className="object-contain" />
      )}
      {many && (
        <>
          <button type="button" aria-label="previous" onClick={previous} className={`${round} left-3 top-1/2 -translate-y-1/2 sm:left-6`}><ChevronLeftIcon /></button>
          <button type="button" aria-label="next" onClick={next} className={`${round} right-3 top-1/2 -translate-y-1/2 sm:right-6`}><ChevronRightIcon /></button>
          <p aria-live="polite" className="pointer-events-none absolute left-4 top-5 z-10 rounded-full bg-ink/60 px-3 py-1 text-sm tabular-nums text-cream sm:left-6 sm:top-8">{index + 1} / {count}</p>
        </>
      )}
    </div>
  );
}

function ViewerVideo({ item }: { item: Media }) {
  const video = useRef<HTMLVideoElement>(null);
  useEffect(() => {
    const el = video.current;
    return () => el?.pause();
  }, []);
  return (
    <video ref={video} src={item.url} poster={item.posterUrl ?? undefined} aria-label={item.alt} controls playsInline preload="metadata"
      className="absolute inset-0 h-full w-full object-contain" />
  );
}
