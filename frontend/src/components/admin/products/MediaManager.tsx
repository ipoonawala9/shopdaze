"use client";

import { type ChangeEvent, type DragEvent, useEffect, useRef, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import type { ImageView, MediaKind } from "@/lib/admin/types";
import {
  MEDIA_ACCEPT, PARALLEL_UPLOADS, type UploadTicket, type UploadedImage, UploadAborted, UploadFailed, createTaskQueue, formatBytes,
  mediaKindOf, uploadToCloudinary,
} from "@/lib/admin/uploads";
import { ConfirmDialog } from "../AdminDialog";
import { AdminButton, adminButton, adminControl } from "../AdminUi";

type Pending = {
  key: number; name: string; kind: MediaKind; status: "waiting" | "uploading" | "ready" | "saving" | "failed";
  progress: number; error: string | null; alt: string; uploaded: UploadedImage | null; preview: string | null;
};

function objectUrl(file: File): string | null {
  try {
    return URL.createObjectURL(file);
  } catch {
    return null;
  }
}

function PlayMark({ small = false }: { small?: boolean }) {
  return (
    <span className={`pointer-events-none absolute inset-0 flex items-center justify-center ${small ? "" : "bg-ink/15"}`} aria-hidden="true">
      <span className={`flex items-center justify-center rounded-full bg-cream/90 shadow ${small ? "h-6 w-6" : "h-8 w-8"}`}>
        <svg viewBox="0 0 12 12" className="ml-0.5 h-3 w-3 fill-ink"><path d="M3 1.5v9l7.5-4.5z" /></svg>
      </span>
    </span>
  );
}

/**
 * A product's photos and videos. New files upload straight to Cloudinary (three at a time, each with its own ticket,
 * progress and error), then each is added with its description. Saved media reorder by dragging or with move up/down,
 * and the order saves straight away. Storefront cards use the first photo.
 */
export function MediaManager({ productId, productName, initialMedia }: { productId: string; productName: string; initialMedia: ImageView[] }) {
  const adminFetch = useAdminFetch();
  const [media, setMedia] = useState<ImageView[]>(() => [...initialMedia].sort((a, b) => a.sortOrder - b.sortOrder));
  const [pending, setPending] = useState<Pending[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [busyOrder, setBusyOrder] = useState(false);
  const [dragId, setDragId] = useState<string | null>(null);
  const [overId, setOverId] = useState<string | null>(null);
  const [removing, setRemoving] = useState<ImageView | null>(null);
  const queue = useRef<ReturnType<typeof createTaskQueue> | null>(null);
  const stop = useRef<AbortController | null>(null);
  const previews = useRef(new Set<string>());
  const nextKey = useRef(0);
  const base = `/api/admin/products/${productId}/images`;

  // Leaving the page (or a remount after "reload") stops uploads in flight, starts no waiting ones, and frees previews.
  // Made here rather than at render so a remount (Strict Mode's included) gets a fresh controller and queue.
  useEffect(() => {
    const controller = new AbortController();
    const tasks = createTaskQueue(PARALLEL_UPLOADS);
    const urls = previews.current;
    stop.current = controller;
    queue.current = tasks;
    return () => {
      controller.abort();
      tasks.cancel();
      urls.forEach((u) => URL.revokeObjectURL?.(u));
      urls.clear();
    };
  }, []);

  const update = (key: number, patch: Partial<Pending>) => {
    if (stop.current?.signal.aborted) return;
    setPending((list) => list.map((p) => (p.key === key ? { ...p, ...patch } : p)));
  };
  const drop = (key: number) => setPending((list) => {
    const gone = list.find((p) => p.key === key);
    if (gone?.preview) {
      URL.revokeObjectURL?.(gone.preview);
      previews.current.delete(gone.preview);
    }
    return list.filter((p) => p.key !== key);
  });

  function onPick(e: ChangeEvent<HTMLInputElement>) {
    const input = e.currentTarget;
    const files = Array.from(input.files ?? []);
    input.value = "";
    const tasks = queue.current;
    const signal = stop.current?.signal;
    if (files.length === 0 || !tasks || !signal || signal.aborted) return;
    const counts: Record<MediaKind, number> = {
      IMAGE: media.filter((m) => m.kind !== "VIDEO").length + pending.filter((p) => p.kind === "IMAGE").length,
      VIDEO: media.filter((m) => m.kind === "VIDEO").length + pending.filter((p) => p.kind === "VIDEO").length,
    };
    const added: Pending[] = files.map((file) => {
      const kind = mediaKindOf(file);
      counts[kind] += 1;
      return {
        key: nextKey.current++, name: file.name, kind, status: "waiting", progress: 0, error: null,
        alt: `${productName} — ${kind === "VIDEO" ? "video" : "photo"} ${counts[kind]}`, uploaded: null,
        preview: kind === "IMAGE" ? objectUrl(file) : null,
      };
    });
    added.forEach((p) => p.preview && previews.current.add(p.preview));
    setPending((list) => [...list, ...added]);
    added.forEach((p, i) => tasks.add(() => upload(p, files[i], signal)));
  }

  async function upload(p: Pending, file: File, signal: AbortSignal) {
    if (signal.aborted) return;
    update(p.key, { status: "uploading" });
    let ticket: UploadTicket;
    try {
      ticket = await adminFetch<UploadTicket>("/api/admin/uploads/product-media", { json: { kind: p.kind }, signal });
    } catch (err) {
      if (signal.aborted) return;
      update(p.key, { status: "failed", error: err instanceof ApiError ? err.detail : `couldn't start uploading ${p.name}` });
      return;
    }
    if (signal.aborted) return;
    if (file.size > ticket.maxBytes) {
      update(p.key, { status: "failed", error: `${p.name} is over the ${formatBytes(ticket.maxBytes)} limit for ${p.kind === "VIDEO" ? "videos" : "photos"}` });
      return;
    }
    try {
      const uploaded = await uploadToCloudinary(file, ticket, (fraction) => update(p.key, { progress: fraction }), signal);
      update(p.key, { status: "ready", uploaded, progress: 1 });
    } catch (err) {
      if (err instanceof UploadAborted || signal.aborted) return;
      update(p.key, { status: "failed", error: `couldn't upload ${p.name} — ${err instanceof UploadFailed ? err.message : "try again"}` });
    }
  }

  async function add(p: Pending) {
    if (!p.uploaded || !p.alt.trim()) return;
    update(p.key, { status: "saving", error: null });
    try {
      const list = await adminFetch<ImageView[]>(base, { json: { image: p.uploaded, alt: p.alt.trim(), kind: p.kind } });
      setMedia(list);
      drop(p.key);
    } catch (err) {
      update(p.key, { status: "ready", error: err instanceof ApiError ? err.detail : "couldn't add it — try again" });
    }
  }

  async function saveOrder(next: ImageView[]) {
    const before = media;
    setMedia(next);
    setBusyOrder(true);
    setError(null);
    try {
      setMedia(await adminFetch<ImageView[]>(`${base}/order`, { method: "PUT", json: { imageIds: next.map((m) => m.id) } }));
    } catch (err) {
      setMedia(before);
      setError(err instanceof ApiError ? err.detail : "couldn't save the new order — try again");
    } finally {
      setBusyOrder(false);
    }
  }

  function move(index: number, to: number) {
    if (to < 0 || to >= media.length || to === index) return;
    const next = [...media];
    const [item] = next.splice(index, 1);
    next.splice(to, 0, item);
    void saveOrder(next);
  }

  function onDrop(e: DragEvent, targetId: string) {
    e.preventDefault();
    const from = media.findIndex((m) => m.id === dragId);
    const to = media.findIndex((m) => m.id === targetId);
    setDragId(null);
    setOverId(null);
    if (from >= 0 && to >= 0) move(from, to);
  }

  const ready = pending.filter((p) => p.status === "ready" && p.alt.trim());
  const firstPhoto = media.find((m) => m.kind !== "VIDEO")?.id;

  return (
    <div>
      <div className="flex flex-wrap items-center gap-3">
        <label htmlFor={`media-${productId}`} className={adminButton("secondary", "cursor-pointer has-[:focus-visible]:outline")}>
          + add photos or videos
        </label>
        <input id={`media-${productId}`} type="file" multiple accept={MEDIA_ACCEPT} onChange={onPick} className="sr-only"
          aria-label="add photos or videos" />
        {ready.length > 1 && (
          <AdminButton onClick={() => ready.forEach((p) => void add(p))}>add all {ready.length}</AdminButton>
        )}
        <p className="text-xs text-muted">up to 12 in all, 3 of them videos. the first photo is the cover.</p>
      </div>

      {pending.length > 0 && (
        <ul aria-label="uploads" className="mt-4 grid gap-2">
          {pending.map((p) => <PendingRow key={p.key} item={p} onAlt={(alt) => update(p.key, { alt })} onAdd={() => add(p)} onDiscard={() => drop(p.key)} />)}
        </ul>
      )}

      {error && <p role="alert" className="mt-3 text-sm text-pink-deep">{error}</p>}

      {media.length === 0 ? (
        <p className="mt-4 rounded-xl border border-dashed border-ink/15 px-4 py-8 text-center text-sm text-muted">
          no photos yet — a product needs at least one photo before it can go live
        </p>
      ) : (
        <ol aria-label="photos and videos" className="mt-4 divide-y divide-ink/10 rounded-xl border border-ink/10 bg-white">
          {media.map((m, i) => (
            <li key={m.id} aria-label={m.alt} draggable={!busyOrder}
              onDragStart={(e) => { setDragId(m.id); e.dataTransfer.effectAllowed = "move"; }}
              onDragEnd={() => { setDragId(null); setOverId(null); }}
              onDragOver={(e) => { e.preventDefault(); setOverId(m.id); }}
              onDragLeave={() => setOverId((o) => (o === m.id ? null : o))}
              onDrop={(e) => onDrop(e, m.id)}
              className={`flex flex-wrap items-center gap-3 p-3 transition-colors sm:flex-nowrap ${dragId === m.id ? "opacity-40" : ""} ${
                overId === m.id && dragId !== m.id ? "bg-blush/50 shadow-[inset_0_2px_0_var(--color-pink-deep)]" : ""}`}>
              <span aria-hidden="true" title="drag to reorder" className="hidden cursor-grab select-none text-ink/30 sm:block">⠿</span>
              <span className="w-5 text-center text-xs tabular-nums text-muted">{i + 1}</span>
              <div className="relative h-16 w-16 shrink-0 overflow-hidden rounded-lg bg-ink/5">
                {/* eslint-disable-next-line @next/next/no-img-element */}
                <img src={m.kind === "VIDEO" ? (m.posterUrl ?? "") : m.url} alt="" className="h-full w-full object-cover" />
                {m.kind === "VIDEO" && <PlayMark small />}
              </div>
              <div className="min-w-0 flex-1 basis-48">
                <div className="mb-1 flex gap-1.5">
                  {m.kind === "VIDEO" && <span className="rounded bg-ink px-1.5 text-[10px] font-medium uppercase tracking-wider text-cream">video</span>}
                  {m.id === firstPhoto && <span className="rounded bg-pink-deep px-1.5 text-[10px] font-medium uppercase tracking-wider text-cream">cover</span>}
                </div>
                <AltEditor key={m.alt} media={m} index={i} onSaved={setMedia} base={base} />
              </div>
              <div className="flex items-center gap-1">
                <button type="button" aria-label={`move ${m.alt} up`} disabled={i === 0 || busyOrder} onClick={() => move(i, i - 1)}
                  className="flex h-10 w-10 items-center justify-center rounded-lg text-ink/70 hover:bg-ink/5 disabled:opacity-25">↑</button>
                <button type="button" aria-label={`move ${m.alt} down`} disabled={i === media.length - 1 || busyOrder} onClick={() => move(i, i + 1)}
                  className="flex h-10 w-10 items-center justify-center rounded-lg text-ink/70 hover:bg-ink/5 disabled:opacity-25">↓</button>
                <button type="button" aria-label={`remove ${m.alt}`} onClick={() => setRemoving(m)}
                  className="rounded-lg px-2 py-2 text-xs lowercase text-ink/60 hover:bg-ink/5 hover:text-pink-deep">remove</button>
              </div>
            </li>
          ))}
        </ol>
      )}

      {removing && (
        <ConfirmDialog title={removing.kind === "VIDEO" ? "remove this video?" : "remove this photo?"}
          description={<>“{removing.alt}” comes off the product straight away.</>} confirmLabel="remove" danger
          onClose={() => setRemoving(null)}
          onConfirm={async () => setMedia(await adminFetch<ImageView[]>(`${base}/${removing.id}`, { method: "DELETE" }))} />
      )}
    </div>
  );
}

function PendingRow({ item: p, onAlt, onAdd, onDiscard }: { item: Pending; onAlt: (alt: string) => void; onAdd: () => void; onDiscard: () => void }) {
  const inFlight = p.status === "waiting" || p.status === "uploading";
  return (
    <li aria-label={p.name} className={`flex flex-wrap items-center gap-3 rounded-xl border p-3 sm:flex-nowrap ${
      p.status === "failed" ? "border-pink-deep/30 bg-blush/40" : "border-ink/10 bg-white/70"}`}>
      <div className="relative h-14 w-14 shrink-0 overflow-hidden rounded-lg bg-ink/10">
        {/* eslint-disable-next-line @next/next/no-img-element */}
        {p.preview && <img src={p.preview} alt="" className="h-full w-full object-cover" />}
        {p.kind === "VIDEO" && <PlayMark small />}
      </div>
      <div className="min-w-0 flex-1 basis-48">
        {inFlight && (
          <>
            <p className="truncate text-xs text-muted">{p.status === "waiting" ? "waiting…" : `uploading ${p.name}`}</p>
            <div role="progressbar" aria-label={`uploading ${p.name}`} aria-valuemin={0} aria-valuemax={100} aria-valuenow={Math.round(p.progress * 100)}
              className="mt-1.5 h-1.5 overflow-hidden rounded-full bg-ink/10">
              <div className="h-full rounded-full bg-pink-deep transition-[width] duration-200" style={{ width: `${Math.round(p.progress * 100)}%` }} />
            </div>
          </>
        )}
        {p.status === "failed" && <p className="text-sm text-pink-deep">{p.error}</p>}
        {(p.status === "ready" || p.status === "saving") && (
          <>
            <label htmlFor={`alt-${p.key}`} className="sr-only">description for {p.name}</label>
            <input id={`alt-${p.key}`} value={p.alt} maxLength={200} onChange={(e) => onAlt(e.target.value)} placeholder="describe it for screen readers"
              aria-invalid={!p.alt.trim() ? true : undefined} className={adminControl} />
            {p.error && <p role="alert" className="mt-1 text-xs text-pink-deep">{p.error}</p>}
          </>
        )}
      </div>
      <div className="flex items-center gap-1">
        {(p.status === "ready" || p.status === "saving") && (
          <button type="button" aria-label={`add ${p.name}`} disabled={p.status === "saving" || !p.alt.trim()} onClick={onAdd}
            className={adminButton("primary")}>{p.status === "saving" ? "adding…" : "add"}</button>
        )}
        {!inFlight && p.status !== "saving" && (
          <button type="button" aria-label={`discard ${p.name}`} onClick={onDiscard}
            className="rounded-lg px-2 py-2 text-xs lowercase text-ink/60 hover:bg-ink/5">{p.status === "failed" ? "dismiss" : "discard"}</button>
        )}
      </div>
    </li>
  );
}

/** The description of a saved photo or video, edited in place; a save button appears once it differs. */
function AltEditor({ media, index, base, onSaved }: { media: ImageView; index: number; base: string; onSaved: (list: ImageView[]) => void }) {
  const adminFetch = useAdminFetch();
  const [alt, setAlt] = useState(media.alt);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const changed = alt.trim() !== media.alt;

  async function save() {
    setBusy(true);
    setError(null);
    try {
      onSaved(await adminFetch<ImageView[]>(`${base}/${media.id}`, { method: "PATCH", json: { alt: alt.trim() } }));
    } catch (err) {
      setError(err instanceof ApiError ? err.detail : "couldn't save — try again");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div>
      <div className="flex gap-2">
        <label htmlFor={`alt-${media.id}`} className="sr-only">description, item {index + 1}</label>
        <input id={`alt-${media.id}`} value={alt} maxLength={200} onChange={(e) => setAlt(e.target.value)}
          onKeyDown={(e) => { if (e.key === "Enter" && changed && alt.trim()) { e.preventDefault(); void save(); } }}
          aria-invalid={!alt.trim() ? true : undefined} className={`${adminControl} py-2`} />
        {changed && (
          <button type="button" disabled={busy || !alt.trim()} onClick={save} className={adminButton("secondary", "min-h-9 py-1.5")}>
            {busy ? "saving…" : "save"}
          </button>
        )}
      </div>
      {error && <p role="alert" className="mt-1 text-xs text-pink-deep">{error}</p>}
    </div>
  );
}
