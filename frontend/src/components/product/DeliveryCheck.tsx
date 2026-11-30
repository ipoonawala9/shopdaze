"use client";

import { useState, useSyncExternalStore, type FormEvent } from "react";
import { ApiError } from "@/lib/api";
import { formatPaise } from "@/lib/format";
import { checkDelivery, PINCODE, type DeliveryCheck as Result } from "@/lib/shipping";

const STORAGE_KEY = "daze_pincode";

const noSubscription = () => () => {};

function savedPincode(): string {
  try {
    return localStorage.getItem(STORAGE_KEY) ?? "";
  } catch {
    return "";
  }
}

export function DeliveryCheck({ slug }: { slug: string }) {
  // The last checked pincode, read without a server/browser mismatch (the server has no localStorage).
  const saved = useSyncExternalStore(noSubscription, savedPincode, () => "");
  const [typed, setPincode] = useState<string | null>(null);
  const pincode = typed ?? saved;
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    const pin = pincode.trim();
    setResult(null);
    if (!PINCODE.test(pin)) {
      setError("enter a valid 6-digit pincode");
      return;
    }
    setError(null);
    setBusy(true);
    try {
      setResult(await checkDelivery(pin, slug));
      try {
        localStorage.setItem(STORAGE_KEY, pin);
      } catch {
        /* storage blocked: nothing to remember */
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.detail : "couldn't check delivery — try again");
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={onSubmit} className="space-y-2" noValidate>
      <label htmlFor="delivery-pincode" className="block text-sm lowercase">check delivery to your pincode</label>
      <div className="flex gap-2">
        <input
          id="delivery-pincode"
          inputMode="numeric"
          autoComplete="postal-code"
          maxLength={6}
          value={pincode}
          onChange={(e) => setPincode(e.target.value.replace(/\D/g, ""))}
          aria-invalid={error ? true : undefined}
          aria-describedby="delivery-pincode-result"
          className="w-full rounded-full border border-line bg-white px-4 py-2.5 text-sm outline-none transition-colors focus:border-ink aria-[invalid=true]:border-pink-deep"
        />
        <button type="submit" disabled={busy} className="rounded-full border border-ink px-5 text-sm lowercase transition-colors hover:bg-ink hover:text-cream disabled:opacity-50">
          check
        </button>
      </div>
      <div id="delivery-pincode-result" aria-live="polite" className="text-xs">
        {error && <p className="text-pink-deep">{error}</p>}
        {result && !result.serviceable && <p className="text-pink-deep">we can&apos;t deliver to {result.pincode} yet</p>}
        {result?.serviceable && (
          <div className="space-y-0.5">
            <p className="font-medium">delivers to {result.pincode}</p>
            {result.options.map((o) => (
              <p key={o.method} className="text-muted">{`${o.label} · ${o.estimate} · ${o.feePaise === 0 ? "free" : formatPaise(o.feePaise)}`}</p>
            ))}
          </div>
        )}
      </div>
    </form>
  );
}
