import type { Metadata } from "next";
import Image from "next/image";
import { connection } from "next/server";
import { Suspense } from "react";
import { Markdown } from "@/components/content/Markdown";
import { BlockSkeleton } from "@/components/ui/Skeletons";
import { serverFetch } from "@/lib/server-api";
import type { SiteContent } from "@/lib/types";

export const metadata: Metadata = { title: "about us", description: "Why Dazé exists, in the founder's words." };

async function AboutBody() {
  await connection();
  const about = await serverFetch<SiteContent>("/api/content/about");
  const body = about.bodyMarkdown.replace(/\n*With love,\s*\nDisha\.?\s*$/, "");
  return (
    <>
      <Markdown>{body}</Markdown>
      <p className="mt-8 text-sm text-muted">with love,</p>
      <p className="font-script text-6xl text-pink-deep">Disha.</p>
    </>
  );
}

export default function AboutPage() {
  return (
    <div className="mx-auto max-w-7xl px-4 pt-12 sm:px-6">
      <div className="grid gap-12 lg:grid-cols-2">
        <div className="relative aspect-[4/5] overflow-hidden rounded-[2rem] bg-blush lg:sticky lg:top-24 lg:self-start">
          <Image src="/lifestyle/group-1.webp" alt="Friends in a garden wearing Dazé" fill sizes="(min-width:1024px) 50vw, 100vw" className="object-cover" priority />
        </div>
        <article className="max-w-xl">
          <h1 className="text-5xl lowercase">about dazé</h1>
          <Suspense fallback={<BlockSkeleton className="mt-6 h-96" />}>
            <AboutBody />
          </Suspense>
        </article>
      </div>
    </div>
  );
}
