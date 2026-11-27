import Image from "next/image";
import Link from "next/link";
import { connection } from "next/server";
import { Reveal } from "@/components/ui/Reveal";
import { serverFetch } from "@/lib/server-api";
import type { Category } from "@/lib/types";

export async function CategoryTiles({ large = false }: { large?: boolean }) {
  await connection();
  const categories = await serverFetch<Category[]>("/api/categories");
  return (
    <ul className={`grid gap-3 sm:gap-5 ${large ? "grid-cols-1 sm:grid-cols-2" : "grid-cols-2 lg:grid-cols-4"}`}>
      {categories.map((c, i) => (
        <li key={c.slug}>
          <Reveal delay={i * 0.06}>
            <Link href={`/shop/${c.slug}`} className="group relative block overflow-hidden rounded-3xl bg-blush">
              <div className={`relative ${large ? "aspect-[4/3]" : "aspect-[3/4]"}`}>
                {c.imageUrl && (
                  <Image src={c.imageUrl} alt="" fill sizes={large ? "(min-width:640px) 50vw, 100vw" : "(min-width:1024px) 25vw, 50vw"}
                    className="object-cover transition-transform duration-700 ease-[var(--ease-soft)] group-hover:scale-105" />
                )}
                <div className="absolute inset-0 bg-gradient-to-t from-ink/55 to-transparent" />
              </div>
              <div className="absolute inset-x-0 bottom-0 flex items-end justify-between p-4 text-cream sm:p-5">
                <span className={`font-display lowercase ${large ? "text-4xl" : "text-2xl sm:text-3xl"}`}>{c.name}</span>
                <span className="text-xs">{c.productCount} {c.productCount === 1 ? "piece" : "pieces"}</span>
              </div>
            </Link>
          </Reveal>
        </li>
      ))}
    </ul>
  );
}
