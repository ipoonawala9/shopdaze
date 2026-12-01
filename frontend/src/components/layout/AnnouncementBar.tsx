import type { Announcement } from "@/lib/types";

/** The strip above the header. Renders nothing when the shop has switched it off. */
export function AnnouncementBar({ announcement }: { announcement: Announcement | null }) {
  if (!announcement?.text) return null;
  return (
    <div className="bg-pink-deep px-4 py-2 text-center text-xs lowercase tracking-wide text-cream">
      {announcement.text}
    </div>
  );
}
