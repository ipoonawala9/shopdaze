"use client";

import { usePathname, useRouter } from "next/navigation";
import { type ReactNode, useEffect } from "react";
import { safeNext } from "@/lib/auth";
import { BlockSkeleton } from "@/components/ui/Skeletons";
import { useAuth } from "./AuthProvider";

export function RequireAuth({ children }: { children: ReactNode }) {
  const { me, loading } = useAuth();
  const router = useRouter();
  const pathname = usePathname();

  useEffect(() => {
    if (!loading && !me) router.replace(`/login?next=${encodeURIComponent(safeNext(pathname))}`);
  }, [loading, me, pathname, router]);

  if (loading || !me) return <BlockSkeleton className="h-80" />;
  return <>{children}</>;
}
