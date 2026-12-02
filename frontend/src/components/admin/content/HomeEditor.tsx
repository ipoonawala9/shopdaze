"use client";

import { type ChangeEvent, type FormEvent, type ReactNode, useEffect, useRef, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import type { AdminCta, AdminHeroSlide, HomeSettings, MediaKind, VerifiedMedia } from "@/lib/admin/types";
import { MEDIA_ACCEPT, type UploadTicket, UploadAborted, UploadFailed, formatBytes, mediaKindOf, uploadToCloudinary } from "@/lib/admin/uploads";
import { AdminButton, AdminField, FormAlert, Panel, Saved, StaleNotice, adminButton, adminControlBase } from "../AdminUi";
import { HeroPreview, type PreviewMode } from "./HeroPreview";

export const MAX_SLIDES = 6;
const STALE_PREFIX = "the home page changed since you opened it";
const ANNOUNCEMENT_MAX = 120;
const VIDEO_ACCEPT = "video/mp4,video/quicktime,video/webm";

type Slide = AdminHeroSlide & { uid: number };
type Slot = "media" | "mobile" | "poster";
type Upload = { progress: number; error: string | null; busy: boolean };

const blankSlide = (uid: number): Slide => ({
  uid, mediaKind: "IMAGE", mediaUrl: null, mobileMediaUrl: null, posterUrl: null, alt: null, eyebrow: null, headline: null,
  headlineAccent: null, primaryCta: null, secondaryCta: null,
});

const codePoints = (s: string) => [...s].length;
const blank = (s: string | null | undefined) => !s || !s.trim();

/** A button with no text and no link is "no button". */
const ctaOut = (c: AdminCta | null): AdminCta | null => (c && (!blank(c.label) || !blank(c.href)) ? { label: c.label ?? "", href: c.href ?? "" } : null);

/** "heroSlides[2].alt" → 2. */
const slideOfError = (key: string) => {
  const m = /^heroSlides\[(\d+)\]/.exec(key);
  return m ? Number(m[1]) : null;
};

/**
 * The home page's announcement bar and its 1–6 hero banners. Each banner is a photo or a short video (uploaded here, or
 * an address kept as it is) with an optional phone crop, a still for videos, a description, and optional text and
 * buttons. The preview is the storefront's own `Hero`. The API's field messages land on their fields, and the first
 * banner with a problem opens.
 */
export function HomeEditor({ home, onSaved, onReload }: { home: HomeSettings; onSaved: (h: HomeSettings) => void; onReload: () => void }) {
  const adminFetch = useAdminFetch();
  const nextUid = useRef(Math.max(1, home.heroSlides.length));
  const [version, setVersion] = useState(home.updatedAt);
  const [stale, setStale] = useState(false);
  const [enabled, setEnabled] = useState(home.announcement?.enabled ?? false);
  const [text, setText] = useState(home.announcement?.text ?? "");
  const [slides, setSlides] = useState<Slide[]>(() => (home.heroSlides.length ? home.heroSlides.map((s, uid) => ({ ...s, uid })) : [blankSlide(0)]));
  const [selected, setSelected] = useState(0);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [alert, setAlert] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [justSaved, setJustSaved] = useState(false);
  const [uploads, setUploads] = useState<Record<string, Upload>>({});
  const [mode, setMode] = useState<PreviewMode>("desktop");
  const stop = useRef<AbortController | null>(null);

  // Leaving the page stops uploads in flight. Made here rather than at render so a remount gets a fresh controller.
  useEffect(() => {
    const controller = new AbortController();
    stop.current = controller;
    return () => controller.abort();
  }, []);

  const index = Math.min(selected, slides.length - 1);
  const slide = slides[index];
  const uploading = Object.values(uploads).some((u) => u.busy);

  function touch() {
    setJustSaved(false);
  }

  function patch(uid: number, p: Partial<AdminHeroSlide>) {
    touch();
    setSlides((list) => list.map((s) => (s.uid === uid ? { ...s, ...p } : s)));
  }

  function setUpload(key: string, p: Partial<Upload>) {
    if (stop.current?.signal.aborted) return;
    setUploads((all) => ({ ...all, [key]: { ...(all[key] ?? { progress: 0, error: null, busy: false }), ...p } }));
  }

  /** Positions shift when banners move, so messages from the last save no longer point at the right fields. */
  function restructure(next: Slide[], select: number) {
    touch();
    setSlides(next);
    setSelected(select);
    setErrors((e) => Object.fromEntries(Object.entries(e).filter(([k]) => slideOfError(k) === null)));
  }

  function add() {
    if (slides.length >= MAX_SLIDES) return;
    restructure([...slides, blankSlide(nextUid.current++)], slides.length);
  }

  function remove(i: number) {
    if (slides.length <= 1) return;
    restructure(slides.filter((_, n) => n !== i), Math.max(0, i - 1));
  }

  function move(i: number, to: number) {
    if (to < 0 || to >= slides.length) return;
    const next = [...slides];
    const [s] = next.splice(i, 1);
    next.splice(to, 0, s);
    restructure(next, to);
  }

  async function upload(target: Slide, slot: Slot, e: ChangeEvent<HTMLInputElement>) {
    const input = e.currentTarget;
    const file = input.files?.[0];
    input.value = "";
    const signal = stop.current?.signal;
    if (!file || !signal || signal.aborted) return;
    const key = `${target.uid}:${slot}`;
    const kind: MediaKind = slot === "poster" ? "IMAGE" : slot === "mobile" ? target.mediaKind : mediaKindOf(file);
    if (mediaKindOf(file) !== kind) {
      setUpload(key, { error: kind === "VIDEO" ? "this banner is a video — the phone version needs to be a video too" : "pick a photo here", busy: false });
      return;
    }
    setUpload(key, { busy: true, progress: 0, error: null });
    try {
      const ticket = await adminFetch<UploadTicket>("/api/admin/uploads/site-image", { json: { kind }, signal });
      if (signal.aborted) return;
      if (file.size > ticket.maxBytes) {
        setUpload(key, { busy: false, error: `${file.name} is over the ${formatBytes(ticket.maxBytes)} limit for ${kind === "VIDEO" ? "videos" : "photos"}` });
        return;
      }
      const uploaded = await uploadToCloudinary(file, ticket, (progress) => setUpload(key, { progress }), signal);
      const verified = await adminFetch<VerifiedMedia>("/api/admin/uploads/verify", { json: { image: uploaded, folder: "site", kind }, signal });
      if (signal.aborted) return;
      touch();
      // Against the banner as it is now, not as it was when the upload started: its type may have changed meanwhile.
      setSlides((list) => list.map((s) => {
        if (s.uid !== target.uid) return s;
        if (slot === "media") {
          return {
            ...s, mediaKind: kind, mediaUrl: verified.url, posterUrl: kind === "VIDEO" ? verified.posterUrl : null,
            mobileMediaUrl: s.mediaKind === kind ? s.mobileMediaUrl : null,
          };
        }
        if (slot === "mobile") return s.mediaKind === kind ? { ...s, mobileMediaUrl: verified.url } : s;
        return s.mediaKind === "VIDEO" ? { ...s, posterUrl: verified.url } : s;
      }));
      setUpload(key, { busy: false, progress: 1 });
    } catch (err) {
      if (err instanceof UploadAborted || signal.aborted) return;
      const why = err instanceof ApiError ? err.detail : err instanceof UploadFailed ? `couldn't upload ${file.name} — ${err.message}` : `couldn't upload ${file.name} — try again`;
      setUpload(key, { busy: false, error: why });
    }
  }

  async function save(e: FormEvent) {
    e.preventDefault();
    const body = {
      announcement: { enabled, text: text.trim() ? text : null },
      heroSlides: slides.map((s) => ({
        mediaKind: s.mediaKind, mediaUrl: s.mediaUrl, mobileMediaUrl: s.mobileMediaUrl,
        posterUrl: s.mediaKind === "VIDEO" ? s.posterUrl : null, alt: s.alt, eyebrow: s.eyebrow, headline: s.headline,
        headlineAccent: s.headlineAccent, primaryCta: ctaOut(s.primaryCta), secondaryCta: ctaOut(s.secondaryCta),
      })),
      // Exactly as the server sent it: re-serialising through Date would drop the microseconds and every save would 409.
      expectedUpdatedAt: version,
    };
    setBusy(true);
    setErrors({});
    setAlert(null);
    setJustSaved(false);
    try {
      const saved = await adminFetch<HomeSettings>("/api/admin/home", { method: "PUT", json: body });
      setVersion(saved.updatedAt);
      setEnabled(saved.announcement.enabled);
      setText(saved.announcement.text ?? "");
      // Keep each banner's uid (and so its upload state and selection): the server returns them in the order sent.
      setSlides((list) => saved.heroSlides.map((s, i) => ({ ...s, uid: list[i]?.uid ?? nextUid.current++ })));
      setJustSaved(true);
      onSaved(saved);
    } catch (err) {
      if (err instanceof ApiError && err.status === 409 && err.detail.startsWith(STALE_PREFIX)) {
        setStale(true);
      } else if (err instanceof ApiError) {
        const fieldErrors = err.errors ?? {};
        setErrors(fieldErrors);
        setAlert(err.detail);
        const first = Object.keys(fieldErrors).map(slideOfError).filter((n): n is number => n !== null).sort((a, b) => a - b)[0];
        if (first !== undefined) setSelected(first);
      } else {
        setAlert("couldn't save — check your connection and try again");
      }
    } finally {
      setBusy(false);
    }
  }

  const err = (field: string) => errors[`heroSlides[${index}].${field}`];
  const slideHasError = (i: number) => Object.keys(errors).some((k) => slideOfError(k) === i);
  const textCount = codePoints(text);

  return (
    <form onSubmit={save} noValidate>
      <fieldset disabled={busy} className="m-0 min-w-0 space-y-4 border-0 p-0">
      <Panel title="announcement" id="he-announcement">
        <div className="space-y-3">
          <label className="inline-flex min-h-10 items-center gap-2.5 text-sm lowercase">
            <input type="checkbox" checked={enabled} onChange={(e) => { setEnabled(e.target.checked); touch(); }} className="h-4 w-4 accent-pink-deep" />
            show the strip above the header
          </label>
          <AdminField id="he-announcement-text" label="announcement text" value={text} maxLength={ANNOUNCEMENT_MAX}
            error={errors["announcement.text"]} onChange={(e) => { setText(e.target.value); touch(); }}
            hint={<span className="tabular-nums">{textCount}/{ANNOUNCEMENT_MAX} characters{enabled ? "" : " — hidden on the shop while the strip is off"}</span>} />
        </div>
      </Panel>

      <Panel title="hero banners" id="he-banners"
        aside={<span className="text-xs text-muted">{slides.length >= MAX_SLIDES ? `${MAX_SLIDES} of ${MAX_SLIDES} banners — the most the home page shows` : `${slides.length} of ${MAX_SLIDES} banners`}</span>}>
        {errors.heroSlides && <p className="mb-3 text-xs text-pink-deep">{errors.heroSlides}</p>}
        <div className="flex flex-wrap items-center gap-2">
          <div role="tablist" aria-label="banners" className="-mx-1 flex max-w-full gap-1.5 overflow-x-auto px-1 pb-1">
            {slides.map((s, i) => {
              const on = i === index;
              const bad = slideHasError(i);
              const thumb = s.mediaKind === "VIDEO" ? s.posterUrl : s.mediaUrl;
              return (
                <button key={s.uid} type="button" role="tab" aria-selected={on} aria-controls="he-slide-panel" id={`he-tab-${s.uid}`}
                  onClick={() => setSelected(i)}
                  className={`relative flex min-h-12 shrink-0 items-center gap-2 rounded-lg border py-1 pl-1 pr-3 text-sm lowercase transition-colors ${
                    on ? "border-ink bg-white" : "border-ink/10 bg-white/50 text-ink/70 hover:border-ink/40"}`}>
                  <span className="relative block h-10 w-10 overflow-hidden rounded-md bg-blush">
                    {/* eslint-disable-next-line @next/next/no-img-element */}
                    {thumb && <img src={thumb} alt="" className="h-full w-full object-cover" />}
                  </span>
                  banner {i + 1}
                  {bad && <><span aria-hidden="true" className="absolute right-1.5 top-1.5 h-1.5 w-1.5 rounded-full bg-pink-deep" /><span className="sr-only"> (needs fixing)</span></>}
                </button>
              );
            })}
          </div>
          <AdminButton variant="secondary" onClick={add} disabled={slides.length >= MAX_SLIDES}>add a banner</AdminButton>
        </div>

        <div id="he-slide-panel" role="tabpanel" aria-labelledby={`he-tab-${slide.uid}`} className="mt-5 grid grid-cols-1 gap-6 lg:grid-cols-[minmax(0,1fr)_minmax(0,1.1fr)]">
          <div className="min-w-0 space-y-5">
            <MediaSlot label="photo or video" id={`he-media-${slide.uid}`} hint="landscape, at least 1600 px wide. videos: short, no sound — they play muted."
              url={slide.mediaUrl} kind={slide.mediaKind} accept={MEDIA_ACCEPT} upload={uploads[`${slide.uid}:media`]}
              error={err("mediaUrl") ?? err("mediaKind")} onPick={(e) => upload(slide, "media", e)}
              onUrl={(v) => patch(slide.uid, { mediaUrl: v })}
              kindControl={
                <select aria-label="banner type" value={slide.mediaKind}
                  onChange={(e) => patch(slide.uid, { mediaKind: e.target.value as MediaKind, mediaUrl: null, mobileMediaUrl: null, posterUrl: null })}
                  className={`${adminControlBase} w-28 shrink-0`}>
                  <option value="IMAGE">photo</option>
                  <option value="VIDEO">video</option>
                </select>
              } />
            <MediaSlot label="phone version" id={`he-mobile-${slide.uid}`} optional
              hint={`a portrait crop for screens under 640 px — must be a ${slide.mediaKind === "VIDEO" ? "video" : "photo"} like the main one`}
              url={slide.mobileMediaUrl} kind={slide.mediaKind} accept={slide.mediaKind === "VIDEO" ? VIDEO_ACCEPT : "image/*"}
              upload={uploads[`${slide.uid}:mobile`]} error={err("mobileMediaUrl")} onPick={(e) => upload(slide, "mobile", e)}
              onUrl={(v) => patch(slide.uid, { mobileMediaUrl: v })} />
            {slide.mediaKind === "VIDEO" && (
              <MediaSlot label="still frame" id={`he-poster-${slide.uid}`} hint="shown while the video loads, and instead of it for visitors who turn motion off"
                url={slide.posterUrl} kind="IMAGE" accept="image/*" upload={uploads[`${slide.uid}:poster`]} error={err("posterUrl")}
                onPick={(e) => upload(slide, "poster", e)} onUrl={(v) => patch(slide.uid, { posterUrl: v })} />
            )}

            <AdminField id={`he-alt-${slide.uid}`} label="description" maxLength={200} value={slide.alt ?? ""} error={err("alt")}
              onChange={(e) => patch(slide.uid, { alt: e.target.value })} hint="what's in the picture, for screen readers — e.g. three friends in gingham on a beach" />

            <fieldset className="grid gap-4 sm:grid-cols-2">
              <legend className="mb-3 text-xs font-semibold uppercase tracking-[0.16em] text-ink/50">words — all optional</legend>
              <AdminField id={`he-eyebrow-${slide.uid}`} label="small line" maxLength={60} value={slide.eyebrow ?? ""} error={err("eyebrow")}
                onChange={(e) => patch(slide.uid, { eyebrow: e.target.value })} hint="above the headline, e.g. the summer drop" className="sm:col-span-2" />
              <AdminField id={`he-headline-${slide.uid}`} label="headline" maxLength={60} value={slide.headline ?? ""} error={err("headline")}
                onChange={(e) => patch(slide.uid, { headline: e.target.value })} />
              <AdminField id={`he-accent-${slide.uid}`} label="pink word" maxLength={20} value={slide.headlineAccent ?? ""} error={err("headlineAccent")}
                onChange={(e) => patch(slide.uid, { headlineAccent: e.target.value })} hint="ends the headline, in pink" />
              <CtaFields which="first" id={`he-cta1-${slide.uid}`} value={slide.primaryCta} error={(f) => err(`primaryCta.${f}`)}
                onChange={(c) => patch(slide.uid, { primaryCta: c })} />
              <CtaFields which="second" id={`he-cta2-${slide.uid}`} value={slide.secondaryCta} error={(f) => err(`secondaryCta.${f}`)}
                onChange={(c) => patch(slide.uid, { secondaryCta: c })} />
            </fieldset>

            <div className="flex flex-wrap gap-2 border-t border-ink/10 pt-4">
              <AdminButton variant="secondary" onClick={() => move(index, index - 1)} disabled={index === 0}>show earlier</AdminButton>
              <AdminButton variant="secondary" onClick={() => move(index, index + 1)} disabled={index === slides.length - 1}>show later</AdminButton>
              <AdminButton variant="quiet" onClick={() => remove(index)} disabled={slides.length <= 1} className="ml-auto hover:text-pink-deep">
                remove banner {index + 1}
              </AdminButton>
            </div>
          </div>

          <div className="min-w-0 lg:sticky lg:top-6 lg:self-start">
            <div className="mb-2 flex items-center justify-between gap-3">
              <p className="text-xs font-semibold uppercase tracking-[0.16em] text-ink/50">preview</p>
              <div role="group" aria-label="preview size" className="inline-flex rounded-lg border border-ink/15 bg-white p-0.5">
                {(["desktop", "phone"] as const).map((m) => (
                  <button key={m} type="button" aria-pressed={mode === m} onClick={() => setMode(m)}
                    className={`min-h-9 rounded-md px-3 text-xs lowercase transition-colors ${mode === m ? "bg-ink text-cream" : "text-ink/70 hover:text-ink"}`}>
                    {m}
                  </button>
                ))}
              </div>
            </div>
            <HeroPreview key={`${slide.uid}-${mode}`} slide={slide} mode={mode} />
            <p className="mt-2 text-xs text-muted">
              {mode === "phone" && !slide.mobileMediaUrl ? "no phone version yet — phones get the main one, cropped to fit." : "the shop's own banner, scaled down. buttons don't work here."}
            </p>
          </div>
        </div>
      </Panel>

      <div className="sticky bottom-0 z-10 -mx-4 border-t border-ink/10 bg-cream/95 px-4 py-3 backdrop-blur sm:mx-0 sm:rounded-xl sm:border sm:px-4">
        {stale ? <StaleNotice what={STALE_PREFIX} onReload={onReload} /> : (
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="min-w-0 flex-1">
            {alert ? <FormAlert message={alert} /> : justSaved ? <Saved>saved — the shop updates in a moment</Saved>
              : uploading ? <span className="text-xs lowercase text-muted">waiting for uploads to finish…</span> : null}
          </div>
          <button type="submit" disabled={busy || uploading} className={adminButton("primary", "ml-auto")}>{busy ? "saving…" : "save home page"}</button>
        </div>
        )}
      </div>
      </fieldset>
    </form>
  );
}

function CtaFields({ which, id, value, error, onChange }: {
  which: "first" | "second"; id: string; value: AdminCta | null; error: (field: "label" | "href") => string | undefined; onChange: (c: AdminCta) => void;
}) {
  const label = value?.label ?? "";
  const href = value?.href ?? "";
  return (
    <div className="grid gap-3 rounded-lg border border-ink/10 bg-white/60 p-3">
      <AdminField id={`${id}-label`} label={`${which} button text`} maxLength={24} value={label} error={error("label")}
        onChange={(e) => onChange({ label: e.target.value, href })} hint={which === "first" ? "e.g. shop the drop" : undefined} />
      <AdminField id={`${id}-href`} label={`${which} button link`} maxLength={200} value={href} error={error("href")} placeholder="/shop"
        onChange={(e) => onChange({ label, href: e.target.value })} hint="a page on this shop, starting with /" />
    </div>
  );
}

/** One picture or video: a thumbnail, an upload button with progress, and the stored address (kept unless replaced). */
function MediaSlot({ label, id, hint, url, kind, accept, upload, error, onPick, onUrl, optional = false, kindControl }: {
  label: string; id: string; hint: string; url: string | null; kind: MediaKind; accept: string; upload?: Upload; error?: string;
  onPick: (e: ChangeEvent<HTMLInputElement>) => void; onUrl: (v: string | null) => void; optional?: boolean; kindControl?: ReactNode;
}) {
  const busy = upload?.busy ?? false;
  const shownError = upload?.error ?? error;
  const describedBy = shownError ? `${id}-error` : `${id}-hint`;
  return (
    <div>
      <div className="mb-1.5 flex items-baseline justify-between gap-3">
        <label htmlFor={`${id}-url`} className="text-sm lowercase text-ink/80">{label}{optional && <span className="text-muted"> (optional)</span>}</label>
      </div>
      <div className="flex gap-3">
        <div className="relative h-16 w-24 shrink-0 overflow-hidden rounded-lg border border-ink/10 bg-blush/60">
          {url && kind === "IMAGE" && (
            // eslint-disable-next-line @next/next/no-img-element
            <img src={url} alt="" className="h-full w-full object-cover" />
          )}
          {url && kind === "VIDEO" && <video src={url} muted playsInline preload="metadata" className="h-full w-full object-cover" />}
          {busy && (
            <span className="absolute inset-x-0 bottom-0 h-1 bg-ink/10">
              <span className="block h-full bg-pink-deep transition-[width]" style={{ width: `${Math.round((upload?.progress ?? 0) * 100)}%` }} />
            </span>
          )}
        </div>
        <div className="min-w-0 flex-1 space-y-2">
          <div className="flex flex-wrap gap-2">
            <label className={adminButton("secondary", `cursor-pointer has-[:focus-visible]:outline ${busy ? "pointer-events-none opacity-50" : ""}`)}>
              {busy ? `uploading ${Math.round((upload?.progress ?? 0) * 100)}%` : url ? "replace" : "upload"}
              <input type="file" accept={accept} onChange={onPick} disabled={busy} className="sr-only" aria-label={`upload ${label}`} />
            </label>
            {optional && url && <AdminButton variant="quiet" onClick={() => onUrl(null)} disabled={busy}>remove</AdminButton>}
            {kindControl}
          </div>
          <input id={`${id}-url`} type="text" value={url ?? ""} spellCheck={false} placeholder={optional ? "none" : kind === "VIDEO" ? "upload a video" : "/lifestyle/hero-1.webp"}
            aria-invalid={shownError ? true : undefined} aria-describedby={describedBy}
            onChange={(e) => onUrl(e.target.value.trim() ? e.target.value : null)}
            className={`${adminControlBase} w-full font-mono text-xs text-ink/70`} />
        </div>
      </div>
      {shownError ? <p id={`${id}-error`} className="mt-1.5 text-xs text-pink-deep">{shownError}</p>
        : <p id={`${id}-hint`} className="mt-1.5 text-xs text-muted">{hint}</p>}
    </div>
  );
}
