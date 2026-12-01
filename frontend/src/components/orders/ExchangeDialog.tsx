"use client";

import Link from "next/link";
import { useEffect, useRef, useState, type ChangeEvent, type FormEvent } from "react";
import { SizeSelector } from "@/components/product/SizeSelector";
import { FormError } from "@/components/ui/Field";
import { Modal } from "@/components/ui/Modal";
import { ApiError, apiFetch } from "@/lib/api";
import type { OrderItem, UploadTicket, UploadedImage } from "@/lib/orders";

const SIZES = ["XS", "S", "M", "L"] as const;
const MAX_REASON = 500;
const MAX_PHOTOS = 3;

type Photo = { key: number; preview: string | null; image: UploadedImage };

function preview(file: File): string | null {
  try {
    return URL.createObjectURL(file);
  } catch {
    return null;
  }
}

export function ExchangeDialog({ open, onClose, orderNumber, item, onRequested }: {
  open: boolean; onClose: () => void; orderNumber: string; item: OrderItem; onRequested: () => void;
}) {
  const [size, setSize] = useState<string | null>(null);
  const [qty, setQty] = useState(item.qty);
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [ticket, setTicket] = useState<UploadTicket | null>(null);
  const [photos, setPhotos] = useState<Photo[]>([]);
  const [uploading, setUploading] = useState(false);
  const [photoError, setPhotoError] = useState<string | null>(null);
  const nextKey = useRef(0);
  const canSend = !!size && reason.trim().length > 0 && !busy && !uploading;

  // Photos are optional: the input only appears when the API hands out an upload slot (it says 503 when uploads aren't set up).
  useEffect(() => {
    if (!open) return;
    let cancelled = false;
    apiFetch<UploadTicket>("/api/account/uploads/exchange-photo", { method: "POST" })
      .then((t) => { if (!cancelled && t && typeof t.uploadUrl === "string") setTicket(t); })
      .catch(() => {});
    return () => { cancelled = true; };
  }, [open]);

  async function onPick(e: ChangeEvent<HTMLInputElement>) {
    const input = e.currentTarget;
    const files = Array.from(input.files ?? []);
    input.value = "";
    if (!ticket || files.length === 0) return;
    setPhotoError(null);
    const room = MAX_PHOTOS - photos.length;
    if (files.length > room) setPhotoError(`you can add up to ${MAX_PHOTOS} photos`);
    setUploading(true);
    try {
      for (const file of files.slice(0, Math.max(room, 0))) {
        if (file.size > ticket.maxBytes) {
          setPhotoError("that photo is over 10 MB");
          continue;
        }
        const form = new FormData();
        form.append("file", file);
        form.append("api_key", ticket.apiKey);
        form.append("timestamp", String(ticket.timestamp));
        form.append("folder", ticket.folder);
        form.append("allowed_formats", ticket.allowedFormats);
        form.append("signature", ticket.signature);
        try {
          // Straight to Cloudinary: a plain request, no CSRF header and no cookies.
          const res = await fetch(ticket.uploadUrl, { method: "POST", body: form, credentials: "omit" });
          const data = res.ok ? await res.json() : null;
          if (!data?.public_id) throw new Error("upload failed");
          const image: UploadedImage = { publicId: data.public_id, version: data.version, format: data.format, signature: data.signature };
          setPhotos((prev) => [...prev, { key: nextKey.current++, preview: preview(file), image }]);
        } catch {
          setPhotoError("couldn't upload that photo — try another");
        }
      }
    } finally {
      setUploading(false);
    }
  }

  function removePhoto(key: number) {
    setPhotos((prev) => {
      const gone = prev.find((p) => p.key === key);
      if (gone?.preview) URL.revokeObjectURL?.(gone.preview);
      return prev.filter((p) => p.key !== key);
    });
  }

  async function onSubmit(e: FormEvent) {
    e.preventDefault();
    if (!canSend) return;
    setBusy(true);
    setError(null);
    try {
      await apiFetch(`/api/account/orders/${encodeURIComponent(orderNumber)}/exchanges`, {
        json: {
          itemId: item.id, size, qty, reason: reason.trim(),
          ...(photos.length > 0 ? { photos: photos.map((p) => p.image) } : {}),
        },
      });
      onRequested();
      onClose();
    } catch (err) {
      setError(err instanceof ApiError ? err.detail : "couldn't send your request — try again");
    } finally {
      setBusy(false);
    }
  }

  return (
    <Modal open={open} onClose={onClose} title="request a size exchange">
      <form onSubmit={onSubmit} className="space-y-5 text-sm">
        <p className="text-muted">{item.name} · you have size {item.size}</p>
        <div>
          <p className="mb-2 lowercase">new size</p>
          <SizeSelector sizes={SIZES.filter((s) => s !== item.size).map((s) => ({ size: s, inStock: true }))} value={size} onChange={setSize} />
        </div>
        {item.qty > 1 && (
          <div>
            <label htmlFor="exchange-qty" className="mb-1.5 block lowercase">how many</label>
            <select id="exchange-qty" value={qty} onChange={(e) => setQty(Number(e.target.value))} className="rounded-2xl border border-line bg-white px-4 py-2.5">
              {Array.from({ length: item.qty }, (_, i) => i + 1).map((n) => <option key={n} value={n}>{n}</option>)}
            </select>
          </div>
        )}
        <div>
          <label htmlFor="exchange-reason" className="mb-1.5 block lowercase">what&apos;s not right about the fit?</label>
          <textarea id="exchange-reason" rows={3} maxLength={MAX_REASON} value={reason} onChange={(e) => setReason(e.target.value)}
            className="w-full rounded-2xl border border-line bg-white px-4 py-3 outline-none focus:border-ink" />
          <p className="mt-1 text-right text-xs text-muted">{reason.length}/{MAX_REASON}</p>
        </div>
        {ticket && (
          <div>
            <label htmlFor="exchange-photos" className="mb-1.5 block lowercase">add photos (up to {MAX_PHOTOS})</label>
            <input id="exchange-photos" type="file" accept="image/*" multiple disabled={uploading || photos.length >= MAX_PHOTOS} onChange={onPick}
              className="block w-full text-xs file:mr-3 file:rounded-full file:border file:border-line file:bg-white file:px-4 file:py-2 file:lowercase" />
            {uploading && <p className="mt-2 text-xs text-muted">uploading…</p>}
            {photoError && <p role="alert" className="mt-2 text-xs text-pink-deep">{photoError}</p>}
            {photos.length > 0 && (
              <ul className="mt-3 flex gap-3">
                {photos.map((p, i) => (
                  <li key={p.key} className="relative h-20 w-20 overflow-hidden rounded-2xl border border-line bg-white">
                    {p.preview ? (
                      // eslint-disable-next-line @next/next/no-img-element
                      <img src={p.preview} alt={`photo ${i + 1}`} className="h-full w-full object-cover" />
                    ) : (
                      <span className="flex h-full items-center justify-center text-xs text-muted">photo {i + 1}</span>
                    )}
                    <button type="button" onClick={() => removePhoto(p.key)} aria-label={`remove photo ${i + 1}`}
                      className="absolute right-1 top-1 rounded-full bg-ink/80 px-2 py-0.5 text-xs lowercase text-cream">
                      remove
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </div>
        )}
        <p className="text-xs text-muted">
          exchanges are for size only. the item must be unworn with tags attached, and you arrange the return shipping.{" "}
          <Link href="/policies/returns-exchanges" className="underline underline-offset-2">read the exchange policy</Link>
        </p>
        <FormError message={error} />
        <button type="submit" disabled={!canSend} className="w-full rounded-full bg-ink py-3.5 lowercase text-cream transition-colors hover:bg-pink-deep disabled:cursor-not-allowed disabled:bg-muted/40">
          send request
        </button>
      </form>
    </Modal>
  );
}
