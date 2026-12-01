import type { ReactNode } from "react";

export type Column<T> = {
  key: string;
  header: string;
  cell: (row: T) => ReactNode;
  /** Right-aligned with tabular figures: money, stock, counts. */
  numeric?: boolean;
  /** Shown as the card's heading below 640 px instead of as a labelled line. */
  primary?: boolean;
  className?: string;
};

/**
 * A plain table from 640 px; below that each row becomes a stacked card with each cell labelled by its header. One set of
 * DOM nodes for both, so nothing is rendered twice.
 */
export function DataTable<T>({ columns, rows, rowKey, empty = "nothing here yet", caption }: {
  columns: Column<T>[];
  rows: T[];
  rowKey: (row: T) => string;
  empty?: ReactNode;
  caption?: string;
}) {
  if (rows.length === 0) {
    return <p className="rounded-xl border border-dashed border-ink/15 px-4 py-10 text-center text-sm text-muted">{empty}</p>;
  }
  return (
    <table className="w-full border-collapse text-sm max-sm:block">
      {caption && <caption className="sr-only">{caption}</caption>}
      <thead className="max-sm:sr-only">
        <tr className="border-b border-ink/10">
          {columns.map((c) => (
            <th key={c.key} scope="col" className={`px-3 py-2 text-left text-xs font-medium lowercase text-muted ${c.numeric ? "text-right" : ""}`}>{c.header}</th>
          ))}
        </tr>
      </thead>
      <tbody className="max-sm:block max-sm:space-y-3">
        {rows.map((row) => (
          <tr key={rowKey(row)} className="border-b border-ink/10 align-middle last:border-b-0 hover:bg-white/50 max-sm:block max-sm:rounded-xl max-sm:border max-sm:bg-white/70 max-sm:p-3 max-sm:last:border-b">
            {columns.map((c) => (
              <td key={c.key} data-label={c.header}
                className={`px-3 py-3 max-sm:flex max-sm:items-baseline max-sm:justify-between max-sm:gap-4 max-sm:px-0 max-sm:py-1 ${
                  c.primary ? "max-sm:pb-2 max-sm:text-base max-sm:font-medium" : "max-sm:before:text-xs max-sm:before:lowercase max-sm:before:text-muted max-sm:before:content-[attr(data-label)]"} ${
                  c.numeric ? "text-right tabular-nums" : ""} ${c.className ?? ""}`}>
                {c.cell(row)}
              </td>
            ))}
          </tr>
        ))}
      </tbody>
    </table>
  );
}
