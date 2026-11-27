import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { Suspense } from "react";
import { Markdown } from "@/components/content/Markdown";
import { BlockSkeleton } from "@/components/ui/Skeletons";
import { NotFoundError, serverFetch } from "@/lib/server-api";
import type { SiteContent } from "@/lib/types";

const POLICY_KEYS = new Set(["privacy", "returns-exchanges", "shipping", "terms"]);
type Props = { params: Promise<{ slug: string }> };

async function load(slug: string) {
  if (!POLICY_KEYS.has(slug)) return null;
  try {
    return await serverFetch<SiteContent>(`/api/content/${slug}`);
  } catch (e) {
    if (e instanceof NotFoundError) return null;
    throw e;
  }
}

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const c = await load((await params).slug);
  return { title: c?.title ?? "not found" };
}

async function PolicyView({ params }: Props) {
  const content = await load((await params).slug);
  if (!content) notFound();
  return (
    <>
      <h1 className="text-4xl lowercase sm:text-5xl">{content.title}</h1>
      <Markdown>{content.bodyMarkdown}</Markdown>
    </>
  );
}

export default function PolicyPage(props: Props) {
  return (
    <article className="mx-auto max-w-2xl px-4 pt-12 sm:px-6">
      <Suspense fallback={<BlockSkeleton className="h-96" />}>
        <PolicyView {...props} />
      </Suspense>
    </article>
  );
}
