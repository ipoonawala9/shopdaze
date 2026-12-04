import { Suspense } from "react";
import { AboutTeaser } from "@/components/home/AboutTeaser";
import { CategoryTiles } from "@/components/home/CategoryTiles";
import { FeaturedCollection } from "@/components/home/FeaturedCollection";
import { HomeHero } from "@/components/home/HomeHero";
import { InstagramTiles } from "@/components/home/InstagramTiles";
import { JoinTheClub } from "@/components/home/JoinTheClub";
import { PickedForYou } from "@/components/home/PickedForYou";
import { Section } from "@/components/ui/Section";
import { BlockSkeleton, GridSkeleton } from "@/components/ui/Skeletons";

export default function Home() {
  return (
    <>
      <h1 className="sr-only">dazé — playful prints, packed with your name</h1>
      <Suspense fallback={<div className="-mt-[var(--header-h)] h-[calc(100svh-2rem)] min-h-[540px] w-full bg-blush bg-gradient-to-b from-ink/60 via-transparent to-transparent" />}>
        <HomeHero />
      </Suspense>
      <div className="space-y-24 pt-20 sm:space-y-32">
        <Suspense fallback={<Section title="what's on the menu?"><GridSkeleton /></Section>}>
          <FeaturedCollection />
        </Suspense>
        <PickedForYou />
        <Section kicker="shop by category" title="find your favourite">
          <Suspense fallback={<BlockSkeleton className="h-72" />}>
            <CategoryTiles />
          </Suspense>
        </Section>
        <Suspense fallback={<div className="mx-auto max-w-7xl px-4 sm:px-6"><BlockSkeleton className="h-[480px]" /></div>}>
          <AboutTeaser />
        </Suspense>
        <InstagramTiles />
        <section className="mx-auto max-w-3xl px-4 text-center sm:px-6">
          <h2 className="text-3xl lowercase sm:text-4xl">join the club</h2>
          <p className="mx-auto mt-3 max-w-md text-sm text-muted">first looks at new drops and little surprises. no spam, ever.</p>
          <div className="mx-auto mt-6 max-w-md text-left"><JoinTheClub compact /></div>
        </section>
      </div>
    </>
  );
}
