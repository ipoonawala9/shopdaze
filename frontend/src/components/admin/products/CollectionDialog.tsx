"use client";

import { type FormEvent, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import type { AdminCollectionView, CollectionState } from "@/lib/admin/types";
import { AdminDialog } from "../AdminDialog";
import { AdminButton, AdminField, AdminTextarea, FormAlert, StaleNotice, adminButton } from "../AdminUi";

const STALE_PREFIX = "this collection changed since you opened it";
const DISCOUNT_RANGE = "the discount is 1% to 90%, or blank for none";

export const COLLECTION_STATES: { value: CollectionState; label: string; hint: string }[] = [
  { value: "LIVE", label: "live", hint: "in the menu and shoppable" },
  { value: "COMING_SOON", label: "coming soon", hint: "its page shows the teaser and no products" },
  { value: "HIDDEN", label: "hidden", hint: "its page is off the shop; products aren't" },
];

/** null for blank, NaN for anything that isn't a whole number. */
function parseDiscount(raw: string): number | null {
  const s = raw.trim();
  if (s === "") return null;
  return /^\d{1,3}$/.test(s) ? Number(s) : Number.NaN;
}

/** Create or edit a collection: its name and link, the "new" flag, a collection-wide discount, its state and teaser.
 * Edits send back the `updatedAt` the server gave (verbatim), so a save over someone else's change is refused. */
export function CollectionDialog({ collection, onClose, onSaved, onReload }: {
  collection?: AdminCollectionView; onClose: () => void; onSaved: (c: AdminCollectionView) => void; onReload: () => void;
}) {
  const adminFetch = useAdminFetch();
  const [name, setName] = useState(collection?.name ?? "");
  const [slug, setSlug] = useState(collection?.slug ?? "");
  const [description, setDescription] = useState(collection?.description ?? "");
  const [sortOrder, setSortOrder] = useState(String(collection?.sortOrder ?? 0));
  const [isNew, setIsNew] = useState(collection?.isNew ?? false);
  const [discount, setDiscount] = useState(collection?.discountPercent != null ? String(collection.discountPercent) : "");
  const [state, setState] = useState<CollectionState>(collection?.state ?? "LIVE");
  const [teaser, setTeaser] = useState(collection?.teaser ?? "");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [alert, setAlert] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const [busy, setBusy] = useState(false);

  const pct = parseDiscount(discount);
  const discountError = pct !== null && (Number.isNaN(pct) || pct < 1 || pct > 90) ? DISCOUNT_RANGE : errors.discountPercent;
  const effect = pct !== null && !discountError ? `prices in this collection show ${pct}% off MRP` : null;

  async function save(e: FormEvent) {
    e.preventDefault();
    const order = Number.parseInt(sortOrder, 10);
    if (discountError || !Number.isFinite(order)) {
      if (!Number.isFinite(order)) setErrors((x) => ({ ...x, sortOrder: "the order is 0 to 999" }));
      return;
    }
    const body = {
      name: name.trim(), slug: slug.trim() || null, description: description.trim(), bannerUrl: collection?.bannerUrl ?? null,
      sortOrder: order, isNew, discountPercent: pct, state, teaser: teaser.trim(),
      ...(collection ? { expectedUpdatedAt: collection.updatedAt } : {}),
    };
    setBusy(true);
    setErrors({});
    setAlert(null);
    try {
      const saved = collection
        ? await adminFetch<AdminCollectionView>(`/api/admin/collections/${collection.id}`, { method: "PUT", json: body })
        : await adminFetch<AdminCollectionView>("/api/admin/collections", { method: "POST", json: body });
      onSaved(saved);
    } catch (err) {
      if (err instanceof ApiError && err.status === 409 && err.detail.startsWith(STALE_PREFIX)) {
        setStale(true);
      } else {
        setErrors(err instanceof ApiError ? err.errors ?? {} : {});
        setAlert(err instanceof ApiError ? err.detail : "couldn't save — try again");
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <AdminDialog title={collection ? `edit ${collection.name}` : "new collection"} onClose={onClose} wide>
      <form onSubmit={save} noValidate className="space-y-4">
        <div className="grid gap-4 sm:grid-cols-2">
          <AdminField id="cd-name" label="name" maxLength={80} value={name} error={errors.name} onChange={(e) => setName(e.target.value)} />
          <AdminField id="cd-slug" label="link" maxLength={80} value={slug} error={errors.slug} onChange={(e) => setSlug(e.target.value)}
            hint={collection ? "changing it breaks links already shared" : "leave blank to make one from the name"} />
        </div>
        <AdminTextarea id="cd-description" label="description" rows={3} maxLength={2000} value={description} error={errors.description}
          onChange={(e) => setDescription(e.target.value)} />

        <div className="grid gap-4 sm:grid-cols-[1fr_1fr]">
          <div>
            <AdminField id="cd-discount" label="discount %" inputMode="numeric" maxLength={3} value={discount} error={discountError}
              onChange={(e) => { setDiscount(e.target.value); setErrors((x) => ({ ...x, discountPercent: "" })); }}
              hint={effect ?? "blank for none"} />
          </div>
          <AdminField id="cd-order" label="position in the menu" inputMode="numeric" value={sortOrder} error={errors.sortOrder}
            onChange={(e) => setSortOrder(e.target.value)} hint="0 shows first" />
        </div>

        <label className="flex min-h-10 items-center gap-2.5 text-sm lowercase">
          <input type="checkbox" checked={isNew} onChange={(e) => setIsNew(e.target.checked)} className="h-4 w-4 accent-pink-deep" />
          mark as new
        </label>

        <fieldset>
          <legend className="mb-1.5 text-sm lowercase text-ink/80">state</legend>
          <div className="grid gap-2 sm:grid-cols-3">
            {COLLECTION_STATES.map((s) => (
              <label key={s.value} className={`flex cursor-pointer flex-col rounded-lg border px-3 py-2.5 text-sm transition-colors has-[:focus-visible]:outline has-[:focus-visible]:outline-2 ${
                state === s.value ? "border-ink bg-white" : "border-ink/15 hover:border-ink/40"}`}>
                <span className="flex items-center gap-2 lowercase">
                  <input type="radio" name="cd-state" value={s.value} checked={state === s.value} onChange={() => setState(s.value)} className="accent-pink-deep" />
                  {s.label}
                </span>
                <span className="mt-0.5 pl-5 text-xs text-muted">{s.hint}</span>
              </label>
            ))}
          </div>
          <p className="mt-1.5 text-xs text-muted">products keep their own status: a published one can still be found and bought. leave them as drafts until launch.</p>
          {errors.state && <p className="mt-1.5 text-xs text-pink-deep">{errors.state}</p>}
        </fieldset>

        <AdminField id="cd-teaser" label="teaser" maxLength={120} value={teaser} error={errors.teaser} onChange={(e) => setTeaser(e.target.value)}
          hint={`optional, up to 120 characters — e.g. “dropping 20 december” (${teaser.length}/120)`} />

        {stale ? <StaleNotice what={STALE_PREFIX} onReload={onReload} /> : (
          <>
            <FormAlert message={alert} />
            <div className="flex justify-end gap-2">
              <AdminButton variant="secondary" onClick={onClose}>cancel</AdminButton>
              <button type="submit" disabled={busy} className={adminButton("primary")}>{busy ? "saving…" : "save collection"}</button>
            </div>
          </>
        )}
      </form>
    </AdminDialog>
  );
}
