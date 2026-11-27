import Image from "next/image";
import { InstagramIcon } from "@/components/ui/Icons";
import { SITE } from "@/lib/site";

const TILES = [1, 2, 3, 4, 5, 6].map((n) => `/lifestyle/insta-${n}.webp`);

export function InstagramTiles() {
  return (
    <section className="mx-auto max-w-7xl px-4 sm:px-6">
      <div className="mb-6 flex items-end justify-between">
        <h2 className="text-3xl lowercase sm:text-4xl">on {SITE.instagramHandle}</h2>
        <a href={SITE.instagram} target="_blank" rel="noopener noreferrer" className="hidden items-center gap-2 text-sm lowercase hover:text-pink-deep sm:inline-flex">
          <InstagramIcon width={18} height={18} /> follow along
        </a>
      </div>
      <ul className="grid grid-cols-3 gap-2 sm:gap-3 lg:grid-cols-6">
        {TILES.map((src) => (
          <li key={src}>
            <a href={SITE.instagram} target="_blank" rel="noopener noreferrer" aria-label="see dazé on instagram" className="group relative block aspect-square overflow-hidden rounded-xl bg-blush">
              <Image src={src} alt="" fill sizes="(min-width:1024px) 16vw, 33vw" className="object-cover transition-transform duration-700 group-hover:scale-105" />
            </a>
          </li>
        ))}
      </ul>
    </section>
  );
}
