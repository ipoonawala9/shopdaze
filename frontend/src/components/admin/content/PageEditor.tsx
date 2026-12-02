"use client";

import { type FormEvent, useState } from "react";
import { Markdown } from "@/components/content/Markdown";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import type { SitePage } from "@/lib/admin/types";
import { AdminButton, AdminField, FormAlert, Saved, adminButton, adminControl } from "../AdminUi";

const STALE_PREFIX = "this page changed since you opened it";
const BODY_MAX = 50_000;

/** Where each page shows on the shop. */
export function shopPathFor(key: string): string | null {
  if (key === "about") return "/about";
  if (["privacy", "returns-exchanges", "shipping", "terms"].includes(key)) return `/policies/${key}`;
  return null;
}

/**
 * A policy or about page: Markdown on the left, the shop's own rendering on the right (stacked on a phone). Saves send
 * the `updatedAt` the server gave, verbatim, so a save over someone else's newer edit is refused, not lost.
 */
export function PageEditor({ page, onSaved, onReload }: { page: SitePage; onSaved: (p: SitePage) => void; onReload: () => void }) {
  const adminFetch = useAdminFetch();
  const [current, setCurrent] = useState(page);
  const [title, setTitle] = useState(page.title);
  const [body, setBody] = useState(page.bodyMarkdown);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [alert, setAlert] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const [busy, setBusy] = useState(false);
  const [justSaved, setJustSaved] = useState(false);
  const dirty = title !== current.title || body !== current.bodyMarkdown;

  async function save(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setErrors({});
    setAlert(null);
    setJustSaved(false);
    try {
      const saved = await adminFetch<SitePage>(`/api/admin/content/${encodeURIComponent(current.key)}`, {
        method: "PUT",
        // Exactly as the server sent it: re-serialising through Date would drop the microseconds and every save would 409.
        json: { title, bodyMarkdown: body, expectedUpdatedAt: current.updatedAt },
      });
      setCurrent(saved);
      setTitle(saved.title);
      setBody(saved.bodyMarkdown);
      setJustSaved(true);
      onSaved(saved);
    } catch (err) {
      if (err instanceof ApiError && err.status === 409 && err.detail.startsWith(STALE_PREFIX)) {
        setStale(true);
      } else if (err instanceof ApiError) {
        setErrors(err.errors ?? {});
        setAlert(err.detail);
      } else {
        setAlert("couldn't save — check your connection and try again");
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={save} noValidate className="space-y-4">
      <AdminField id="pg-title" label="title" required maxLength={80} readOnly={busy} value={title} error={errors.title}
        onChange={(e) => { setTitle(e.target.value); setJustSaved(false); }} className="max-w-xl" />

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <div className="flex min-w-0 flex-col">
          <div className="mb-1.5 flex items-baseline justify-between gap-3">
            <label htmlFor="pg-body" className="shrink-0 text-sm lowercase text-ink/80">page text</label>
            <span className="text-xs text-muted">markdown: ## heading, **bold**, - list, [link](/shop)</span>
          </div>
          <textarea id="pg-body" value={body} maxLength={BODY_MAX} spellCheck readOnly={busy}
            aria-invalid={errors.bodyMarkdown ? true : undefined} aria-describedby={errors.bodyMarkdown ? "pg-body-error" : undefined}
            onChange={(e) => { setBody(e.target.value); setJustSaved(false); }}
            className={`${adminControl} min-h-[22rem] flex-1 resize-y font-mono text-[13px] leading-relaxed lg:min-h-[36rem]`} />
          {errors.bodyMarkdown && <p id="pg-body-error" className="mt-1.5 text-xs text-pink-deep">{errors.bodyMarkdown}</p>}
        </div>

        <section aria-label="preview" className="min-w-0 rounded-xl border border-ink/10 bg-cream">
          <p className="border-b border-ink/10 px-4 py-2 text-xs font-semibold uppercase tracking-[0.16em] text-ink/50">as it shows on the shop</p>
          <div className="max-h-[40rem] overflow-y-auto px-5 pb-8 pt-6 sm:px-8">
            <p className="font-display text-4xl font-semibold lowercase leading-tight">{title}</p>
            <Markdown>{body}</Markdown>
          </div>
        </section>
      </div>

      <div className="sticky bottom-0 z-10 -mx-4 border-t border-ink/10 bg-cream/95 px-4 py-3 backdrop-blur sm:mx-0 sm:rounded-xl sm:border sm:px-4">
        {stale ? (
          <div role="alert" className="flex flex-wrap items-center justify-between gap-3 text-sm text-pink-deep">
            <span>{STALE_PREFIX}. reloading shows the latest and drops your edits here.</span>
            <AdminButton variant="secondary" onClick={onReload}>reload</AdminButton>
          </div>
        ) : (
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="min-w-0 flex-1">
              {alert ? <FormAlert message={alert} /> : justSaved ? <Saved>saved — the shop updates in a moment</Saved>
                : dirty ? <span className="text-xs lowercase text-muted">unsaved changes</span> : null}
            </div>
            <button type="submit" disabled={busy} className={adminButton("primary", "ml-auto")}>{busy ? "saving…" : "save page"}</button>
          </div>
        )}
      </div>
    </form>
  );
}
