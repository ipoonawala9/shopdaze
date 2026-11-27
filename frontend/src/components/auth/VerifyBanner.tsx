"use client";

import { useState } from "react";
import { ApiError, apiFetch } from "@/lib/api";

export function VerifyBanner() {
  const [state, setState] = useState<"idle" | "sent" | "limited">("idle");
  async function resend() {
    try {
      await apiFetch("/api/auth/resend-verification", { method: "POST" });
      setState("sent");
    } catch (e) {
      setState(e instanceof ApiError && e.status === 429 ? "limited" : "idle");
    }
  }
  return (
    <div className="rounded-2xl bg-blush px-5 py-4 text-sm">
      <p>please confirm your email — we sent you a link. you&apos;ll need this before checking out.</p>
      {state === "idle" && <button type="button" onClick={resend} className="mt-2 underline underline-offset-4">send it again</button>}
      {state === "sent" && <p className="mt-2 text-pink-deep">sent! check your inbox (and spam).</p>}
      {state === "limited" && <p className="mt-2 text-pink-deep">we&apos;ve sent a few already — try again in an hour.</p>}
    </div>
  );
}
