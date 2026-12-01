import type { Metadata, Viewport } from "next";
import { Allura, DM_Sans, Fredoka } from "next/font/google";
import { Suspense } from "react";
import { AuthProvider } from "@/components/auth/AuthProvider";
import { CookieBanner } from "@/components/layout/CookieBanner";
import { Footer } from "@/components/layout/Footer";
import { SiteAnnouncement, SiteFooter } from "@/components/layout/SiteParts";
import { SiteChrome } from "@/components/layout/SiteChrome";
import { SmoothScroll } from "@/components/layout/SmoothScroll";
import { JoinTheClub } from "@/components/home/JoinTheClub";
import "./globals.css";

const fredoka = Fredoka({ subsets: ["latin"], weight: ["500", "600"], variable: "--font-fredoka", display: "swap" });
const dmSans = DM_Sans({ subsets: ["latin", "latin-ext"], variable: "--font-dm-sans", display: "swap" });
const allura = Allura({ subsets: ["latin"], weight: "400", variable: "--font-allura", display: "swap" });

export const metadata: Metadata = {
  metadataBase: new URL(process.env.NEXT_PUBLIC_SITE_URL || "http://localhost:3000"),
  title: { default: "Dazé — playful prints, packed with your name", template: "%s | Dazé" },
  description: "Playful co-ord sets, mini dresses, tops and pants in fun prints and colours. Every Dazé order arrives packed with your name on it.",
  openGraph: { siteName: "Dazé", type: "website", images: ["/brand/og.jpg"] },
};

export const viewport: Viewport = { themeColor: "#fff8f3" };

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en-IN" className={`${fredoka.variable} ${dmSans.variable} ${allura.variable}`}>
      <body className="min-h-dvh overflow-x-hidden">
        <a href="#main" className="sr-only focus:not-sr-only focus:fixed focus:left-3 focus:top-3 focus:z-[60] focus:rounded-full focus:bg-ink focus:px-4 focus:py-2 focus:text-cream">
          skip to content
        </a>
        <AuthProvider>
          <Suspense fallback={<div aria-hidden="true" className="h-8 bg-pink-deep" />}>
            <SiteAnnouncement />
          </Suspense>
          <SiteChrome>
            <main id="main">{children}</main>
          </SiteChrome>
          <Suspense fallback={<Footer newsletter={<JoinTheClub />} legal={null} />}>
            <SiteFooter newsletter={<JoinTheClub />} />
          </Suspense>
        </AuthProvider>
        <CookieBanner />
        <SmoothScroll />
      </body>
    </html>
  );
}
