"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { type FormEvent, Fragment, useEffect, useId, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import { useAdminBase } from "@/lib/admin/base";
import { formatStamp } from "@/lib/admin/format";
import type { AdminAccount, AdminList, AuditEntry, PageResult } from "@/lib/admin/types";
import { AdminLink } from "../AdminLink";
import { AdminButton, PageTitle, adminButton, adminControl } from "../AdminUi";
import { ListState, Pager } from "../ListControls";
import { ChangeDiff } from "./ChangeDiff";

/** The actions the API records (`AuditService.Actions`). */
const ACTIONS = [
  "ADMIN_SIGNED_IN", "ADMIN_SIGNED_IN_RECOVERY", "ADMIN_LOCKED", "ADMIN_INVITED", "ADMIN_INVITE_REVOKED", "ADMIN_INVITE_ACCEPTED",
  "ADMIN_2FA_ENROLLED", "ADMIN_2FA_RESET", "ADMIN_REVOKED", "RECOVERY_CODES_REGENERATED", "PRODUCT_CREATED", "PRODUCT_UPDATED",
  "PRODUCT_STATUS_CHANGED", "STOCK_CHANGED", "IMAGE_ADDED", "IMAGE_UPDATED", "IMAGES_REORDERED", "IMAGE_REMOVED", "COLLECTION_SAVED",
  "COLLECTION_DELETED", "ORDER_VIEWED", "LABEL_DOWNLOADED", "ORDER_NOTE_ADDED", "REFUND_REQUESTED", "REFUND_SETTLED", "SHIPMENT_CREATED",
  "SHIPMENT_RECORDED", "SHIPMENT_CANCELLED", "PICKUP_SCHEDULED", "EXCHANGE_APPROVED", "EXCHANGE_REJECTED", "EXCHANGE_RECEIVED",
  "EXCHANGE_CANCELLED", "CUSTOMER_VIEWED", "CUSTOMER_DISABLED", "CUSTOMER_ENABLED", "CONTENT_UPDATED", "HOME_UPDATED", "CATEGORY_UPDATED",
  "SETTINGS_UPDATED",
];
const ENTITIES = ["user", "admin_invite", "product", "variant", "collection", "category", "order", "pickup", "exchange", "content", "settings"];

const words = (s: string) => s.toLowerCase().replace(/_/g, " ");

const FILTER_KEYS = ["actor", "action", "entity", "entityId", "from", "to"] as const;
type Filters = Record<(typeof FILTER_KEYS)[number], string>;

/** Where an entry's record opens in the console, if it has a screen. */
function recordPath(e: AuditEntry): string | null {
  if (!e.entityId) return null;
  const id = encodeURIComponent(e.entityId);
  if (e.entity === "order") return `/orders/${id}`;
  if (e.entity === "product") return `/products/${id}`;
  if (e.action.startsWith("CUSTOMER_")) return `/customers/${id}`;
  if (e.entity === "content") return `/content/${id}`;
  return null;
}

function Cell({ label, children, className = "" }: { label: string; children: React.ReactNode; className?: string }) {
  return (
    <td data-label={label}
      className={`px-3 py-2.5 max-sm:flex max-sm:items-baseline max-sm:justify-between max-sm:gap-4 max-sm:px-0 max-sm:py-1 max-sm:before:shrink-0 max-sm:before:text-xs max-sm:before:text-muted max-sm:before:content-[attr(data-label)] ${className}`}>
      {children}
    </td>
  );
}

/** Audit rows (cards below 640 px). A row with a before or after opens to show what changed. */
export function AuditTable({ rows }: { rows: AuditEntry[] }) {
  const [open, setOpen] = useState<number | null>(null);
  const uid = useId();
  if (rows.length === 0) {
    return <p className="rounded-xl border border-dashed border-ink/15 px-4 py-10 text-center text-sm text-muted">nothing matches these filters</p>;
  }
  return (
    <table className="w-full border-collapse text-sm max-sm:block">
      <caption className="sr-only">audit log</caption>
      <thead className="max-sm:sr-only">
        <tr className="border-b border-ink/10 text-left text-xs lowercase text-muted">
          {["time (IST)", "who", "action", "entity", "IP"].map((h) => <th key={h} scope="col" className="px-3 py-2 font-medium">{h}</th>)}
          <th scope="col" className="px-3 py-2"><span className="sr-only">change</span></th>
        </tr>
      </thead>
      <tbody className="max-sm:block max-sm:space-y-3">
        {rows.map((e) => {
          const expanded = open === e.id;
          const hasChange = e.before != null || e.after != null;
          const path = recordPath(e);
          return (
            <Fragment key={e.id}>
              <tr className="border-b border-ink/10 align-top max-sm:block max-sm:rounded-xl max-sm:border max-sm:bg-white/70 max-sm:p-3">
                <Cell label="time (IST)" className="whitespace-nowrap tabular-nums">{formatStamp(e.at)}</Cell>
                <Cell label="who"><span className="break-all max-sm:text-right">{e.actorEmail ?? "system"}</span></Cell>
                <Cell label="action" className="font-medium">{words(e.action)}</Cell>
                <Cell label="entity">
                  <span className="min-w-0 max-sm:text-right">
                    {words(e.entity)}
                    {e.entityId && (path
                      ? <AdminLink href={path} className="block break-all font-mono text-xs underline underline-offset-4">{e.entityId}</AdminLink>
                      : <span className="block break-all font-mono text-xs text-muted">{e.entityId}</span>)}
                  </span>
                </Cell>
                <Cell label="IP"><span className="break-all font-mono text-xs text-muted">{e.ip ?? "—"}</span></Cell>
                <td className="px-3 py-1 text-right max-sm:block max-sm:px-0">
                  {hasChange && (
                    <AdminButton variant="quiet" aria-expanded={expanded} aria-controls={`${uid}-${e.id}`} onClick={() => setOpen(expanded ? null : e.id)}>
                      {expanded ? "hide" : "changes"}
                    </AdminButton>
                  )}
                </td>
              </tr>
              {expanded && (
                <tr id={`${uid}-${e.id}`} className="border-b border-ink/10 bg-white max-sm:block max-sm:rounded-xl max-sm:border max-sm:p-3">
                  <td colSpan={6} className="px-3 py-3 max-sm:block max-sm:p-0"><ChangeDiff before={e.before} after={e.after} /></td>
                </tr>
              )}
            </Fragment>
          );
        })}
      </tbody>
    </table>
  );
}

/** The audit log with its filters in the address, so a filtered view can be linked to (the overview does). */
export function AuditScreen() {
  const params = useSearchParams();
  const router = useRouter();
  const base = useAdminBase();
  const query = params.toString();
  const applied = Object.fromEntries(FILTER_KEYS.map((k) => [k, params.get(k) ?? ""])) as Filters;

  function go(filters: Filters, page = 0) {
    const next = new URLSearchParams();
    FILTER_KEYS.forEach((k) => filters[k].trim() && next.set(k, filters[k].trim()));
    if (page > 0) next.set("page", String(page));
    router.replace(`${base}/audit${next.size ? `?${next}` : ""}`);
  }

  return (
    <div className="space-y-6">
      <PageTitle meta="every admin change, sign-in and record view. nothing here can be edited or removed.">audit log</PageTitle>
      {/* keyed on the address: the form and list start over when it changes (back button, a link, apply) */}
      <AuditFilters key={`f-${query}`} applied={applied} onApply={(f) => go(f)} />
      <AuditResults key={`r-${query}`} query={query} onPage={(p) => go(applied, p)} />
    </div>
  );
}

function AuditFilters({ applied, onApply }: { applied: Filters; onApply: (f: Filters) => void }) {
  const adminFetch = useAdminFetch();
  const [f, setF] = useState(applied);
  const [admins, setAdmins] = useState<AdminAccount[]>([]);
  const set = (k: keyof Filters) => (e: { target: { value: string } }) => setF((prev) => ({ ...prev, [k]: e.target.value }));

  useEffect(() => {
    let live = true;
    // only names for the "who" list; without them the other filters still work
    adminFetch<AdminList>("/api/admin/admins").then((d) => live && setAdmins(d.admins)).catch(() => {});
    return () => { live = false; };
  }, [adminFetch]);

  function submit(e: FormEvent) {
    e.preventDefault();
    onApply(f);
  }

  const label = "block min-w-0 text-xs lowercase text-muted";
  const control = `${adminControl} mt-1`;
  return (
    <form onSubmit={submit} aria-label="filters" className="grid grid-cols-2 items-end gap-3 lg:grid-cols-4">
      <label className={label}>who
        <select value={f.actor} onChange={set("actor")} className={control}>
          <option value="">anyone</option>
          {f.actor && !admins.some((a) => a.id === f.actor) && <option value={f.actor}>{f.actor}</option>}
          {admins.map((a) => <option key={a.id} value={a.id}>{a.email}</option>)}
        </select>
      </label>
      <label className={label}>action
        <select value={f.action} onChange={set("action")} className={control}>
          <option value="">any action</option>
          {f.action && !ACTIONS.includes(f.action) && <option value={f.action}>{words(f.action)}</option>}
          {ACTIONS.map((a) => <option key={a} value={a}>{words(a)}</option>)}
        </select>
      </label>
      <label className={label}>entity
        <select value={f.entity} onChange={set("entity")} className={control}>
          <option value="">anything</option>
          {f.entity && !ENTITIES.includes(f.entity) && <option value={f.entity}>{words(f.entity)}</option>}
          {ENTITIES.map((a) => <option key={a} value={a}>{words(a)}</option>)}
        </select>
      </label>
      <label className={label}>entity id
        <input type="text" value={f.entityId} maxLength={100} onChange={set("entityId")} placeholder="e.g. an order number" className={control} />
      </label>
      <label className={label}>from
        <input type="date" value={f.from} max={f.to || undefined} onChange={set("from")} className={control} />
      </label>
      <label className={label}>to
        <input type="date" value={f.to} min={f.from || undefined} onChange={set("to")} className={control} />
      </label>
      <div className="col-span-2 flex gap-2">
        <button type="submit" className={adminButton("secondary")}>apply filters</button>
        {FILTER_KEYS.some((k) => applied[k]) && (
          <AdminButton variant="quiet" onClick={() => onApply({ actor: "", action: "", entity: "", entityId: "", from: "", to: "" })}>clear</AdminButton>
        )}
      </div>
    </form>
  );
}

function AuditResults({ query, onPage }: { query: string; onPage: (page: number) => void }) {
  const adminFetch = useAdminFetch();
  const [data, setData] = useState<PageResult<AuditEntry> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let live = true;
    adminFetch<PageResult<AuditEntry>>(`/api/admin/audit${query ? `?${query}` : ""}`)
      .then((d) => live && setData(d))
      .catch((e) => live && setError(e instanceof ApiError ? e.detail : "couldn't load the audit log"));
    return () => { live = false; };
  }, [adminFetch, query, attempt]);

  return (
    <div>
      <ListState loading={!data && !error} error={error} onRetry={() => { setError(null); setAttempt((n) => n + 1); }} />
      {data && (
        <>
          <AuditTable rows={data.items} />
          <Pager page={data.page} size={data.size} total={data.total} onPage={onPage} />
        </>
      )}
    </div>
  );
}
