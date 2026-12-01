import type { Metadata } from "next";
import { TrackForm } from "./TrackForm";

export const metadata: Metadata = { title: "track your order" };

export default function TrackPage() {
  return (
    <div className="mx-auto max-w-3xl px-4 pt-12 pb-20 sm:px-6">
      <h1 className="text-5xl lowercase">track your order</h1>
      <p className="mt-3 text-muted">enter your order number and the email you used at checkout.</p>
      <div className="mt-10">
        <TrackForm />
      </div>
    </div>
  );
}
