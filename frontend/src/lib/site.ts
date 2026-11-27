export const SITE = {
  name: "Dazé",
  email: "hey.shopdaze@gmail.com",
  phoneDisplay: "+91 92848 30809",
  phoneHref: "tel:+919284830809",
  instagram: "https://www.instagram.com/shopdaze.in",
  instagramHandle: "@shopdaze.in",
  legalName: process.env.NEXT_PUBLIC_LEGAL_NAME || "Dazé",
};

export const NAV = [
  { href: "/shop", label: "shop all" },
  { href: "/shop/sets", label: "sets" },
  { href: "/shop/tops", label: "tops" },
  { href: "/shop/dresses", label: "dresses" },
  { href: "/shop/bottoms", label: "bottoms" },
  { href: "/categories", label: "categories" },
  { href: "/about", label: "about" },
] as const;

export const POLICIES = [
  { href: "/policies/privacy", label: "privacy policy" },
  { href: "/policies/returns-exchanges", label: "returns & exchanges" },
  { href: "/policies/shipping", label: "shipping" },
  { href: "/policies/terms", label: "terms of service" },
] as const;
