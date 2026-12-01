import { getSiteChrome } from "@/lib/site-chrome";
import type { HeroSlide } from "@/lib/types";
import { Hero } from "./Hero";

/** Shown when the API can't be reached: the launch banner, so the home page never opens on an empty screen. */
const FALLBACK: HeroSlide[] = [{
  mediaKind: "IMAGE",
  mediaUrl: "/lifestyle/hero-1.webp",
  mobileMediaUrl: null,
  posterUrl: null,
  alt: "Three friends in a garden wearing the Vanilla Latte Mini Dress, the Avocado Set and the Cherry Berry Top",
  eyebrow: null,
  headline: null,
  headlineAccent: null,
  primaryCta: { label: "shop now", href: "/shop" },
  secondaryCta: null,
}];

/** The hero banners as the shop last saved them in the admin. */
export async function HomeHero() {
  const site = await getSiteChrome();
  return <Hero slides={site?.heroSlides?.length ? site.heroSlides : FALLBACK} />;
}
