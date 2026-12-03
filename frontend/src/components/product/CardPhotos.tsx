"use client";

import Image from "next/image";
import Link from "next/link";
import { type MouseEvent, type PointerEvent, useRef, useState } from "react";
import { ChevronLeftIcon, ChevronRightIcon } from "@/components/ui/Icons";

const SIZES = "(min-width:1024px) 30vw, 50vw";

type Props = { href: string; name: string; photos: string[]; alt: string; soldOut?: boolean; priority?: boolean };

/**
 * A product's photos on a list: swipe on a phone, arrows with a mouse or keyboard. The strip links to the product for
 * pointers only; the product's name is the link assistive tech and the keyboard use. Photos after the first load once
 * someone shows interest in the card.
 */
export function CardPhotos({ href, name, photos, alt, soldOut = false, priority = false }: Props) {
  const strip = useRef<HTMLDivElement>(null);
  const [index, setIndex] = useState(0);
  const [engaged, setEngaged] = useState(false);
  const usedArrows = useRef(false);
  const many = photos.length > 1;

  const show = (to: number) => {
    const el = strip.current;
    if (!el) return;
    const i = (to + photos.length) % photos.length;
    const still = window.matchMedia?.("(prefers-reduced-motion: reduce)").matches;
    setIndex(i);
    el.scrollTo({ left: i * el.clientWidth, behavior: still ? "auto" : "smooth" });
  };
  const step = (e: MouseEvent, by: number) => {
    e.preventDefault();
    e.stopPropagation();
    usedArrows.current = true;
    setEngaged(true);
    show(index + by);
  };
  const onEnter = (e: PointerEvent) => {
    if (e.pointerType !== "mouse" || !many) return;
    setEngaged(true);
    if (index === 0) show(1);
  };
  const onLeave = (e: PointerEvent) => {
    if (e.pointerType !== "mouse" || !many) return;
    if (!usedArrows.current) show(0);
    usedArrows.current = false;
  };

  const arrow =
    "absolute top-1/2 z-10 hidden size-9 -translate-y-1/2 place-items-center rounded-full bg-cream/85 text-ink opacity-0 transition-opacity duration-200 hover:bg-cream focus-visible:pointer-events-auto focus-visible:opacity-100 group-hover/photos:pointer-events-auto group-hover/photos:opacity-100 pointer-events-none pointer-fine:grid";

  return (
    <div className="group/photos relative aspect-[3/4] overflow-hidden rounded-2xl bg-blush" onPointerEnter={onEnter} onPointerLeave={onLeave} onFocus={() => setEngaged(true)}>
      <Link href={href} tabIndex={-1} aria-hidden="true" prefetch={false} draggable={false} className="absolute inset-0 block">
        <div
          ref={strip}
          data-testid="card-photos"
          data-lenis-prevent-horizontal
          tabIndex={-1} // a scroll container is a keyboard stop unless told otherwise
          className="flex h-full snap-x snap-mandatory overflow-x-auto overflow-y-hidden [scrollbar-width:none] [&::-webkit-scrollbar]:hidden"
          onTouchStart={() => setEngaged(true)}
          onScroll={(e) => {
            const el = e.currentTarget;
            if (el.clientWidth) setIndex(Math.round(el.scrollLeft / el.clientWidth));
            setEngaged(true);
          }}
        >
          {photos.map((src, i) => (
            <span key={src} className="relative block h-full w-full shrink-0 snap-center">
              {(i === 0 || engaged) && (
                <Image src={src} alt={i === 0 ? alt : ""} fill priority={priority && i === 0} sizes={SIZES} draggable={false} className="object-cover" />
              )}
            </span>
          ))}
        </div>
      </Link>
      {soldOut && <span className="pointer-events-none absolute left-3 top-3 rounded-full bg-cream/90 px-3 py-1 text-xs lowercase text-ink">sold out</span>}
      {many && (
        <>
          <button type="button" aria-label={`previous photo of ${name}`} onClick={(e) => step(e, -1)} className={`${arrow} left-2`}><ChevronLeftIcon width={18} height={18} /></button>
          <button type="button" aria-label={`next photo of ${name}`} onClick={(e) => step(e, 1)} className={`${arrow} right-2`}><ChevronRightIcon width={18} height={18} /></button>
          <span aria-hidden="true" className="pointer-events-none absolute inset-x-0 bottom-2.5 flex justify-center gap-1">
            {photos.map((src, i) => <span key={src} className={`h-1 rounded-full transition-all ${i === index ? "w-4 bg-cream" : "w-1 bg-cream/60"}`} />)}
          </span>
        </>
      )}
    </div>
  );
}
