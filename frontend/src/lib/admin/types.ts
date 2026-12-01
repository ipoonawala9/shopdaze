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
