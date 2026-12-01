"use client";

import { type FormEvent, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import { formatWhen } from "@/lib/admin/format";
import type { NoteView } from "@/lib/admin/types";
import { adminButton, adminControl } from "../AdminUi";

const MAX = 1000;

/** Private notes on an order, oldest first. Only admins see them. */
export function NotesPanel({ number, initialNotes }: { number: string; initialNotes: NoteView[] }) {
  const adminFetch = useAdminFetch();
  const [notes, setNotes] = useState(initialNotes);
  const [body, setBody] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function add(e: FormEvent) {
    e.preventDefault();
    if (!body.trim() || busy) return;
    setBusy(true);
    setError(null);
    try {
      const note = await adminFetch<NoteView>(`/api/admin/orders/${encodeURIComponent(number)}/notes`, { json: { body: body.trim() } });
      setNotes((n) => [...n, note]);
      setBody("");
    } catch (err) {
      setError(err instanceof ApiError ? err.detail : "couldn't add the note — try again");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="space-y-4 text-sm">
      {notes.length === 0 ? <p className="text-muted">no notes yet</p> : (
        <ul className="space-y-3">
          {notes.map((n, i) => (
            <li key={`${n.createdAt}-${i}`} className="rounded-lg bg-[#fbf1ea] px-3 py-2.5">
              <p className="whitespace-pre-line">{n.body}</p>
              <p className="mt-1 text-xs text-muted">{n.authorName} · {formatWhen(n.createdAt)}</p>
            </li>
          ))}
        </ul>
      )}
      <form onSubmit={add} className="space-y-2">
        <label htmlFor={`note-${number}`} className="sr-only">new note</label>
        <textarea id={`note-${number}`} rows={2} maxLength={MAX} value={body} onChange={(e) => setBody(e.target.value)}
          placeholder="add a note — e.g. customer asked for gift wrap" className={`${adminControl} min-h-16`} />
        {error && <p role="alert" className="text-xs text-pink-deep">{error}</p>}
        <button type="submit" disabled={busy || !body.trim()} className={adminButton("secondary")}>{busy ? "adding…" : "add note"}</button>
      </form>
    </div>
  );
}
