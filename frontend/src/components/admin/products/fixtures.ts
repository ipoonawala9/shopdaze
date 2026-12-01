import type { AdminProductView, CatalogOptions } from "@/lib/admin/types";

/** Test data for the product screens. */
export const OPTIONS: CatalogOptions = {
  categories: [
    { id: "c-sets", slug: "sets", name: "sets" },
    { id: "c-dresses", slug: "dresses", name: "dresses" },
  ],
  collections: [
    { id: "k-summer", slug: "summer", name: "summer" },
    { id: "k-fruit", slug: "fruit", name: "fruit stand" },
  ],
};

export function product(overrides: Partial<AdminProductView> = {}): AdminProductView {
  return {
    id: "p-1", name: "avocado set", slug: "avocado-set", nickname: "the avo", description: "a two-piece set.",
    fabricCare: "cotton. cold wash.", sizeFit: "true to size.", colourLabel: "avocado green", colourFamilies: ["green"],
    patternTags: ["fruit"], categoryId: "c-sets", collectionIds: ["k-summer"], mrpPaise: 250000, salePricePaise: 200000,
    weightGrams: 400, hsnCode: "6204", featured: false, featuredRank: null, status: "DRAFT", firstPublishedAt: null,
    // Microseconds, as Postgres keeps them: a trip through Date would drop the last three digits and every save would 409.
    updatedAt: "2026-12-01T10:15:30.123456Z",
    variants: [
      { id: "v-xs", size: "XS", sku: "DZ-AVOCADOSET-XS", stock: 3, held: 0 },
      { id: "v-s", size: "S", sku: "DZ-AVOCADOSET-S", stock: 5, held: 1 },
      { id: "v-m", size: "M", sku: "DZ-AVOCADOSET-M", stock: 0, held: 0 },
      { id: "v-l", size: "L", sku: "DZ-AVOCADOSET-L", stock: 2, held: 0 },
    ],
    images: [],
    ...overrides,
  };
}
