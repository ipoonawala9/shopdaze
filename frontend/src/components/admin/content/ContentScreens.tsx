"use client";

import { useCallback, useEffect, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import { formatWhen } from "@/lib/admin/format";
import type { AdminCategory, ContentRow, HomeSettings, SitePage } from "@/lib/admin/types";
import { AdminLink } from "../AdminLink";
import { PageTitle, Panel } from "../AdminUi";
import { ListState } from "../ListControls";
import { CategoryImages } from "./CategoryImages";
import { HomeEditor } from "./HomeEditor";
import { PageEditor, shopPathFor } from "./PageEditor";

/** The content hub: the home page, the editable pages and the four category tiles. */
export function ContentScreen() {
  const adminFetch = useAdminFetch();
  const [pages, setPages] = useState<ContentRow[] | null>(null);
  const [categories, setCategories] = useState<AdminCategory[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let live = true;
    Promise.all([adminFetch<ContentRow[]>("/api/admin/content"), adminFetch<AdminCategory[]>("/api/admin/categories")])
      .then(([p, c]) => { if (live) { setPages(p); setCategories(c); setError(null); } })
      .catch((e) => live && setError(e instanceof ApiError ? e.detail : "couldn't load the content"));
    return () => { live = false; };
  }, [adminFetch, attempt]);

  const retry = useCallback(() => { setError(null); setAttempt((n) => n + 1); }, []);

  return (
    <div className="space-y-6">
      <PageTitle meta="what the shop says and shows. changes go live in a moment.">content</PageTitle>
      <ListState loading={(!pages || !categories) && !error} error={error} onRetry={retry} />
      {pages && categories && (
        <>
          <AdminLink href="/content/home"
            className="group flex items-center justify-between gap-4 rounded-xl border border-ink/10 bg-white/70 p-4 transition-colors hover:border-ink/40 sm:p-5">
            <span>
              <span className="block font-medium lowercase">home page</span>
              <span className="mt-0.5 block text-sm text-muted">announcement bar and the hero banners</span>
            </span>
            <span aria-hidden="true" className="text-ink/40 transition-transform group-hover:translate-x-0.5">→</span>
          </AdminLink>

          <Panel title="pages" id="ct-pages">
            <ul className="divide-y divide-ink/10">
              {pages.map((p) => (
                <li key={p.key}>
                  <AdminLink href={`/content/${encodeURIComponent(p.key)}`}
                    className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-0.5 py-3 underline-offset-4 hover:underline">
                    <span className="font-medium lowercase">{p.title}</span>
                    <span className="text-xs text-muted">edited {formatWhen(p.updatedAt)}</span>
                  </AdminLink>
                </li>
              ))}
            </ul>
          </Panel>

          <Panel title="categories" id="ct-categories" aside={<span className="text-xs text-muted">the tiles on the home page and shop menu</span>}>
            <CategoryImages initial={categories} />
          </Panel>
        </>
      )}
    </div>
  );
}

/** One page, loaded fresh; "reload" after a clash fetches the latest and starts the editor over. */
export function PageScreen({ pageKey }: { pageKey: string }) {
  const adminFetch = useAdminFetch();
  const [page, setPage] = useState<SitePage | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [version, setVersion] = useState(0);

  useEffect(() => {
    let live = true;
    adminFetch<SitePage>(`/api/admin/content/${encodeURIComponent(pageKey)}`)
      .then((p) => { if (live) { setPage(p); setError(null); } })
      .catch((e) => live && setError(e instanceof ApiError ? e.detail : "couldn't load this page"));
    return () => { live = false; };
  }, [adminFetch, pageKey, version]);

  const shopPath = shopPathFor(pageKey);
  return (
    <div className="space-y-6">
      <AdminLink href="/content" className="text-sm lowercase text-muted hover:text-ink">← content</AdminLink>
      <PageTitle meta={page ? `last saved ${formatWhen(page.updatedAt)}` : undefined}
        actions={shopPath ? <a href={shopPath} target="_blank" rel="noreferrer" className="text-sm lowercase text-ink/70 underline underline-offset-4 hover:text-ink">open on the shop ↗</a> : undefined}>
        {page?.title ?? "page"}
      </PageTitle>
      <ListState loading={!page && !error} error={error} onRetry={() => { setError(null); setVersion((v) => v + 1); }} />
      {page && <PageEditor key={`${page.updatedAt}-${version}`} page={page} onSaved={() => {}} onReload={() => { setPage(null); setVersion((v) => v + 1); }} />}
    </div>
  );
}

/** The home page's announcement and banners. */
export function HomeScreen() {
  const adminFetch = useAdminFetch();
  const [home, setHome] = useState<HomeSettings | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let live = true;
    adminFetch<HomeSettings>("/api/admin/home")
      .then((h) => { if (live) { setHome(h); setError(null); } })
      .catch((e) => live && setError(e instanceof ApiError ? e.detail : "couldn't load the home page"));
    return () => { live = false; };
  }, [adminFetch, attempt]);

  return (
    <div className="space-y-6">
      <AdminLink href="/content" className="text-sm lowercase text-muted hover:text-ink">← content</AdminLink>
      <PageTitle meta="the strip above the header, and the full-screen banners under it."
        actions={<a href="/" target="_blank" rel="noreferrer" className="text-sm lowercase text-ink/70 underline underline-offset-4 hover:text-ink">open the shop ↗</a>}>
        home page
      </PageTitle>
      <ListState loading={!home && !error} error={error} onRetry={() => { setError(null); setAttempt((n) => n + 1); }} />
      {home && <HomeEditor home={home} onSaved={() => {}} onReload={() => { setHome(null); setAttempt((n) => n + 1); }} />}
    </div>
  );
}
