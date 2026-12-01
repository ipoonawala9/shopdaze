export type Size = "XS" | "S" | "M" | "L";

export type ProductCardData = {
  slug: string;
  name: string;
  colourLabel: string;
  mrp: number;
  salePrice: number;
  discountPercent: number;
  image: string | null;
  hoverImage: string | null;
  soldOut: boolean;
};

export type Facets = { sizes: string[]; colours: string[]; minPrice: number; maxPrice: number };

export type ProductPage = { items: ProductCardData[]; total: number; page: number; pageSize: number; facets: Facets };

export type ProductDetail = ProductCardData & {
  nickname: string | null;
  description: string;
  fabricCare: string;
  sizeFit: string;
  category: { slug: string; name: string };
  images: { url: string; alt: string; kind?: "IMAGE" | "VIDEO"; posterUrl?: string | null }[];
  sizes: { size: Size; inStock: boolean }[];
};

export type Category = { slug: string; name: string; imageUrl: string | null; productCount: number };
export type Collection = { slug: string; name: string; description: string | null; bannerUrl: string | null };
export type Suggestion = { slug: string; name: string; image: string | null; salePrice: number };
export type SiteContent = { key: string; title: string; bodyMarkdown: string; updatedAt: string };
