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
  /** Up to six still photos, in order. */
  photos: string[];
};

export type Facets = { sizes: string[]; colours: string[]; minPrice: number; maxPrice: number };

export type ProductPage = { items: ProductCardData[]; total: number; page: number; pageSize: number; facets: Facets };

export type ProductDetail = Omit<ProductCardData, "photos"> & {
  nickname: string | null;
  description: string;
  fabricCare: string;
  sizeFit: string;
  category: { slug: string; name: string };
  images: { url: string; alt: string; kind?: "IMAGE" | "VIDEO"; posterUrl?: string | null }[];
  sizes: { size: Size; inStock: boolean }[];
};

export type Category = { slug: string; name: string; imageUrl: string | null; productCount: number };
export type Collection = {
  slug: string;
  name: string;
  description: string | null;
  bannerUrl: string | null;
  isNew: boolean;
  discountPercent: number | null;
  state: "LIVE" | "COMING_SOON";
  teaser: string | null;
};
export type Suggestion = { slug: string; name: string; image: string | null; salePrice: number };
export type SiteContent = { key: string; title: string; bodyMarkdown: string; updatedAt: string };

export type HeroCta = { label: string; href: string };
export type HeroSlide = {
  mediaKind: "IMAGE" | "VIDEO";
  mediaUrl: string;
  /** A portrait crop used below 640 px. */
  mobileMediaUrl: string | null;
  /** The still shown while a video loads (VIDEO only). */
  posterUrl: string | null;
  alt: string;
  eyebrow: string | null;
  headline: string | null;
  headlineAccent: string | null;
  primaryCta: HeroCta | null;
  secondaryCta: HeroCta | null;
};
export type Announcement = { enabled: boolean; text: string };
export type SiteFooter = { legalName: string; registeredAddress: string | null; registrationLine: string | null };
/** GET /api/site: the announcement (null when off), the hero banners and the footer's company details. */
export type SiteChrome = { announcement: Announcement | null; heroSlides: HeroSlide[]; footer: SiteFooter };

/** The rows under a product page; no piece appears in both. */
export type ProductRecommendations = { completeTheLook: ProductCardData[]; youMayAlsoLike: ProductCardData[] };

/** The home page's personal row: "picked for you", or "bestsellers" with nothing to go on. */
export type ForYou = { reason: "picked for you" | "bestsellers"; items: ProductCardData[] };
