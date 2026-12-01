"use client";

import { useState } from "react";
import { AdminButton, adminButton } from "./AdminUi";

/** The 10 one-time recovery codes, shown once: copy, download, and confirm they're saved before moving on. */
export function RecoveryCodes({ codes, onContinue, continueLabel = "continue" }: { codes: string[]; onContinue: () => void; continueLabel?: string }) {
  const [saved, setSaved] = useState(false);
  const [copied, setCopied] = useState(false);
  const text = codes.join("\n");

  async function copy() {
    try {
      await navigator.clipboard.writeText(text);
      setCopied(true);
    } catch {
      setCopied(false);
    }
  }

  function download() {
    const url = URL.createObjectURL(new Blob([`dazé admin recovery codes\neach code works once.\n\n${text}\n`], { type: "text/plain" }));
    const a = document.createElement("a");
    a.href = url;
    a.download = "daze-admin-recovery-codes.txt";
    a.click();
    URL.revokeObjectURL(url);
  }

  return (
    <div>
      <h2 className="font-sans text-base font-semibold lowercase">your recovery codes</h2>
      <p className="mt-1 text-sm text-muted">if you lose your phone, each of these signs you in once. this is the only time they&apos;re shown.</p>
      <ol className="mt-4 grid grid-cols-2 gap-x-4 gap-y-1.5 rounded-xl border border-ink/10 bg-white p-4 font-mono text-sm tabular-nums">
        {codes.map((c) => <li key={c}>{c}</li>)}
      </ol>
      <div className="mt-3 flex flex-wrap gap-2">
        <AdminButton variant="secondary" onClick={copy}>{copied ? "copied" : "copy all"}</AdminButton>
        <AdminButton variant="secondary" onClick={download}>download as .txt</AdminButton>
      </div>
      <label className="mt-5 flex items-start gap-2.5 text-sm">
        <input type="checkbox" checked={saved} onChange={(e) => setSaved(e.target.checked)} className="mt-0.5 h-4 w-4 accent-pink-deep" />
        <span>i&apos;ve saved these somewhere safe</span>
      </label>
      <button type="button" disabled={!saved} onClick={onContinue} className={adminButton("primary", "mt-4 w-full")}>{continueLabel}</button>
    </div>
  );
}
