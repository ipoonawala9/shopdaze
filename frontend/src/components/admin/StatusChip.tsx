import type { ExchangeStatus, OrderStatus, ProductStatus, ShipmentStatus } from "@/lib/admin/types";

/**
 * One fixed colour per status, the same on every screen. Five tones: waiting (amber), moving (slate blue), done (sage),
 * closed (grey) and attention (pink-deep, the only status that uses the brand pink).
 */
type Tone = "waiting" | "moving" | "done" | "closed" | "attention";

const TONES: Record<Tone, string> = {
  waiting: "bg-[#fbeed6] text-[#7a4f0e] [--dot:#c98a1e]",
  moving: "bg-[#e2ecf1] text-[#28505f] [--dot:#4a7d92]",
  done: "bg-[#e4eee1] text-[#355a30] [--dot:#5c8a55]",
  closed: "bg-ink/[0.06] text-ink/60 [--dot:rgba(31,26,28,0.35)]",
  attention: "bg-pink-deep text-cream [--dot:#fff8f3]",
};

type Kind = "order" | "shipment" | "exchange" | "product";

const STATUS_TONES: {
  order: Record<OrderStatus, Tone>;
  shipment: Record<ShipmentStatus, Tone>;
  exchange: Record<ExchangeStatus, Tone>;
  product: Record<ProductStatus, Tone>;
} = {
  order: {
    PENDING_PAYMENT: "waiting", PAID: "done", AWAITING_RETURN: "waiting", NEEDS_ATTENTION: "attention",
    REFUNDED: "closed", CANCELLED: "closed", EXPIRED: "closed",
  },
  shipment: {
    CREATING: "waiting", MANIFESTED: "moving", IN_TRANSIT: "moving", OUT_FOR_DELIVERY: "moving", DELIVERED: "done",
    FAILED: "attention", RTO: "attention", LOST: "attention", CANCELLED: "closed",
  },
  exchange: { REQUESTED: "waiting", APPROVED: "moving", RECEIVED: "done", REJECTED: "closed", CANCELLED: "closed" },
  product: { DRAFT: "waiting", ACTIVE: "done", ARCHIVED: "closed" },
};

const LABELS: Record<string, string> = { RTO: "returning to us", PENDING_PAYMENT: "awaiting payment", ACTIVE: "live" };

export function statusLabel(status: string): string {
  return LABELS[status] ?? status.toLowerCase().replace(/_/g, " ");
}

export function StatusChip<K extends Kind>({ kind, status }: { kind: K; status: keyof (typeof STATUS_TONES)[K] & string }) {
  const tone: Tone = (STATUS_TONES[kind] as Record<string, Tone>)[status] ?? "closed";
  return (
    <span data-tone={tone} className={`inline-flex items-center gap-1.5 whitespace-nowrap rounded-full px-2.5 py-0.5 text-xs font-medium lowercase ${TONES[tone]}`}>
      <span aria-hidden="true" className="h-1.5 w-1.5 rounded-full bg-[var(--dot)]" />
      {statusLabel(status)}
    </span>
  );
}
