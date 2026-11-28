"use client";

import { PaperTag } from "@/components/brand/PaperTag";
import { Field } from "@/components/ui/Field";

/** What we'll write on the parcel, previewed on the same paper tag as the home page. */
export function PackagingStep({ value, onChange }: { value: string; onChange(v: string): void }) {
  return (
    <div className="grid items-center gap-8 sm:grid-cols-[1fr_auto]">
      <Field
        id="packaging-name"
        label="name for your packaging"
        maxLength={40}
        value={value}
        onChange={(e) => onChange(e.target.value)}
        hint="we write this on your parcel — a nickname is perfect too."
      />
      <PaperTag name={value.trim() || "you"} className="mx-auto sm:mr-6" />
    </div>
  );
}
