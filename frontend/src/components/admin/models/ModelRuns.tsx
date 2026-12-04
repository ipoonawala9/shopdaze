"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError } from "@/lib/api";
import { useAdminFetch } from "@/lib/admin/api";
import { formatWhen } from "@/lib/admin/format";
import type { ModelRun, ModelRunStatus, ModelsOverview } from "@/lib/admin/types";
import { adminButton, FormAlert, PageTitle, Panel } from "../AdminUi";
import { ListState } from "../ListControls";

const OUTCOME: Record<ModelRunStatus, string> = {
  PUBLISHED: "using what shoppers did",
  KEPT: "kept the current suggestions",
  FAILED: "failed — kept the current suggestions",
  SKIPPED: "skipped — nothing new",
  RUNNING: "running…",
};

const percent = (v: number | null) => (v === null ? "—" : `${Math.round(v * 100)}%`);

/**
 * How the shop's suggestions are made, night by night. Each run compares the model learned from shoppers with the
 * one built from product details, on each shopper's most recent piece; the learned one only takes over when it
 * wins and enough shoppers have history.
 */
export function ModelRuns({ pollMs = 3000 }: { pollMs?: number }) {
  const adminFetch = useAdminFetch();
  const [data, setData] = useState<ModelsOverview | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [waitingFor, setWaitingFor] = useState<number | null>(null); // the newest run id when "run now" was pressed
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);

  const load = useCallback(() => adminFetch<ModelsOverview>("/api/admin/models")
    .then((d) => { setData(d); setError(null); return d; })
    .catch((e) => { setError(e instanceof ApiError ? e.detail : "couldn't load the runs"); return null; }), [adminFetch]);

  useEffect(() => {
    load();
  }, [load]);

  // after "run now", look again until a finished run newer than the one we saw shows up
  useEffect(() => {
    if (waitingFor === null) return;
    let live = true;
    const tick = () => {
      load().then((d) => {
        if (!live) return;
        const newest = d?.runs[0];
        if (newest && newest.id !== waitingFor && newest.status !== "RUNNING") setWaitingFor(null);
        else timer.current = setTimeout(tick, pollMs);
      });
    };
    timer.current = setTimeout(tick, pollMs);
    return () => { live = false; if (timer.current) clearTimeout(timer.current); };
  }, [waitingFor, load, pollMs]);

  async function runNow() {
    setActionError(null);
    try {
      await adminFetch<void>("/api/admin/models/run", { method: "POST" });
      setWaitingFor(data?.runs[0]?.id ?? -1);
    } catch (e) {
      setActionError(e instanceof ApiError ? e.detail : "couldn't start a run — try again");
    }
  }

  const latest = data?.runs[0];
  return (
    <div className="space-y-6">
      <PageTitle meta="every night at 3:15 am, the shop relearns what to suggest under each piece and on the home page."
        actions={<button type="button" onClick={runNow} disabled={waitingFor !== null || !data} className={adminButton("secondary")}>
          {waitingFor !== null ? "running…" : "run now"}
        </button>}>
        suggestions
      </PageTitle>
      <FormAlert message={actionError} />
      <ListState loading={!data && !error} error={error} />
      {data && (latest ? (
        <>
          <Latest run={latest} needed={data.minEligibleActors} />
          <History runs={data.runs} />
        </>
      ) : <p className="text-sm text-muted">no runs yet — the first one happens tonight, or press run now.</p>)}
    </div>
  );
}

function Latest({ run, needed }: { run: ModelRun; needed: number }) {
  const eligible = run.eligibleActors;
  return (
    <section aria-labelledby="latest-run" className="rounded-xl border border-ink/10 bg-white/70 p-4 sm:p-6">
      <h2 id="latest-run" className="text-xs font-semibold uppercase tracking-[0.16em] text-ink/60">latest run</h2>
      <p className="mt-3 text-2xl font-semibold lowercase leading-tight">{OUTCOME[run.status]}</p>
      <p className="mt-1 text-sm text-muted">{formatWhen(run.finishedAt ?? run.startedAt)}{run.note ? ` · ${run.note}` : ""}</p>
      <dl className="mt-5 grid grid-cols-2 gap-4 sm:grid-cols-4">
        <Stat label="shoppers with 3+ pieces" value={eligible === null ? "—" : `${eligible} of ${needed}`}
          bar={eligible === null ? null : Math.min(1, eligible / needed)} />
        <Stat label="learned: right in top 4" value={percent(run.recallLearned)} hint={`precision ${percent(run.precisionLearned)}`} />
        <Stat label="product details: right in top 4" value={percent(run.recallBaseline)} hint={`precision ${percent(run.precisionBaseline)}`} />
        <Stat label="baskets counted" value={run.baskets === null ? "—" : String(run.baskets)} hint="orders and bag-adding days" />
      </dl>
    </section>
  );
}

function Stat({ label, value, hint, bar }: { label: string; value: string; hint?: string; bar?: number | null }) {
  return (
    <div>
      <dt className="text-xs lowercase text-muted">{label}</dt>
      <dd className="mt-1 text-xl font-semibold tabular-nums">{value}</dd>
      {hint && <dd className="text-xs text-muted">{hint}</dd>}
      {bar != null && (
        <dd aria-hidden="true" className="mt-2 h-1 rounded-full bg-ink/10">
          <span className="block h-1 rounded-full bg-pink-deep" style={{ width: `${Math.round(bar * 100)}%` }} />
        </dd>
      )}
    </div>
  );
}

function History({ runs }: { runs: ModelRun[] }) {
  return (
    <Panel title="recent runs" id="model-runs">
      <table aria-label="recent runs" className="w-full text-sm">
        <thead className="hidden text-left text-xs lowercase text-muted sm:table-header-group">
          <tr><th className="py-2 font-normal">when</th><th className="font-normal">outcome</th><th className="font-normal">learned (top 4)</th>
            <th className="font-normal">product details (top 4)</th><th className="font-normal">note</th></tr>
        </thead>
        <tbody className="divide-y divide-ink/10">
          {runs.map((r) => (
            <tr key={r.id} className="grid grid-cols-2 gap-x-3 py-2 sm:table-row">
              <td className="sm:py-2">{formatWhen(r.startedAt)}</td>
              <td className="text-right lowercase sm:text-left">{r.status.toLowerCase()}</td>
              <td className="text-muted sm:text-ink"><span className="sm:hidden">learned </span>{percent(r.recallLearned)}</td>
              <td className="text-right text-muted sm:text-left sm:text-ink"><span className="sm:hidden">details </span>{percent(r.recallBaseline)}</td>
              <td className="col-span-2 text-xs text-muted">{r.note ?? ""}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </Panel>
  );
}
