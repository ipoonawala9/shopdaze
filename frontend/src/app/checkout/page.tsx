import type { Metadata } from "next";
import { ButtonLink } from "@/components/ui/Button";

export const metadata: Metadata = { title: "checkout", robots: { index: false } };

/** Placeholder until payments and shipping go live (Plan 2). Your bag stays saved on this device. */
export default function CheckoutPage() {
  return (
    <div className="mx-auto max-w-xl px-4 py-28 text-center sm:px-6">
      <p className="font-script text-6xl text-pink-deep">almost there</p>
      <h1 className="mt-2 text-3xl lowercase">checkout opens very soon</h1>
      <p className="mt-3 text-muted">we&apos;re putting the finishing touches on payments and delivery. your bag is saved on this device.</p>
      <ButtonLink href="/shop" variant="secondary" className="mt-8">keep browsing</ButtonLink>
    </div>
  );
}
