import Image from "next/image";
import Link from "next/link";
import type { Collection } from "@/lib/types";
import { CollectionChips } from "./CollectionChips";

export function CollectionCard({ collection, wide = false }: { collection: Collection; wide?: boolean }) {
  const note = (collection.state === "COMING_SOON" && collection.teaser) || collection.description;
  return (
    <Link href={`/collections/${collection.slug}`} className="group block">
      <div className={`relative overflow-hidden rounded-3xl bg-blush ${wide ? "aspect-[4/5] sm:aspect-[21/9]" : "aspect-[4/5] sm:aspect-[4/3]"}`}>
        {collection.bannerUrl ? (
          <>
            <Image src={collection.bannerUrl} alt="" fill sizes={wide ? "100vw" : "(min-width:640px) 50vw, 100vw"}
              className="object-cover transition-transform duration-700 ease-[var(--ease-soft)] group-hover:scale-[1.03]" />
            <span className="absolute inset-0 bg-gradient-to-t from-ink/65 via-ink/10 to-transparent" />
          </>
        ) : (
          <span aria-hidden="true" className="absolute inset-0 grid place-items-center text-7xl text-pink/70">✿</span>
        )}
        <CollectionChips collection={collection} className="absolute left-4 top-4 sm:left-6 sm:top-6" />
        <div className={`absolute inset-x-0 bottom-0 p-5 sm:p-7 ${collection.bannerUrl ? "text-cream" : "text-ink"}`}>
          <h2 className="text-3xl lowercase sm:text-4xl">{collection.name}</h2>
          {note && <p className="mt-1 max-w-md text-sm lowercase opacity-90">{note}</p>}
        </div>
      </div>
    </Link>
  );
}
