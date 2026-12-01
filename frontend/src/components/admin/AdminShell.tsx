"use client";

import Image from "next/image";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { type ReactNode, useCallback, useRef, useState } from "react";
import { CloseIcon, MenuIcon } from "@/components/ui/Icons";
import { useFocusTrap } from "@/components/ui/useFocusTrap";
import { apiFetch } from "@/lib/api";
import { useAdminBase } from "@/lib/admin/base";
import { AdminNav } from "./AdminNav";
import { RequireAdmin, useAdminMe } from "./RequireAdmin";

const AUTH_PAGES = new Set(["login", "verify", "invite", "setup"]);

/** Sign-in screens stand alone; everything else needs a signed-in admin and gets the shell. */
export function AdminFrame({ children }: { children: ReactNode }) {
  const base = useAdminBase();
  const pathname = usePathname() ?? "";
  const rest = pathname.startsWith(base) ? pathname.slice(base.length) : pathname.replace(/^\/admin-console/, "");
  const section = rest.split("/")[1] ?? "";
  if (AUTH_PAGES.has(section)) return <>{children}</>;
  return (
    <RequireAdmin fallback={<ShellLoading />}>
      <AdminShell>{children}</AdminShell>
    </RequireAdmin>
  );
}

function Brand({ onNavigate }: { onNavigate?: () => void }) {
  const base = useAdminBase();
  return (
    <Link href={base} onClick={onNavigate} className="flex items-end gap-2.5" aria-label="dazé admin, overview">
      <Image src="/brand/logo.webp" alt="" width={132} height={80} className="h-auto w-[72px]" />
      <span className="mb-0.5 border-l border-ink/15 pl-2.5 text-[11px] uppercase tracking-[0.2em] text-muted">back room</span>
    </Link>
  );
}

function Account() {
  const { me } = useAdminMe();
  const base = useAdminBase();
  const [busy, setBusy] = useState(false);

  async function signOut() {
    setBusy(true);
    try {
      await apiFetch<void>("/api/admin/auth/logout", { method: "POST" });
    } finally {
      // A full page load, so nothing from the session stays in memory.
      window.location.assign(new URL(`${base}/login`, window.location.origin).href);
    }
  }

  return (
    <div className="border-t border-ink/10 pt-4">
      <p className="truncate text-sm font-medium">{me.fullName}</p>
      <p className="truncate text-xs text-muted">{me.email}</p>
      <button type="button" onClick={signOut} disabled={busy} className="mt-2 text-sm lowercase text-ink/70 underline-offset-4 hover:text-ink hover:underline">
        {busy ? "signing out…" : "sign out"}
      </button>
    </div>
  );
}

function Sidebar({ onNavigate }: { onNavigate?: () => void }) {
  return (
    <div className="flex h-full flex-col gap-8 px-6 py-6">
      <Brand onNavigate={onNavigate} />
      <div className="flex-1 overflow-y-auto pl-3 -ml-3">
        <AdminNav onNavigate={onNavigate} />
      </div>
      <Account />
    </div>
  );
}

/** Sidebar from 1024 px; below that a top bar with a menu button that opens the same sidebar as a drawer. */
export function AdminShell({ children }: { children: ReactNode }) {
  const [open, setOpen] = useState(false);
  const drawer = useRef<HTMLDivElement>(null);
  const close = useCallback(() => setOpen(false), []);
  useFocusTrap(drawer, open, close);

  return (
    <div className="min-h-dvh bg-cream lg:grid lg:grid-cols-[248px_minmax(0,1fr)]">
      <aside className="sticky top-0 hidden h-dvh border-r border-ink/10 bg-[#fbf1ea] lg:block">
        <Sidebar />
      </aside>

      <header className="sticky top-0 z-30 flex h-14 items-center justify-between border-b border-ink/10 bg-cream/95 px-4 backdrop-blur lg:hidden">
        <Brand />
        <button type="button" onClick={() => setOpen(true)} aria-expanded={open} aria-controls="admin-drawer"
          className="-mr-2 inline-flex items-center gap-1.5 rounded-lg px-2 py-2 text-sm lowercase hover:bg-ink/5">
          <MenuIcon aria-hidden="true" className="h-5 w-5" /> menu
        </button>
      </header>

      {open && (
        <div className="fixed inset-0 z-40 lg:hidden">
          <div className="absolute inset-0 bg-ink/30" onClick={close} aria-hidden="true" />
          <div ref={drawer} id="admin-drawer" role="dialog" aria-modal="true" aria-label="console menu" tabIndex={-1}
            className="absolute inset-y-0 left-0 w-[min(84vw,300px)] bg-[#fbf1ea] shadow-2xl">
            <button type="button" onClick={close} aria-label="close menu" className="absolute right-3 top-4 rounded-lg p-2 hover:bg-ink/5">
              <CloseIcon aria-hidden="true" className="h-5 w-5" />
            </button>
            <Sidebar onNavigate={close} />
          </div>
        </div>
      )}

      <main id="main" className="min-w-0 px-4 pb-16 pt-6 sm:px-6 lg:px-10 lg:pt-10">
        <div className="mx-auto max-w-6xl">{children}</div>
      </main>
    </div>
  );
}

function ShellLoading() {
  return (
    <div aria-busy="true" className="min-h-dvh bg-cream lg:grid lg:grid-cols-[248px_minmax(0,1fr)]">
      <div className="hidden border-r border-ink/10 bg-[#fbf1ea] lg:block" />
      <div className="px-4 pt-10 sm:px-6 lg:px-10">
        <div className="h-8 w-48 animate-pulse rounded-lg bg-ink/5" />
        <div className="mt-6 h-64 animate-pulse rounded-xl bg-ink/5" />
      </div>
    </div>
  );
}
