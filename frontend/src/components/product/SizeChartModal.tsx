"use client";

import { useState } from "react";
import { Modal } from "@/components/ui/Modal";
import { SIZE_CHART, toCm } from "@/lib/size-chart";

export function SizeChartButton() {
  const [open, setOpen] = useState(false);
  const [unit, setUnit] = useState<"in" | "cm">("in");
  const v = (n: number) => (unit === "in" ? n : toCm(n));
  return (
    <>
      <button type="button" onClick={() => setOpen(true)} className="text-sm lowercase underline underline-offset-4 hover:text-pink-deep">
        size chart
      </button>
      <Modal open={open} onClose={() => setOpen(false)} title="size chart">
        <div className="mb-4 inline-flex rounded-full border border-line p-1 text-sm" role="group" aria-label="units">
          {(["in", "cm"] as const).map((u) => (
            <button key={u} type="button" aria-pressed={unit === u} onClick={() => setUnit(u)}
              className={`rounded-full px-4 py-1.5 ${unit === u ? "bg-ink text-cream" : ""}`}>
              {u === "in" ? "inches" : "cm"}
            </button>
          ))}
        </div>
        <table className="w-full text-left text-sm">
          <thead className="text-muted">
            <tr className="border-b border-line"><th className="py-2 font-medium">size</th><th className="font-medium">bust</th><th className="font-medium">waist</th><th className="font-medium">hips</th></tr>
          </thead>
          <tbody>
            {SIZE_CHART.map((row) => (
              <tr key={row.size} className="border-b border-line/60">
                <td className="py-3 font-medium">{row.size}</td><td>{v(row.bust)}</td><td>{v(row.waist)}</td><td>{v(row.hips)}</td>
              </tr>
            ))}
          </tbody>
        </table>
        <p className="mt-4 text-xs text-muted">body measurements. between sizes? size up for a relaxed fit.</p>
      </Modal>
    </>
  );
}
