import type { Metadata } from "next";
import { connection } from "next/server";
import { Suspense } from "react";
import { CollectionCard } from "@/components/collections/CollectionCard";
import { BlockSkeleton } from "@/components/ui/Skeletons";
import { serverFetch } from "@/lib/server-api";
import type { Collection } from "@/lib/types";

export const metadata: Metadata = { title: "collections", description: "Every Dazé collection, and what's coming next." };

async function Collections() {
  await connection();
  const collections = await serverFetch<Collection[]>("/api/collections");
  if (!collections.length) return <p className="text-center text-muted">new drops are on their way.</p>;
  const only = collections.length === 1;
  return (
    <ul className={`grid gap-4 sm:gap-6 ${only ? "" : "sm:grid-cols-2"}`}>
      {collections.map((c) => <li key={c.slug}><CollectionCard collection={c} wide={only} /></li>)}
    </ul>
  );
}

export default function CollectionsPage() {
  return (
    <div className="mx-auto max-w-7xl px-4 pt-12 sm:px-6">
      <h1 className="mb-8 text-5xl lowercase sm:text-6xl">collections</h1>
      <Suspense fallback={<BlockSkeleton className="h-96" />}><Collections /></Suspense>
    </div>
  );
}
