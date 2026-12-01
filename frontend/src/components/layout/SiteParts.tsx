import type { ReactNode } from "react";
import { getSiteChrome } from "@/lib/site-chrome";
import { AnnouncementBar } from "./AnnouncementBar";
import { Footer } from "./Footer";

/** The announcement bar as the shop last saved it. */
export async function SiteAnnouncement() {
  const site = await getSiteChrome();
  return <AnnouncementBar announcement={site?.announcement ?? null} />;
}

/** The footer with the company details from the business settings. */
export async function SiteFooter({ newsletter }: { newsletter?: ReactNode }) {
  const site = await getSiteChrome();
  return <Footer newsletter={newsletter} legal={site?.footer ?? null} />;
}
