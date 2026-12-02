import Image from "next/image";
import Link from "next/link";

/** The "DAZÉ by Disha" wordmark with the ™ mark above it. */
export function Logo({ className = "" }: { className?: string }) {
  return (
    <Link href="/" aria-label="Dazé home" className={`relative inline-block ${className}`}>
      <Image src="/brand/logo.webp" alt="Dazé by Disha" width={132} height={80} priority className="h-auto w-[104px] transition-[filter] duration-300 group-data-[overlay=true]/header:drop-shadow-[0_2px_10px_rgb(31_26_28/0.45)] sm:w-[132px]" />
      <span aria-hidden="true" className="absolute -top-1.5 -right-2.5 text-[10px] font-semibold leading-none text-pink-deep">™</span>
      <span className="sr-only">™</span>
    </Link>
  );
}
