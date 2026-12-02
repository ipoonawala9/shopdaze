import type { Metadata } from "next";
import { Suspense } from "react";
import { PageScreen } from "@/components/admin/content/ContentScreens";

export const metadata: Metadata = { title: "page" };

type Props = { params: Promise<{ key: string }> };

async function Content({ params }: Props) {
  const { key } = await params;
  return <PageScreen pageKey={key} />;
}

export default function ContentPage(props: Props) {
  return (
    <Suspense fallback={<div aria-busy="true" className="h-64 animate-pulse rounded-xl bg-ink/5" />}>
      <Content {...props} />
    </Suspense>
  );
}
