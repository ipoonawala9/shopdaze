"use client";

import { useEffect, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import type { AdminCollectionView } from "@/lib/admin/types";
import { ConfirmDialog } from "../AdminDialog";
import { AdminButton, PageTitle } from "../AdminUi";
import { ListState } from "../ListControls";
import { COLLECTION_STATES, CollectionDialog } from "./CollectionDialog";

const chip = "inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-medium lowercase";

function Chips({ c }: { c: AdminCollectionView }) {
  const state = COLLECTION_STATES.find((s) => s.value === c.state);
  return (
    <span className="flex flex-wrap gap-1.5">
      {c.state !== "LIVE" && (
        <span className={`${chip} ${c.state === "HIDDEN" ? "bg-ink/[0.06] text-ink/60" : "bg-[#fbeed6] text-[#7a4f0e]"}`}>{state?.label}</span>
      )}
      {c.isNew && <span className={`${chip} bg-ink text-cream`}>new</span>}
      {c.discountPercent != null && <span className={`${chip} bg-pink-deep text-cream tabular-nums`}>{c.discountPercent}% off</span>}
    </span>
  );
}

/** Collections in menu order, each with its flags; a dialog to create or edit, and delete (refused while it has products). */
export function CollectionsScreen() {
  const adminFetch = useAdminFetch();
  const [list, setList] = useState<AdminCollectionView[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [editing, setEditing] = useState<AdminCollectionView | "new" | null>(null);
  const [deleting, setDeleting] = useState<AdminCollectionView | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let live = true;
    adminFetch<AdminCollectionView[]>("/api/admin/collections")
      .then((l) => { if (live) { setList(l); setError(null); } })
      .catch((e) => live && setError(e instanceof ApiError ? e.detail : "couldn't load collections"));
    return () => { live = false; };
  }, [adminFetch, attempt]);

  const reload = () => setAttempt((n) => n + 1);

  return (
    <div className="space-y-6">
      <PageTitle meta="groups of products with their own page, flags and discounts."
        actions={<AdminButton onClick={() => setEditing("new")}>new collection</AdminButton>}>
        collections
      </PageTitle>
      <ListState loading={!list && !error} error={error} onRetry={reload} />
      {list && (list.length === 0 ? (
        <p className="rounded-xl border border-dashed border-ink/15 px-4 py-10 text-center text-sm text-muted">no collections yet — make the first one</p>
      ) : (
        <ul className="grid gap-3 md:grid-cols-2">
          {list.map((c) => (
            <li key={c.id} className="flex flex-col gap-3 rounded-xl border border-ink/10 bg-white/70 p-4">
              <div className="flex items-start justify-between gap-3">
                <div className="min-w-0">
                  <h2 className="truncate text-base font-medium lowercase">{c.name}</h2>
                  <p className="truncate text-xs text-muted">/{c.slug} · {c.productCount} {c.productCount === 1 ? "product" : "products"} · position {c.sortOrder}</p>
                </div>
                <Chips c={c} />
              </div>
              {c.teaser && <p className="text-sm italic text-ink/70">“{c.teaser}”</p>}
              {c.discountPercent != null && (
                <p className="text-xs text-muted">prices in this collection show {c.discountPercent}% off MRP{c.state !== "LIVE" ? " once it's live" : ""}</p>
              )}
              <div className="mt-auto flex gap-2">
                <AdminButton variant="secondary" onClick={() => setEditing(c)}>edit</AdminButton>
                <AdminButton variant="quiet" onClick={() => setDeleting(c)} aria-label={`delete ${c.name}`}>delete</AdminButton>
              </div>
            </li>
          ))}
        </ul>
      ))}

      {editing && (
        <CollectionDialog collection={editing === "new" ? undefined : editing} onClose={() => setEditing(null)}
          onSaved={() => { setEditing(null); reload(); }} onReload={() => { setEditing(null); reload(); }} />
      )}
      {deleting && (
        <ConfirmDialog title={`delete ${deleting.name}?`} danger confirmLabel="delete"
          description="the collection's page goes away. its products stay in the shop." onClose={() => setDeleting(null)}
          onConfirm={async () => {
            await adminFetch<void>(`/api/admin/collections/${deleting.id}`, { method: "DELETE" });
            reload();
          }} />
      )}
    </div>
  );
}
