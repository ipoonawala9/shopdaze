import { Suspense, type ReactNode } from "react";
import { AuthProvider } from "@/components/auth/AuthProvider";
import { JoinTheClub } from "@/components/home/JoinTheClub";
import { CookieBanner } from "./CookieBanner";
import { Footer } from "./Footer";
import { SiteAnnouncement, SiteFooter } from "./SiteParts";
import { SiteChrome } from "./SiteChrome";
import { SmoothScroll } from "./SmoothScroll";

/** The storefront's chrome: announcement, header overlays, footer, cookie choices and smooth scrolling. */
export function ShopFrame({ children }: { children: ReactNode }) {
  return (
    <>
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
    </>
  );
}
