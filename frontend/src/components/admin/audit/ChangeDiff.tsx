export type FieldChange = { field: string; before: unknown; after: unknown; hadBefore: boolean; hasAfter: boolean };

const isPlainObject = (v: unknown): v is Record<string, unknown> => typeof v === "object" && v !== null && !Array.isArray(v);

/** Nested objects become dotted paths ("seo.title"); arrays and plain values are leaves. */
function flatten(value: unknown, prefix = "", out = new Map<string, unknown>()): Map<string, unknown> {
  if (isPlainObject(value)) {
    for (const [k, v] of Object.entries(value)) flatten(v, prefix ? `${prefix}.${k}` : k, out);
  } else if (value !== undefined && !(prefix === "" && value === null)) {
    out.set(prefix || "value", value);
  }
  return out;
}

const same = (a: unknown, b: unknown) => JSON.stringify(a) === JSON.stringify(b);

/** Every field whose value differs between `before` and `after`, in the order they first appear. */
export function changedFields(before: unknown, after: unknown): FieldChange[] {
  const b = flatten(before);
  const a = flatten(after);
  const fields = [...b.keys(), ...[...a.keys()].filter((k) => !b.has(k))];
  return fields
    .filter((f) => b.has(f) !== a.has(f) || !same(b.get(f), a.get(f)))
    .map((f) => ({ field: f, before: b.get(f), after: a.get(f), hadBefore: b.has(f), hasAfter: a.has(f) }));
}

function Value({ present, value }: { present: boolean; value: unknown }) {
  if (!present) return <span className="text-ink/30">—</span>;
  if (value === null || value === "") return <span className="italic text-muted">empty</span>;
  const text = typeof value === "string" ? value : JSON.stringify(value);
  return <span className="block max-h-40 overflow-y-auto whitespace-pre-wrap break-words font-mono text-xs">{text}</span>;
}

/** One audit row's change, field by field: before → after. Unchanged fields are left out. */
export function ChangeDiff({ before, after }: { before: unknown; after: unknown }) {
  const changes = changedFields(before, after);
  if (changes.length === 0) return <p className="text-sm text-muted">no fields changed</p>;
  return (
    <table className="w-full table-fixed border-collapse text-sm">
      <thead className="max-sm:sr-only">
        <tr className="text-left text-xs lowercase text-muted">
          <th scope="col" className="w-1/4 py-1.5 pr-3 font-medium">field</th>
          <th scope="col" className="py-1.5 pr-3 font-medium">before</th>
          <th scope="col" className="w-6 py-1.5" aria-hidden="true" />
          <th scope="col" className="py-1.5 font-medium">after</th>
        </tr>
      </thead>
      <tbody>
        {changes.map((c) => (
          <tr key={c.field} className="border-t border-ink/10 align-top max-sm:grid max-sm:grid-cols-[minmax(0,1fr)_auto_minmax(0,1fr)] max-sm:gap-x-2 max-sm:py-2">
            <th scope="row" className="break-words py-2 pr-3 text-left font-mono text-xs font-medium max-sm:col-span-3 max-sm:py-0 max-sm:pb-1">{c.field}</th>
            <td className="py-2 pr-3 text-ink/60 line-through decoration-ink/20 max-sm:py-0"><Value present={c.hadBefore} value={c.before} /></td>
            <td aria-hidden="true" className="py-2 text-ink/30 max-sm:py-0">→</td>
            <td className="py-2 max-sm:py-0"><Value present={c.hasAfter} value={c.after} /></td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
