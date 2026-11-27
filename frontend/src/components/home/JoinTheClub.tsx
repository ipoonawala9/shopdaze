"use client";

import { type FormEvent, useState } from "react";
import { ApiError, apiFetch } from "@/lib/api";

export function JoinTheClub({ compact = false }: { compact?: boolean }) {
  const [email, setEmail] = useState("");
  const [state, setState] = useState<"idle" | "sending" | "done" | "error">("idle");
  const [message, setMessage] = useState("");

  async function submit(e: FormEvent) {
    e.preventDefault();
    setState("sending");
    try {
      await apiFetch("/api/newsletter", { json: { email } });
      setState("done");
    } catch (err) {
      setState("error");
      setMessage(err instanceof ApiError && err.status === 400 ? "enter a valid email address" : err instanceof ApiError ? err.detail : "couldn't join right now — try again");
    }
  }

  if (state === "done") return <p className="font-display text-lg lowercase text-pink-deep">you&apos;re in! 💌</p>;

  return (
    <form onSubmit={submit} className="space-y-2" noValidate>
      {!compact && <p className="text-sm lowercase">join the club — first looks at new drops, no spam.</p>}
      <div className="flex gap-2">
        <label htmlFor="club-email" className="sr-only">email address</label>
        <input
          id="club-email" type="email" required autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)}
          placeholder="your email"
          className="min-w-0 flex-1 rounded-full border border-line bg-white px-4 py-2.5 text-sm outline-none focus:border-ink"
        />
        <button type="submit" disabled={state === "sending"} className="rounded-full bg-ink px-5 py-2.5 text-sm lowercase text-cream hover:bg-pink-deep disabled:opacity-60">
          join
        </button>
      </div>
      {state === "error" && <p role="alert" className="text-xs text-pink-deep">{message}</p>}
    </form>
  );
}
