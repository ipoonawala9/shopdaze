import Image from "next/image";
import Link from "next/link";

/** The "DAZÉ by Disha" wordmark with the ™ mark above it. */
export function Logo({ className = "" }: { className?: string }) {
  return (
    <Link href="/" aria-label="Dazé home" className={`relative inline-block ${className}`}>
      <Image src="/brand/logo.webp" alt="Dazé by Disha" width={132} height={70} priority className="h-auto w-[104px] sm:w-[132px]" />
      <span aria-hidden="true" className="absolute -top-1.5 -right-2.5 text-[10px] font-semibold leading-none text-pink-deep">™</span>
      <span className="sr-only">™</span>
    </Link>
  );
}
