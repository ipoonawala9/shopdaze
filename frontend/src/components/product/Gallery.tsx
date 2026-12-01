"use client";

import Image from "next/image";
import { useState } from "react";
import { Modal } from "@/components/ui/Modal";

export function Gallery({ images: media, name }: { images: { url: string; alt: string; kind?: "IMAGE" | "VIDEO" }[]; name: string }) {
  const images = media.filter((m) => m.kind !== "VIDEO");
  const [zoom, setZoom] = useState<number | null>(null);
  const [active, setActive] = useState(0);
  if (!images.length) return <div className="aspect-[3/4] rounded-3xl bg-blush" />;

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
          {images.map((img, i) => (
            <div key={img.url} className="relative aspect-[3/4] w-full shrink-0 snap-center overflow-hidden rounded-3xl bg-blush">
              <Image src={img.url} alt={img.alt} fill priority={i === 0} sizes="100vw" className="object-cover" />
            </div>
          ))}
        </div>
        <div className="mt-3 flex justify-center gap-1.5" aria-hidden="true">
          {images.map((img, i) => (
            <span key={img.url} className={`h-1.5 rounded-full transition-all ${i === active ? "w-5 bg-ink" : "w-1.5 bg-line"}`} />
          ))}
        </div>
      </div>
      {/* desktop: stacked grid, click to zoom */}
      <div className="hidden grid-cols-2 gap-3 lg:grid">
        {images.map((img, i) => (
          <button key={img.url} type="button" onClick={() => setZoom(i)} aria-label={`zoom ${img.alt}`}
            className={`relative overflow-hidden rounded-3xl bg-blush ${i === 0 ? "col-span-2 aspect-[4/5]" : "aspect-[3/4]"} cursor-zoom-in`}>
            <Image src={img.url} alt={img.alt} fill priority={i === 0} sizes={i === 0 ? "55vw" : "28vw"} className="object-cover transition-transform duration-700 hover:scale-[1.02]" />
          </button>
        ))}
      </div>
      <Modal open={zoom !== null} onClose={() => setZoom(null)} title={name} wide>
        {zoom !== null && (
          <div className="relative aspect-[3/4] w-full overflow-hidden rounded-2xl bg-blush">
            <Image src={images[zoom].url} alt={images[zoom].alt} fill sizes="(min-width:768px) 720px, 100vw" className="object-contain" />
          </div>
        )}
      </Modal>
    </div>
  );
}
