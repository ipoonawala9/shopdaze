"use client";

import { type ChangeEvent, type FormEvent, useEffect, useRef, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import type { AdminCategory, VerifiedMedia } from "@/lib/admin/types";
import { type UploadTicket, UploadAborted, UploadFailed, formatBytes, uploadToCloudinary } from "@/lib/admin/uploads";
import { AdminField, FormAlert, Saved, adminButton } from "../AdminUi";

/**
 * The category tiles: each one's picture (uploaded to the site folder) and its place in the order. Each category saves on
 * its own.
 */
export function CategoryImages({ initial }: { initial: AdminCategory[] }) {
  const stop = useRef<AbortController | null>(null);
  useEffect(() => {
    const controller = new AbortController();
    stop.current = controller;
    return () => controller.abort();
  }, []);
  return (
    <ul className="grid gap-3 sm:grid-cols-2">
      {initial.map((c) => <CategoryRow key={c.id} category={c} stop={stop} />)}
    </ul>
  );
}

function CategoryRow({ category, stop }: { category: AdminCategory; stop: React.RefObject<AbortController | null> }) {
  const adminFetch = useAdminFetch();
  const [saved, setSaved] = useState(category);
  const [imageUrl, setImageUrl] = useState(category.imageUrl);
  const [sort, setSort] = useState(String(category.sortOrder));
  const [progress, setProgress] = useState<number | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [alert, setAlert] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  const dirty = imageUrl !== saved.imageUrl || sort !== String(saved.sortOrder);

  async function pick(e: ChangeEvent<HTMLInputElement>) {
    const input = e.currentTarget;
    const file = input.files?.[0];
    input.value = "";
    const signal = stop.current?.signal;
    if (!file || !signal || signal.aborted) return;
    setAlert(null);
    setDone(false);
    setProgress(0);
    try {
      const ticket = await adminFetch<UploadTicket>("/api/admin/uploads/site-image", { json: { kind: "IMAGE" }, signal });
      if (file.size > ticket.maxBytes) throw new UploadFailed(`it's over the ${formatBytes(ticket.maxBytes)} limit for photos`);
      const uploaded = await uploadToCloudinary(file, ticket, setProgressIfLive(signal, setProgress), signal);
      const verified = await adminFetch<VerifiedMedia>("/api/admin/uploads/verify", { json: { image: uploaded, folder: "site", kind: "IMAGE" }, signal });
      if (signal.aborted) return;
      setImageUrl(verified.url);
      setProgress(null);
    } catch (err) {
      if (err instanceof UploadAborted || signal.aborted) return;
      setProgress(null);
      setAlert(err instanceof ApiError ? err.detail : err instanceof UploadFailed ? `couldn't upload ${file.name} — ${err.message}` : "couldn't upload — try again");
    }
  }

  async function save(e: FormEvent) {
    e.preventDefault();
    const sortOrder = Number.parseInt(sort, 10);
    if (!/^\d{1,3}$/.test(sort.trim()) || !Number.isFinite(sortOrder)) {
      setErrors({ sortOrder: "the order is 0 to 999" });
      return;
    }
    setBusy(true);
    setErrors({});
    setAlert(null);
    setDone(false);
    try {
      const next = await adminFetch<AdminCategory>(`/api/admin/categories/${saved.id}`, { method: "PUT", json: { name: saved.name, imageUrl, sortOrder } });
      setSaved(next);
      setImageUrl(next.imageUrl);
      setSort(String(next.sortOrder));
      setDone(true);
    } catch (err) {
      if (err instanceof ApiError) {
        setErrors(err.errors ?? {});
        setAlert(err.errors ? null : err.detail);
      } else {
        setAlert("couldn't save — check your connection and try again");
      }
    } finally {
      setBusy(false);
    }
  }

  const uploading = progress !== null;
  const id = `cat-${saved.id}`;
  return (
    <li aria-label={saved.name} className="rounded-xl border border-ink/10 bg-white p-3">
      <form onSubmit={save} noValidate className="flex gap-3">
        <div className="relative aspect-[4/5] w-24 shrink-0 overflow-hidden rounded-lg bg-blush">
          {imageUrl && (
            // eslint-disable-next-line @next/next/no-img-element
            <img src={imageUrl} alt="" className="h-full w-full object-cover" />
          )}
          {uploading && (
            <span className="absolute inset-x-0 bottom-0 h-1 bg-ink/10">
              <span className="block h-full bg-pink-deep" style={{ width: `${Math.round(progress * 100)}%` }} />
            </span>
          )}
        </div>
        <div className="min-w-0 flex-1 space-y-2.5">
          <p className="font-medium lowercase">{saved.name} <span className="text-xs font-normal text-muted">/{saved.slug}</span></p>
          <div className="flex flex-wrap gap-2">
            <label className={adminButton("secondary", `cursor-pointer has-[:focus-visible]:outline ${uploading ? "pointer-events-none opacity-50" : ""}`)}>
              {uploading ? `uploading ${Math.round(progress * 100)}%` : imageUrl ? "replace photo" : "upload photo"}
              <input type="file" accept="image/*" onChange={pick} disabled={uploading} className="sr-only" aria-label={`upload a photo for ${saved.name}`} />
            </label>
          </div>
          {errors.imageUrl && <p className="text-xs text-pink-deep">{errors.imageUrl}</p>}
          <div className="flex flex-wrap items-end gap-2">
            <AdminField id={`${id}-sort`} label="order" inputMode="numeric" value={sort} error={errors.sortOrder} className="w-24"
              onChange={(e) => { setSort(e.target.value); setDone(false); }} />
            <button type="submit" disabled={busy || uploading || !dirty} className={adminButton("primary")}>{busy ? "saving…" : "save"}</button>
          </div>
          {done && <Saved />}
          <FormAlert message={alert} />
        </div>
      </form>
    </li>
  );
}

function setProgressIfLive(signal: AbortSignal, set: (n: number) => void) {
  return (n: number) => {
    if (!signal.aborted) set(n);
  };
}
