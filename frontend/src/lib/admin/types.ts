/** Shapes of the admin auth API (`/api/admin/auth/**`, `/api/admin/me`). */

export type AdminMe = { id: string; email: string; fullName: string; recoveryCodesLeft: number };

export type LoginStep = { next: "VERIFY" };

/** What an emailed admin link is for: a new admin (`INVITE`) or setting up 2-step verification again (`ENROL`). */
export type TokenInfo = { type: "INVITE" | "ENROL"; email: string };

/** The new authenticator secret (Base32) and the same as an `otpauth://` URI for the QR code. */
export type EnrolStart = { secret: string; otpauthUri: string };

export type EnrolFinish = { recoveryCodes: string[] };

export type OrderStatus = "PENDING_PAYMENT" | "PAID" | "EXPIRED" | "CANCELLED" | "REFUNDED" | "NEEDS_ATTENTION" | "AWAITING_RETURN";
export type ShipmentStatus = "CREATING" | "FAILED" | "MANIFESTED" | "IN_TRANSIT" | "OUT_FOR_DELIVERY" | "DELIVERED" | "RTO" | "LOST" | "CANCELLED";
export type ExchangeStatus = "REQUESTED" | "APPROVED" | "REJECTED" | "RECEIVED" | "CANCELLED";
export type ProductStatus = "DRAFT" | "ACTIVE" | "ARCHIVED";

/** A zero-based page of an admin list (25 per page; the audit log 50). */
export type PageResult<T> = { items: T[]; page: number; size: number; total: number };

/* ---- catalogue (`/api/admin/products`, `/collections`, `/catalog/options`) ---- */

/** Timestamps stay the ISO strings the API sent: `updatedAt` goes back verbatim as `expectedUpdatedAt`. */
export type MediaKind = "IMAGE" | "VIDEO";
export type ImageView = { id: string; url: string; alt: string; sortOrder: number; kind: MediaKind | string; posterUrl: string | null };
export type VariantView = { id: string; size: string; sku: string; stock: number; held: number };

/** `salePricePaise` is the product's own price; `pricePaise` is what shoppers pay now (a collection discount can lower it). */
export type AdminProductRow = {
  id: string; slug: string; name: string; status: ProductStatus; salePricePaise: number; pricePaise: number; mrpPaise: number;
  stockTotal: number; imageUrl: string | null; updatedAt: string;
};

export type AdminProductView = {
  id: string; name: string; slug: string; nickname: string | null; description: string | null; fabricCare: string | null;
  sizeFit: string | null; colourLabel: string | null; colourFamilies: string[]; patternTags: string[]; categoryId: string | null;
  collectionIds: string[]; mrpPaise: number; salePricePaise: number; weightGrams: number; hsnCode: string | null; featured: boolean;
  featuredRank: number | null; status: ProductStatus; firstPublishedAt: string | null; updatedAt: string; variants: VariantView[];
  images: ImageView[];
};

export type CatalogOption = { id: string; slug: string; name: string };
export type CatalogOptions = { categories: CatalogOption[]; collections: CatalogOption[] };

export type CollectionState = "LIVE" | "COMING_SOON" | "HIDDEN";
export type AdminCollectionView = {
  id: string; slug: string; name: string; description: string | null; bannerUrl: string | null; sortOrder: number; productCount: number;
  isNew: boolean; discountPercent: number | null; state: CollectionState; teaser: string | null;
  updatedAt: string;
};

/* ---- orders (`/api/admin/orders`, `/refunds`, `/pickups`) ---- */

export type OrderKind = "SALE" | "EXCHANGE";

/** `refundPending`: an admin's refund waits on Razorpay, so the order can't be shipped until it's settled. */
export type AdminOrderRow = {
  number: string; createdAt: string; status: OrderStatus; label: string; kind: OrderKind; customerName: string; email: string;
  totalPaise: number; itemCount: number; shipmentStatus: ShipmentStatus | null; refundPending: boolean;
};

export type TrackingEvent = { at: string | null; status: string; location: string | null; detail: string | null };
export type ShipmentView = { orderNumber: string; status: ShipmentStatus; waybill: string | null; failureReason: string | null; events: TrackingEvent[] };

export type PaymentView = { paymentId: string; status: string; amountPaise: number | null; method: string | null; createdAt: string };
export type RefundView = {
  id: string; amountPaise: number; status: "PENDING" | "SUCCEEDED" | "FAILED" | string; kind: "AUTO" | "MANUAL" | string;
  reason: string | null; razorpayRefundId: string | null; createdAt: string;
};
export type NoteView = { authorName: string; body: string; createdAt: string };
export type OrderExchangeView = {
  id: string; orderNumber: string; productName: string; fromSize: string; toSize: string; qty: number; status: ExchangeStatus;
  createdAt: string; photoUrls: string[];
};

export type AdminOrderDetail = {
  number: string; status: OrderStatus; label: string; kind: OrderKind; createdAt: string; paidAt: string | null; customerId: string;
  customerName: string; email: string;
  shipTo: { name: string; phone: string; line1: string; line2: string | null; city: string; state: string; pincode: string };
  shippingMethod: string; packagingName: string | null; subtotalPaise: number; discountPaise: number; shippingPaise: number;
  taxPaise: number; totalPaise: number;
  items: { id: string; slug: string; name: string; size: string; image: string | null; qty: number; unitPricePaise: number; lineTotalPaise: number }[];
  payments: PaymentView[]; refunds: RefundView[]; refundablePaise: number; shipment: ShipmentView | null;
  exchanges: OrderExchangeView[]; notes: NoteView[]; exchangeOf: string | null; replacementNumbers: string[];
};

export type PickupView = { id: string; date: string; time: string; expectedCount: number; pickupId: string | null; createdAt: string };

/* ---- exchanges (`/api/admin/exchanges`) ---- */

export type AdminExchangeRow = {
  id: string; orderNumber: string; customerName: string; productName: string; fromSize: string; toSize: string; qty: number;
  reason: string; photoUrls: string[]; status: ExchangeStatus; createdAt: string; replacementNumber: string | null;
};

/* ---- overview (`/api/admin/overview`) ---- */

/** One revenue window (India calendar days). Net is gross minus refunded, worked out here. */
export type RevenueWindow = { grossPaise: number; refundedPaise: number; orders: number };
export type Overview = {
  revenue: { today: RevenueWindow; last7Days: RevenueWindow; last30Days: RevenueWindow };
  ordersByStatus: Record<string, number>;
  toPack: number; needsAttention: number; exchangesWaiting: number;
  /** Orders with a refund still pending: the same orders `/api/admin/orders?refund=PENDING` lists. */
  pendingRefunds: number;
  lowStock: { productName: string; slug: string; size: string; free: number }[];
  topProducts: { name: string; slug: string; qty: number; revenuePaise: number }[];
  /** Last 30 days: distinct shoppers who viewed, who added to bag (both need cookie consent), customers who paid. */
  funnel: { viewed: number; addedToBag: number; ordered: number };
};

/* ---- recommendation model runs (`/api/admin/models`) ---- */

export type ModelRunStatus = "RUNNING" | "PUBLISHED" | "KEPT" | "FAILED" | "SKIPPED";
export type ModelRun = {
  id: number; startedAt: string; finishedAt: string | null; status: ModelRunStatus;
  actors: number | null; eligibleActors: number | null; interactions: number | null; baskets: number | null;
  precisionLearned: number | null; recallLearned: number | null; precisionBaseline: number | null; recallBaseline: number | null;
  note: string | null;
};
export type ModelsOverview = { minEligibleActors: number; runs: ModelRun[] };

/* ---- customers (`/api/admin/customers`) ---- */

export type CustomerStatus = "ACTIVE" | "DISABLED";
export type AdminCustomerRow = {
  id: string; fullName: string; email: string; status: CustomerStatus | string; verified: boolean; createdAt: string; orderCount: number;
  spentPaise: number;
};
export type AdminCustomerProfile = AdminCustomerRow & { phone: string | null };
export type AdminAddress = {
  id: string; name: string; phone: string; line1: string; line2: string | null; city: string; state: string; pincode: string; isDefault: boolean;
};
export type AdminCustomerDetail = { profile: AdminCustomerProfile; addresses: AdminAddress[]; orders: AdminOrderRow[] };

/* ---- content (`/api/admin/content`, `/home`, `/categories`, `/settings`) ---- */

export type ContentRow = { key: string; title: string; updatedAt: string };
/** `updatedAt` goes back verbatim as `expectedUpdatedAt`. */
export type SitePage = { key: string; title: string; bodyMarkdown: string; updatedAt: string };

export type AdminCta = { label: string | null; href: string | null };
export type AdminHeroSlide = {
  mediaKind: MediaKind; mediaUrl: string | null; mobileMediaUrl: string | null; posterUrl: string | null; alt: string | null;
  eyebrow: string | null; headline: string | null; headlineAccent: string | null; primaryCta: AdminCta | null; secondaryCta: AdminCta | null;
};
/** `updatedAt` goes back verbatim as `expectedUpdatedAt`, here and on both settings documents. */
export type HomeSettings = { announcement: { enabled: boolean; text: string | null }; heroSlides: AdminHeroSlide[]; updatedAt: string };

/** What `/api/admin/uploads/verify` hands back: the address to store and, for a video, its still frame. */
export type VerifiedMedia = { url: string; posterUrl: string | null };

export type AdminCategory = { id: string; slug: string; name: string; imageUrl: string | null; sortOrder: number };

/** Fees in paise; a null threshold means no free shipping. */
export type ShippingSettings = {
  standardFeePaise: number; expressFeePaise: number; freeShippingThresholdPaise: number | null; markupPaise: number;
  originPincode: string | null; pickupLocation: string | null; returnAddress: string | null;
  packageLengthCm: number; packageBreadthCm: number; packageHeightCm: number;
  updatedAt: string;
};
export type BusinessSettings = {
  legalName: string | null; registeredAddress: string | null; gstEnabled: boolean; gstin: string | null; registrationLine: string | null;
  updatedAt: string;
};
export type AdminSettings = { shipping: ShippingSettings; business: BusinessSettings };

/* ---- admins (`/api/admin/admins`) ---- */

export type AdminAccount = {
  id: string; email: string; fullName: string | null; status: "ACTIVE" | "DISABLED" | string; mfaEnabled: boolean; lastSeenAt: string | null;
  createdAt: string;
};
export type PendingInvite = { id: string; email: string; createdAt: string; expiresAt: string };
export type AdminList = { admins: AdminAccount[]; invites: PendingInvite[] };

/* ---- audit log (`/api/admin/audit`, 50 per page) ---- */

export type AuditEntry = {
  id: number; at: string; actorId: string | null; actorEmail: string | null; action: string; entity: string; entityId: string | null;
  before: unknown; after: unknown; ip: string | null;
};
