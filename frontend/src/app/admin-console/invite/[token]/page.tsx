import type { Metadata } from "next";
import { Suspense } from "react";
import { AuthCard } from "@/components/admin/AuthCard";
import { EnrolScreen } from "@/components/admin/EnrolScreen";

export const metadata: Metadata = { title: "join the team" };

type Props = { params: Promise<{ token: string }> };

async function Invite({ params }: Props) {
  const { token } = await params;
  return <EnrolScreen token={token} />;
}

export default function InvitePage(props: Props) {
  return (
    <Suspense fallback={<AuthCard title="one moment"><div aria-busy="true" className="h-40 animate-pulse rounded-xl bg-ink/5" /></AuthCard>}>
      <Invite {...props} />
    </Suspense>
  );
}
