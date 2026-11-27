export const SORTS = ["featured", "newest", "price_asc", "price_desc", "bestselling"] as const;
export type Sort = (typeof SORTS)[number];
const SIZES = ["XS", "S", "M", "L"];

export type ProductFilters = {
  sizes?: string[];
  colours?: string[];
  minPrice?: number;
  maxPrice?: number;
  onSale?: boolean;
  sort?: Sort;
  page?: number;
};

const list = (sp: URLSearchParams, key: string) =>
  sp.getAll(key).flatMap((v) => v.split(",")).map((v) => v.trim()).filter(Boolean);

const MAX_PAGE = 10_000;
const MAX_PRICE_PAISE = 100_000_000; // ₹10 lakh

/** A whole number in [0, max], else undefined. Rejects values like 1e30 that would serialise as "1e+30". */
const amount = (raw: string | null, max: number) => {
  if (raw === null || raw.trim() === "") return undefined;
  const n = Number(raw);
  return Number.isFinite(n) && n >= 0 && n <= max ? Math.round(n) : undefined;
};

/** Reads filters from the URL. Invalid values are dropped, so a bad link still shows products. */
export function parseFilters(sp: URLSearchParams): ProductFilters {
  const f: ProductFilters = {};
  const sizes = list(sp, "sizes").filter((s) => SIZES.includes(s));
  if (sizes.length) f.sizes = sizes;
  const colours = list(sp, "colours").filter((c) => /^[a-z-]{1,20}$/.test(c));
  if (colours.length) f.colours = colours;
  const minPrice = amount(sp.get("minPrice"), MAX_PRICE_PAISE);
  if (minPrice !== undefined) f.minPrice = minPrice;
  const maxPrice = amount(sp.get("maxPrice"), MAX_PRICE_PAISE);
  if (maxPrice !== undefined) f.maxPrice = maxPrice;
  if (sp.get("onSale") === "true") f.onSale = true;
  const sort = sp.get("sort");
  if (sort && (SORTS as readonly string[]).includes(sort)) f.sort = sort as Sort;
  const page = amount(sp.get("page"), MAX_PAGE);
  if (page) f.page = page;
  return f;
}

/** Writes filters to the URL, leaving out anything empty. */
export function toSearchParams(f: ProductFilters): URLSearchParams {
  const sp = new URLSearchParams();
  if (f.sizes?.length) sp.set("sizes", f.sizes.join(","));
  if (f.colours?.length) sp.set("colours", f.colours.join(","));
  if (f.minPrice !== undefined) sp.set("minPrice", String(f.minPrice));
  if (f.maxPrice !== undefined) sp.set("maxPrice", String(f.maxPrice));
  if (f.onSale) sp.set("onSale", "true");
  if (f.sort) sp.set("sort", f.sort);
  if (f.page) sp.set("page", String(f.page));
  return sp;
}

export function toApiQuery(f: ProductFilters, scope: { category?: string; collection?: string; q?: string } = {}): string {
  const sp = toSearchParams(f);
  if (scope.category) sp.set("category", scope.category);
  if (scope.collection) sp.set("collection", scope.collection);
  if (scope.q) sp.set("q", scope.q);
  return sp.toString();
}

export const SORT_LABELS: Record<Sort, string> = {
  featured: "featured",
  newest: "newest",
  price_asc: "price: low to high",
  price_desc: "price: high to low",
  bestselling: "bestselling",
};
