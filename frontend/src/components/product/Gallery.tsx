"use client";

import Image from "next/image";
import { useCallback, useState } from "react";
import { type Media, MediaViewer } from "./MediaViewer";

/** A product's photos and videos: a swipe strip on phones, a grid on desktop. Any of them opens full screen. */
export function Gallery({ images: media, name }: { images: Media[]; name: string }) {
  const [viewing, setViewing] = useState<number | null>(null);
  const [active, setActive] = useState(0);
  const close = useCallback(() => setViewing(null), []);
  if (!media.length) return <div className="aspect-[3/4] rounded-3xl bg-blush" />;

  return (
    <div>
      {/* mobile: swipe */}
      <div className="lg:hidden">
        <div
          className="flex snap-x snap-mandatory gap-2 overflow-x-auto [scrollbar-width:none]"
          onScroll={(e) => {
            const el = e.currentTarget;
            setActive(Math.round(el.scrollLeft / el.clientWidth));
          }}
        >
          {media.map((m, i) => (
            <Tile key={m.url} item={m} first={i === 0} sizes="100vw" onOpen={() => setViewing(i)} className="aspect-[3/4] w-full shrink-0 snap-center" />
          ))}
        </div>
        <div className="mt-3 flex justify-center gap-1.5" aria-hidden="true">
          {media.map((m, i) => (
            <span key={m.url} className={`h-1.5 rounded-full transition-all ${i === active ? "w-5 bg-ink" : "w-1.5 bg-line"}`} />
          ))}
        </div>
      </div>
      {/* desktop: stacked grid */}
      <div className="hidden grid-cols-2 gap-3 lg:grid">
        {media.map((m, i) => (
          <Tile key={m.url} item={m} first={i === 0} sizes={i === 0 ? "55vw" : "28vw"} onOpen={() => setViewing(i)}
            className={`cursor-zoom-in ${i === 0 ? "col-span-2 aspect-[4/5]" : "aspect-[3/4]"}`} />
        ))}
      </div>
      <MediaViewer media={media} name={name} index={viewing} onIndex={setViewing} onClose={close} />
    </div>
  );
}

function Tile({ item, first, sizes, onOpen, className }: { item: Media; first: boolean; sizes: string; onOpen: () => void; className: string }) {
  const video = item.kind === "VIDEO";
  const src = video ? item.posterUrl : item.url;
  return (
    <button type="button" onClick={onOpen} aria-label={video ? `play ${item.alt} full screen` : `view ${item.alt} full screen`}
      className={`relative overflow-hidden rounded-3xl bg-blush ${className}`}>
      {src && <Image src={src} alt={item.alt} fill priority={first} sizes={sizes} className="object-cover transition-transform duration-700 hover:scale-[1.02]" />}
      {video && (
        <span aria-hidden="true" className="absolute inset-0 grid place-items-center">
          <span className="grid size-14 place-items-center rounded-full bg-cream/90 text-ink">
            <svg width="20" height="20" viewBox="0 0 24 24" fill="currentColor"><path d="M8 5.5v13l11-6.5z" /></svg>
          </span>
        </span>
      )}
    </button>
  );
}
