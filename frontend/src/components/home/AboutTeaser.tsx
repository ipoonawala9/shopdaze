import Image from "next/image";
import { connection } from "next/server";
import { ButtonLink } from "@/components/ui/Button";
import { Reveal } from "@/components/ui/Reveal";
import { serverFetch } from "@/lib/server-api";
import type { SiteContent } from "@/lib/types";

export async function AboutTeaser() {
  await connection();
  const about = await serverFetch<SiteContent>("/api/content/about");
  const first = about.bodyMarkdown.split(/\n\s*\n/)[0];
  return (
    <section className="mx-auto grid max-w-7xl items-center gap-10 px-4 sm:px-6 md:grid-cols-2">
      <Reveal className="relative aspect-[4/5] overflow-hidden rounded-[2rem] bg-blush">
        <Image src="/lifestyle/duo.webp" alt="Two friends wearing the Rosie Sip Mini Dress and the Lemonade Set" fill sizes="(min-width:768px) 45vw, 100vw" className="object-cover" />
      </Reveal>
      <Reveal delay={0.1}>
        <p className="mb-2 text-xs lowercase tracking-wide text-pink-deep">about dazé</p>
        <h2 className="text-3xl lowercase sm:text-4xl">made for days that feel a little more like you</h2>
        <p className="mt-5 leading-relaxed text-muted">{first}</p>
        <p className="mt-4 font-script text-4xl text-pink-deep">with love, Disha</p>
        <ButtonLink href="/about" variant="secondary" className="mt-6">our story</ButtonLink>
      </Reveal>
    </section>
  );
}
