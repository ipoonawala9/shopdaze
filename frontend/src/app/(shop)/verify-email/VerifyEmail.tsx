"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { useAuth } from "@/components/auth/AuthProvider";
import { apiFetch } from "@/lib/api";

export function VerifyEmail() {
  const token = useSearchParams().get("token") ?? "";
  const { me, refresh } = useAuth();
  const [state, setState] = useState<"working" | "done" | "failed">(token ? "working" : "failed");
  const started = useRef(false);

  useEffect(() => {
    if (!token || started.current) return; // run once, even under React strict mode
    started.current = true;
    apiFetch("/api/auth/verify-email", { json: { token } })
      .then(() => { setState("done"); void refresh(); })
      .catch(() => setState("failed"));
  }, [token, refresh]);

  if (state === "working") return <p className="text-center">confirming your email…</p>;
  if (state === "done") {
    return (
      <div className="space-y-4 text-center">
        <p>your email is confirmed ✿</p>
        <Link href="/shop" className="inline-block rounded-full bg-ink px-6 py-3 text-sm lowercase text-cream">start shopping</Link>
      </div>
    );
  }
  return (
    <div className="space-y-3 text-center">
      <p>this link is invalid or has expired.</p>
      {me ? <Link href="/account" className="text-sm underline">send a new link from your account</Link> : <Link href="/login" className="text-sm underline">log in to get a new link</Link>}
    </div>
  );
}
