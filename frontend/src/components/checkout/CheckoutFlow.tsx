"use client";

import Link from "next/link";
import { useCallback, useEffect, useState } from "react";
import type { Address } from "@/components/account/AddressForm";
import { useAuth } from "@/components/auth/AuthProvider";
import { VerifyBanner } from "@/components/auth/VerifyBanner";
import { BlockSkeleton } from "@/components/ui/Skeletons";
import { ApiError, apiFetch } from "@/lib/api";
import { useCart } from "@/lib/cart-store";
import { pushBagForCheckout } from "@/lib/cart-sync";
import type { CartView, CheckoutQuote, PlaceOrderPayload, ShippingMethod } from "@/lib/orders";
import { AddressStep } from "./AddressStep";
import { BagReview } from "./BagReview";
import { DeliveryStep } from "./DeliveryStep";
import { PackagingStep } from "./PackagingStep";
import { PayButton } from "./PayButton";
import { Step } from "./Step";
import { SummaryPanel } from "./SummaryPanel";

const firstName = (full?: string) => (full ?? "").trim().split(/\s+/)[0] ?? "";

export function CheckoutFlow() {
  const { me } = useAuth();
  const [cart, setCart] = useState<CartView | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [ready, setReady] = useState(false);
  const [addresses, setAddresses] = useState<Address[] | null>(null);
  const [addressId, setAddressId] = useState<string | null>(null);
  const [method, setMethod] = useState<ShippingMethod>("STANDARD");
  const [quote, setQuote] = useState<CheckoutQuote | null>(null);
  const [undeliverable, setUndeliverable] = useState<string | null>(null);
  const [packagingName, setPackagingName] = useState(() => firstName(me?.fullName));

  useEffect(() => {
    let cancelled = false;
    Promise.all([pushBagForCheckout(), apiFetch<Address[]>("/api/account/addresses")])
      .then(([bag, saved]) => {
        if (cancelled) return;
        setCart(bag);
        setAddresses(saved);
        setAddressId((saved.find((a) => a.isDefault) ?? saved[0])?.id ?? null);
      })
      .catch((e) => !cancelled && setError(e instanceof ApiError ? e.detail : "couldn't load checkout — refresh to try again"));
    return () => {
      cancelled = true;
    };
  }, []);

  useEffect(() => {
    if (!addressId) return;
    let cancelled = false;
    apiFetch<CheckoutQuote>("/api/account/checkout/quote", { json: { addressId, shippingMethod: method } })
      .then((q) => {
        if (cancelled) return;
        setUndeliverable(null);
        setQuote(q);
        setCart(q.cart);
        // Delhivery may not offer express to every pincode: fall back to standard.
        if (!q.shippingOptions.some((o) => o.method === method) && q.shippingOptions.length) setMethod(q.shippingOptions[0].method);
      })
      .catch((e) => {
        if (cancelled) return;
        setQuote(null);
        if (e instanceof ApiError && e.status === 409 && e.body?.code === "UNDELIVERABLE") {
          setUndeliverable(String(e.body.pincode ?? ""));
        } else if (e instanceof ApiError && e.status === 400 && method === "EXPRESS") {
          setMethod("STANDARD");
        }
      });
    return () => {
      cancelled = true;
    };
  }, [addressId, method, cart?.subtotal]);

  const fixBag = useCallback(async () => {
    if (!cart) return;
    const store = useCart.getState();
    for (const l of cart.lines) {
      if (l.problem === "ONLY_N_LEFT") store.setQty(l.slug, l.size, l.available);
      if (l.problem === "SOLD_OUT" || l.problem === "UNAVAILABLE") store.remove(l.slug, l.size);
    }
    setCart(await pushBagForCheckout());
  }, [cart]);

  const onCartProblem = useCallback((updated: CartView | null) => {
    if (updated) setCart(updated);
    else void pushBagForCheckout().then(setCart);
  }, []);

  const refreshQuote = useCallback(async () => {
    if (!addressId) return null;
    try {
      const q = await apiFetch<CheckoutQuote>("/api/account/checkout/quote", { json: { addressId, shippingMethod: method } });
      setQuote(q);
      setCart(q.cart);
      return q.total;
    } catch {
      return null;
    }
  }, [addressId, method]);

  if (error) return <p className="rounded-2xl bg-blush px-5 py-4 text-sm text-pink-deep">{error}</p>;
  if (!cart || addresses === null) return <BlockSkeleton className="h-[520px]" />;
  if (cart.lines.length === 0) {
    return (
      <div className="py-16 text-center">
        <p className="font-display text-3xl lowercase">your bag is empty</p>
        <Link href="/shop" className="mt-6 inline-block rounded-full border border-ink px-6 py-2.5 text-sm lowercase hover:bg-ink hover:text-cream">shop all</Link>
      </div>
    );
  }

  const verified = me?.emailVerified ?? false;
  const payload = (): PlaceOrderPayload | null =>
    addressId ? { addressId, shippingMethod: method, packagingName: packagingName.trim() } : null;
  const canPay = verified && ready && !!addressId && !!quote && !undeliverable;

  return (
    <div className="grid gap-10 lg:grid-cols-[1fr_380px] lg:items-start">
      <div className="space-y-8">
        {!verified && <VerifyBanner />}
        <Step n={1} title="your bag" aside={<Link href="/shop" className="text-sm lowercase underline underline-offset-4">keep shopping</Link>}>
          <BagReview cart={cart} onReadyChange={setReady} onFix={fixBag} />
        </Step>
        <Step n={2} title="delivery address">
          <AddressStep
            addresses={addresses}
            selected={addressId}
            onSelect={setAddressId}
            onAdded={(a) => {
              setAddresses((list) => [...(list ?? []), a]);
              setAddressId(a.id);
            }}
          />
        </Step>
        <Step n={3} title="delivery">
          <DeliveryStep options={quote?.shippingOptions ?? []} value={method} onChange={setMethod} undeliverable={undeliverable} />
        </Step>
        <Step n={4} title="packaging">
          <PackagingStep value={packagingName} onChange={setPackagingName} />
        </Step>
      </div>
      <SummaryPanel subtotal={cart.subtotal} count={cart.count} shippingFee={quote ? quote.shippingFee : null} total={quote ? quote.total : cart.subtotal}>
        <PayButton
          total={quote ? quote.total : cart.subtotal}
          payload={payload}
          disabled={!canPay}
          disabledLabel={!verified ? "confirm your email to pay" : !addressId ? "add a delivery address" : !ready ? "fix your bag to continue" : undefined}
          onCartProblem={onCartProblem}
          onTotalChanged={refreshQuote}
        />
      </SummaryPanel>
    </div>
  );
}
