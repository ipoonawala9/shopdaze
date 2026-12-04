"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import { useAdminBase } from "@/lib/admin/base";
import { formatWhen } from "@/lib/admin/format";
import type { AdminProductView, CatalogOptions } from "@/lib/admin/types";
import { PageTitle, Panel } from "../AdminUi";
import { ListState } from "../ListControls";
import { StatusChip } from "../StatusChip";
import { MediaManager } from "./MediaManager";
import { PairingsEditor } from "./PairingsEditor";
import { ProductEditor } from "./ProductEditor";
import { StatusActions } from "./StatusActions";
import { StockGrid } from "./StockGrid";

function Back() {
  const base = useAdminBase();
  return <Link href={`${base}/products`} className="text-sm lowercase text-muted hover:text-ink">← products</Link>;
}

/** A new product: the editor alone. Stock and photos open up once it exists. */
export function NewProductScreen() {
  const adminFetch = useAdminFetch();
  const base = useAdminBase();
  const router = useRouter();
  const [options, setOptions] = useState<CatalogOptions | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    adminFetch<CatalogOptions>("/api/admin/catalog/options").then(setOptions)
      .catch((e) => setError(e instanceof ApiError ? e.detail : "couldn't load categories and collections"));
  }, [adminFetch]);

  return (
    <div className="space-y-6">
      <Back />
      <PageTitle meta="it starts as a draft. add stock and photos next, then publish.">new product</PageTitle>
      <ListState loading={!options && !error} error={error} />
      {options && (
        <ProductEditor options={options} onReload={() => {}} onSaved={(p) => router.replace(`${base}/products/${p.id}`)} />
      )}
    </div>
  );
}

/** One product: status and its actions up top, then the written details, stock per size, and photos and videos. */
export function ProductScreen({ id }: { id: string }) {
  const adminFetch = useAdminFetch();
  const [product, setProduct] = useState<AdminProductView | null>(null);
  const [options, setOptions] = useState<CatalogOptions | null>(null);
  const [error, setError] = useState<string | null>(null);
  // Bumped on save and reload so the editor (and stock) start again from the server's copy.
  const [version, setVersion] = useState(0);
  const [savedAt, setSavedAt] = useState<string | null>(null);

  useEffect(() => {
    let live = true;
    Promise.all([
      adminFetch<AdminProductView>(`/api/admin/products/${encodeURIComponent(id)}`),
      adminFetch<CatalogOptions>("/api/admin/catalog/options"),
    ]).then(([p, o]) => { if (live) { setProduct(p); setOptions(o); } })
      .catch((e) => live && setError(e instanceof ApiError ? (e.status === 404 ? "this product doesn't exist" : e.detail) : "couldn't load this product"));
    return () => { live = false; };
  }, [adminFetch, id, version]);

  if (!product || !options) {
    return <div className="space-y-6"><Back /><ListState loading={!error} error={error} /></div>;
  }

  return (
    <div className="space-y-6">
      <Back />
      <PageTitle
        meta={<span className="inline-flex flex-wrap items-center gap-2"><StatusChip kind="product" status={product.status} />
          <span>{savedAt ? `saved ${savedAt}` : `last changed ${formatWhen(product.updatedAt)}`}</span></span>}
        actions={<StatusActions product={product} onChanged={setProduct} />}>
        {product.name}
      </PageTitle>

      <Panel title="photos & videos" id="product-media">
        <MediaManager key={version} productId={product.id} productName={product.name} initialMedia={product.images} />
      </Panel>

      <div className="grid gap-6 xl:grid-cols-[minmax(0,1fr)_380px]">
        <ProductEditor key={`${product.id}:${version}`} product={product} options={options}
          onSaved={(p) => { setProduct(p); setSavedAt(formatWhen(p.updatedAt)); }}
          onReload={() => { setSavedAt(null); setProduct(null); setVersion((v) => v + 1); }} />
        <div className="space-y-6 xl:sticky xl:top-10 xl:self-start">
          <Panel title="stock" id="product-stock" aside={<span className="text-xs text-muted">held = in open checkouts</span>}>
            <StockGrid key={version} variants={product.variants} />
          </Panel>
          <Panel title="complete the look" id="product-pairings">
            <PairingsEditor productId={product.id} />
          </Panel>
        </div>
      </div>
    </div>
  );
}
