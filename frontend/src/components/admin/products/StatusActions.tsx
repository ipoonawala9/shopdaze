"use client";

import { useState } from "react";
import { useAdminFetch } from "@/lib/admin/api";
import type { AdminProductView, ProductStatus } from "@/lib/admin/types";
import { ConfirmDialog } from "../AdminDialog";
import { AdminButton } from "../AdminUi";

type Action = { to: ProductStatus; label: string; title: string; description: string; primary?: boolean };

const PUBLISH: Action = { to: "ACTIVE", label: "publish", title: "publish this product?", primary: true,
  description: "it appears in the shop straight away, in its category and collections." };
const DRAFT: Action = { to: "DRAFT", label: "move to draft", title: "move this product to draft?",
  description: "it leaves the shop until you publish it again. orders already placed aren't affected." };
const ARCHIVE: Action = { to: "ARCHIVED", label: "archive", title: "archive this product?",
  description: "it leaves the shop and drops to the bottom of your list. you can bring it back as a draft." };

const ACTIONS: Record<ProductStatus, Action[]> = {
  DRAFT: [PUBLISH, ARCHIVE],
  ACTIVE: [DRAFT, ARCHIVE],
  ARCHIVED: [DRAFT],
};

/**
 * Publish, move to draft, archive — each confirmed. A refusal (no photo yet, or the product changed since it was opened)
 * shows its reason in the dialog. Sending the version means a success changed nothing but the status, so the editor may
 * take the new one.
 */
export function StatusActions({ product, onChanged }: { product: AdminProductView; onChanged: (p: AdminProductView) => void }) {
  const adminFetch = useAdminFetch();
  const [action, setAction] = useState<Action | null>(null);

  return (
    <>
      {ACTIONS[product.status].map((a) => (
        <AdminButton key={a.to} variant={a.primary ? "primary" : "secondary"} onClick={() => setAction(a)}>{a.label}</AdminButton>
      ))}
      {action && (
        <ConfirmDialog title={action.title} description={action.description} confirmLabel={action.label}
          onClose={() => setAction(null)}
          onConfirm={async () => onChanged(await adminFetch<AdminProductView>(`/api/admin/products/${product.id}/status`, {
            json: { status: action.to, expectedUpdatedAt: product.updatedAt },
          }))} />
      )}
    </>
  );
}
