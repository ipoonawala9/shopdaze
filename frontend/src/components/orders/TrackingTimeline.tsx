import { formatDateTime } from "@/lib/format";
import type { Tracking } from "@/lib/orders";

/** Where the parcel is: Delhivery's status, waybill and scans, newest first. */
export function TrackingTimeline({ tracking }: { tracking: Tracking }) {
  const events = [...tracking.events].sort((a, b) => (b.at ?? "").localeCompare(a.at ?? ""));
  return (
    <div className="space-y-4 rounded-2xl border border-line bg-white/60 p-5 text-sm">
      <div className="flex flex-wrap items-center gap-3">
        <span className="rounded-full bg-blush px-3 py-0.5 text-xs text-pink-deep">{tracking.statusLabel}</span>
        <span className="text-muted">delhivery awb {tracking.waybill}</span>
      </div>
      {(tracking.shippedAt || tracking.deliveredAt) && (
        <p className="text-xs text-muted">
          {tracking.shippedAt && <span>shipped {formatDateTime(tracking.shippedAt)}</span>}
          {tracking.shippedAt && tracking.deliveredAt && <span aria-hidden> · </span>}
          {tracking.deliveredAt && <span>delivered {formatDateTime(tracking.deliveredAt)}</span>}
        </p>
      )}
      {events.length > 0 && (
        <ol aria-label="tracking updates" className="space-y-3 border-l border-line pl-4">
          {events.map((e, i) => (
            <li key={`${e.at}-${e.status}-${e.location}`} className="relative">
              <span aria-hidden className={`absolute -left-[21px] top-1.5 h-2.5 w-2.5 rounded-full ${i === 0 ? "bg-pink-deep" : "bg-line"}`} />
              <p className="font-medium">{e.status}</p>
              <p className="text-xs text-muted">
                {e.at && <span>{formatDateTime(e.at)}</span>}
                {e.at && e.location && <span aria-hidden> · </span>}
                {e.location && <span>{e.location}</span>}
              </p>
            </li>
          ))}
        </ol>
      )}
    </div>
  );
}
