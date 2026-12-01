"use client";

import { type FormEvent, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import { paiseToRupees, parseTags, percentOff, rupeesToPaise } from "@/lib/admin/format";
import type { AdminProductView, CatalogOptions } from "@/lib/admin/types";
import { AdminButton, AdminField, AdminTextarea, FormAlert, Panel, adminButton, adminControl } from "../AdminUi";

const STALE_PREFIX = "this product changed since you opened it";
const SLUG_LOCKED_REASON = "the link can't change once a product has been published — shared links and search results point to it";

type Form = {
  name: string; slug: string; nickname: string; categoryId: string; collectionIds: string[];
  mrp: string; sale: string; description: string; fabricCare: string; sizeFit: string;
  colourLabel: string; colourFamilies: string; patternTags: string; weightGrams: string; hsnCode: string;
  featured: boolean; featuredRank: string;
};

function initial(p?: AdminProductView): Form {
  return {
    name: p?.name ?? "", slug: p?.slug ?? "", nickname: p?.nickname ?? "", categoryId: p?.categoryId ?? "",
    collectionIds: p?.collectionIds ?? [], mrp: p ? paiseToRupees(p.mrpPaise) : "", sale: p ? paiseToRupees(p.salePricePaise) : "",
    description: p?.description ?? "", fabricCare: p?.fabricCare ?? "", sizeFit: p?.sizeFit ?? "", colourLabel: p?.colourLabel ?? "",
    colourFamilies: (p?.colourFamilies ?? []).join(", "), patternTags: (p?.patternTags ?? []).join(", "),
    weightGrams: p ? String(p.weightGrams) : "300", hsnCode: p?.hsnCode ?? "", featured: p?.featured ?? false,
    featuredRank: p?.featuredRank != null ? String(p.featuredRank) : "",
  };
}

/**
 * Everything written about a product, in the order the shop shows it. Edits send back the `updatedAt` the server gave
 * (verbatim), so a save over someone else's change is refused rather than silently overwriting it.
 */
export function ProductEditor({ product, options, onSaved, onReload }: {
  product?: AdminProductView; options: CatalogOptions; onSaved: (p: AdminProductView) => void; onReload: () => void;
}) {
  const adminFetch = useAdminFetch();
  const [form, setForm] = useState<Form>(() => initial(product));
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [alert, setAlert] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const [busy, setBusy] = useState(false);
  const editing = !!product;
  const slugLocked = !!product?.firstPublishedAt;

  const set = <K extends keyof Form>(key: K, value: Form[K]) => setForm((f) => ({ ...f, [key]: value }));
  const mrpPaise = rupeesToPaise(form.mrp);
  const salePaise = rupeesToPaise(form.sale);
  const off = percentOff(mrpPaise, salePaise);

  function toggleCollection(id: string) {
    set("collectionIds", form.collectionIds.includes(id) ? form.collectionIds.filter((c) => c !== id) : [...form.collectionIds, id]);
  }

  async function save(e: FormEvent) {
    e.preventDefault();
    const local: Record<string, string> = {};
    if (mrpPaise === null) local.mrpPaise = "enter the MRP in rupees, like 2499";
    if (salePaise === null) local.salePricePaise = "enter the sale price in rupees, like 1999";
    const weight = Number.parseInt(form.weightGrams, 10);
    if (!Number.isFinite(weight)) local.weightGrams = "enter the weight in grams";
    const rank = form.featuredRank.trim() === "" ? null : Number.parseInt(form.featuredRank, 10);
    if (form.featured && rank !== null && !Number.isFinite(rank)) local.featuredRank = "the featured position is 1 to 99";
    if (Object.keys(local).length > 0) {
      setErrors(local);
      setAlert("please check the highlighted fields");
      return;
    }

    const body = {
      name: form.name, slug: slugLocked ? product?.slug : form.slug.trim() || null, nickname: form.nickname,
      description: form.description, fabricCare: form.fabricCare, sizeFit: form.sizeFit, colourLabel: form.colourLabel,
      colourFamilies: parseTags(form.colourFamilies), patternTags: parseTags(form.patternTags),
      categoryId: form.categoryId || null, collectionIds: form.collectionIds, mrpPaise, salePricePaise: salePaise,
      weightGrams: weight, hsnCode: form.hsnCode.trim() || null, featured: form.featured, featuredRank: form.featured ? rank : null,
      // Exactly as the server sent it: re-serialising through Date would drop the microseconds and every save would 409.
      ...(product ? { expectedUpdatedAt: product.updatedAt } : {}),
    };

    setBusy(true);
    setErrors({});
    setAlert(null);
    setStale(false);
    try {
      const saved = product
        ? await adminFetch<AdminProductView>(`/api/admin/products/${product.id}`, { method: "PUT", json: body })
        : await adminFetch<AdminProductView>("/api/admin/products", { method: "POST", json: body });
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

  const err = (k: string) => errors[k];

  return (
    <form onSubmit={save} noValidate className="space-y-4">
      <Panel title="basics" id="pe-basics">
        <div className="grid gap-4 sm:grid-cols-2">
          <AdminField id="pe-name" label="name" required maxLength={80} value={form.name} error={err("name")}
            onChange={(e) => set("name", e.target.value)} className="sm:col-span-2" />
          <AdminField id="pe-slug" label="link" maxLength={80} value={form.slug} readOnly={slugLocked} error={err("slug")}
            onChange={(e) => set("slug", e.target.value)}
            className={slugLocked ? "[&_input]:bg-ink/[0.03] [&_input]:text-ink/60" : ""}
            hint={slugLocked ? SLUG_LOCKED_REASON : editing ? "the end of the product's address: dazé.in/products/…" : "leave blank to make one from the name"} />
          <AdminField id="pe-nickname" label="nickname" maxLength={40} value={form.nickname} error={err("nickname")}
            onChange={(e) => set("nickname", e.target.value)} hint="optional — what you call it, e.g. “the avo”" />
          <div>
            <label htmlFor="pe-category" className="mb-1.5 block text-sm lowercase text-ink/80">category</label>
            <select id="pe-category" value={form.categoryId} onChange={(e) => set("categoryId", e.target.value)}
              aria-invalid={err("categoryId") ? true : undefined} aria-describedby={err("categoryId") ? "pe-category-error" : undefined} className={adminControl}>
              <option value="">choose…</option>
              {options.categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
            </select>
            {err("categoryId") && <p id="pe-category-error" className="mt-1.5 text-xs text-pink-deep">{err("categoryId")}</p>}
          </div>
          <fieldset className="sm:col-span-2">
            <legend className="mb-1.5 text-sm lowercase text-ink/80">collections</legend>
            {options.collections.length === 0 ? <p className="text-xs text-muted">no collections yet</p> : (
              <div className="flex flex-wrap gap-2">
                {options.collections.map((c) => {
                  const on = form.collectionIds.includes(c.id);
                  return (
                    <label key={c.id} className={`inline-flex min-h-10 cursor-pointer items-center gap-2 rounded-lg border px-3 text-sm lowercase transition-colors has-[:focus-visible]:outline has-[:focus-visible]:outline-2 ${
                      on ? "border-ink bg-ink text-cream" : "border-ink/15 bg-white hover:border-ink/40"}`}>
                      <input type="checkbox" className="sr-only" checked={on} onChange={() => toggleCollection(c.id)} />
                      {c.name}
                    </label>
                  );
                })}
              </div>
            )}
            {err("collectionIds") && <p className="mt-1.5 text-xs text-pink-deep">{err("collectionIds")}</p>}
          </fieldset>
        </div>
      </Panel>

      <Panel title="price" id="pe-price" aside={off !== null ? (
        <span className="rounded-full bg-pink-deep px-2.5 py-0.5 text-xs font-semibold text-cream tabular-nums">{off}% off</span>
      ) : null}>
        <div className="grid gap-4 sm:grid-cols-2">
          <AdminField id="pe-mrp" label="MRP (₹)" inputMode="decimal" value={form.mrp} error={err("mrpPaise")}
            onChange={(e) => set("mrp", e.target.value)} hint="the printed price" />
          <AdminField id="pe-sale" label="sale price (₹)" inputMode="decimal" value={form.sale} error={err("salePricePaise")}
            onChange={(e) => set("sale", e.target.value)} hint="what shoppers pay — the same as the MRP for no discount" />
        </div>
      </Panel>

      <Panel title="details" id="pe-details">
        <div className="space-y-4">
          <AdminTextarea id="pe-description" label="description" rows={5} maxLength={4000} value={form.description} error={err("description")}
            onChange={(e) => set("description", e.target.value)} />
          <div className="grid gap-4 sm:grid-cols-2">
            <AdminTextarea id="pe-care" label="fabric & care" rows={4} maxLength={2000} value={form.fabricCare} error={err("fabricCare")}
              onChange={(e) => set("fabricCare", e.target.value)} />
            <AdminTextarea id="pe-fit" label="size & fit" rows={4} maxLength={2000} value={form.sizeFit} error={err("sizeFit")}
              onChange={(e) => set("sizeFit", e.target.value)} />
          </div>
        </div>
      </Panel>

      <Panel title="tags" id="pe-tags">
        <div className="grid gap-4 sm:grid-cols-3">
          <AdminField id="pe-colour" label="colour label" maxLength={40} value={form.colourLabel} error={err("colourLabel")}
            onChange={(e) => set("colourLabel", e.target.value)} hint="as shoppers see it, e.g. avocado green" />
          <AdminField id="pe-families" label="colour families" value={form.colourFamilies} error={err("colourFamilies")}
            onChange={(e) => set("colourFamilies", e.target.value)} hint="for the colour filter, comma-separated: green, white" />
          <AdminField id="pe-patterns" label="pattern tags" value={form.patternTags} error={err("patternTags")}
            onChange={(e) => set("patternTags", e.target.value)} hint="comma-separated: fruit, gingham" />
        </div>
      </Panel>

      <Panel title="shipping" id="pe-shipping">
        <div className="grid gap-4 sm:grid-cols-2">
          <AdminField id="pe-weight" label="weight (grams)" inputMode="numeric" value={form.weightGrams} error={err("weightGrams")}
            onChange={(e) => set("weightGrams", e.target.value)} hint="packed, 50 to 5000" />
          <AdminField id="pe-hsn" label="HSN code" inputMode="numeric" maxLength={8} value={form.hsnCode} error={err("hsnCode")}
            onChange={(e) => set("hsnCode", e.target.value)} hint="4 to 8 digits, optional" />
        </div>
      </Panel>

      <Panel title="featured" id="pe-featured">
        <div className="flex flex-wrap items-end gap-4">
          <label className="inline-flex min-h-10 items-center gap-2.5 text-sm lowercase">
            <input type="checkbox" checked={form.featured} onChange={(e) => set("featured", e.target.checked)} className="h-4 w-4 accent-pink-deep" />
            show on the home page
          </label>
          {form.featured && (
            <AdminField id="pe-rank" label="position" inputMode="numeric" value={form.featuredRank} error={err("featuredRank")}
              onChange={(e) => set("featuredRank", e.target.value)} hint="1 shows first; blank goes last" className="w-40" />
          )}
        </div>
      </Panel>

      <div className="sticky bottom-0 z-10 -mx-4 border-t border-ink/10 bg-cream/95 px-4 py-3 backdrop-blur sm:mx-0 sm:rounded-xl sm:border sm:px-4">
        {stale ? (
          <div role="alert" className="flex flex-wrap items-center justify-between gap-3 text-sm text-pink-deep">
            <span>{STALE_PREFIX}. reloading shows the latest and drops your edits here.</span>
            <AdminButton variant="secondary" onClick={onReload}>reload</AdminButton>
          </div>
        ) : (
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="min-w-0 flex-1"><FormAlert message={alert} /></div>
            <button type="submit" disabled={busy} className={adminButton("primary", "ml-auto")}>
              {busy ? "saving…" : editing ? "save changes" : "create product"}
            </button>
          </div>
        )}
      </div>
    </form>
  );
}
