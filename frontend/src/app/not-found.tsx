import { ShopFrame } from "@/components/layout/ShopFrame";
import { ButtonLink } from "@/components/ui/Button";

export default function NotFound() {
  return (
    <ShopFrame>
      <div className="mx-auto max-w-xl px-4 py-28 text-center sm:px-6">
        <p className="font-script text-6xl text-pink-deep">oops</p>
        <h1 className="mt-2 text-3xl lowercase">this page isn&apos;t on the menu</h1>
        <p className="mt-3 text-muted">it may have moved, or the link has a typo.</p>
        <ButtonLink href="/shop" className="mt-8">browse the shop</ButtonLink>
      </div>
    </ShopFrame>
  );
}
