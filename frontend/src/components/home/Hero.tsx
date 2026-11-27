import Image from "next/image";
import { ButtonLink } from "@/components/ui/Button";
import { NameTag } from "./NameTag";

export function Hero() {
  return (
    <section className="relative isolate overflow-hidden">
      <div className="relative h-[82svh] min-h-[540px] w-full">
        <Image
          src="/lifestyle/hero-1.webp"
          alt="Three friends in a garden wearing the Vanilla Latte Mini Dress, the Avocado Set and the Cherry Berry Top"
          fill priority sizes="100vw"
          className="object-cover object-[50%_62%]"
        />
        <div className="absolute inset-0 bg-gradient-to-t from-ink/65 via-ink/10 to-transparent" />
      </div>
      <div className="absolute inset-x-0 bottom-0 mx-auto max-w-7xl px-4 pb-12 sm:px-6 sm:pb-16">
        <p className="mb-3 text-sm lowercase tracking-wide text-cream/90">collection 1 · what&apos;s on the menu?</p>
        <h1 className="max-w-3xl text-[clamp(2.75rem,8vw,6.5rem)] leading-[0.95] lowercase text-cream">
          summer, but make it <span className="text-pink">dazé</span>
        </h1>
        <div className="mt-8 flex flex-wrap gap-3">
          <ButtonLink href="/shop" variant="light">shop now</ButtonLink>
          <ButtonLink href="/collections/whats-on-the-menu" variant="outlineLight">see the menu</ButtonLink>
        </div>
      </div>
      <NameTag className="absolute right-6 top-24 hidden md:block lg:right-16" />
    </section>
  );
}
