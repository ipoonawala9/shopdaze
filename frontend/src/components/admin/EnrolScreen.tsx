"use client";

import { useRouter } from "next/navigation";
import { type FormEvent, useEffect, useState } from "react";
import { ApiError, apiFetch } from "@/lib/api";
import { useAdminBase } from "@/lib/admin/base";
import type { EnrolStart, TokenInfo } from "@/lib/admin/types";
import { AdminField, FormAlert, adminButton } from "./AdminUi";
import { AuthCard } from "./AuthCard";
import { EnrolForm } from "./EnrolForm";

type Load = { state: "loading" } | { state: "dead"; message: string } | { state: "ready"; info: TokenInfo };

/**
 * An emailed admin link. An invite asks for a name and a new password; a setup link (2-step verification reset) asks
 * for the existing password. Both then enrol the authenticator and show the recovery codes.
 */
export function EnrolScreen({ token }: { token: string }) {
  const router = useRouter();
  const base = useAdminBase();
  const [load, setLoad] = useState<Load>({ state: "loading" });
  const [fullName, setFullName] = useState("");
  const [password, setPassword] = useState("");
  const [errors, setErrors] = useState<{ form?: string; password?: string; fullName?: string }>({});
  const [busy, setBusy] = useState(false);
  const [enrol, setEnrol] = useState<EnrolStart | null>(null);

  useEffect(() => {
    let live = true;
    apiFetch<TokenInfo>(`/api/admin/auth/tokens/${encodeURIComponent(token)}`)
      .then((info) => live && setLoad({ state: "ready", info }))
      .catch((e) => live && setLoad({
        state: "dead",
        message: e instanceof ApiError && (e.status === 404 || e.status === 410)
          ? "this link has expired or was already used. ask another admin to send a new one."
          : "couldn't check this link — refresh to try again",
      }));
    return () => {
      live = false;
    };
  }, [token]);

  if (load.state === "loading") {
    return <AuthCard title="one moment"><div aria-busy="true" className="h-40 animate-pulse rounded-xl bg-ink/5" /></AuthCard>;
  }
  if (load.state === "dead") {
    return <AuthCard title="this link doesn't work"><p role="alert" className="text-sm">{load.message}</p></AuthCard>;
  }

  const invite = load.info.type === "INVITE";

  async function start(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setErrors({});
    try {
      setEnrol(await apiFetch<EnrolStart>("/api/admin/auth/enrol/start", {
        json: invite ? { token, fullName, password } : { token, password },
      }));
    } catch (err) {
      if (err instanceof ApiError) {
        if (err.errors?.fullName) setErrors({ fullName: err.errors.fullName });
        else if (err.status === 400 && /password/i.test(err.detail)) setErrors({ password: err.errors?.password ?? err.detail });
        else setErrors({ form: err.detail });
      } else {
        setErrors({ form: "couldn't reach the shop — try again" });
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthCard
      title={invite ? "join the back room" : "set up 2-step verification again"}
      subtitle={<>for <span className="text-ink">{load.info.email}</span></>}
    >
      {enrol ? (
        <EnrolForm token={token} enrol={enrol} onDone={() => router.replace(base)} />
      ) : (
        <form onSubmit={start} className="space-y-4">
          {invite && (
            <AdminField id="fullName" label="your name" autoComplete="name" required maxLength={200}
              value={fullName} onChange={(e) => setFullName(e.target.value)} error={errors.fullName} />
          )}
          <AdminField id="password" label={invite ? "choose a password" : "your password"} type="password"
            autoComplete={invite ? "new-password" : "current-password"} required maxLength={128}
            value={password} onChange={(e) => setPassword(e.target.value)}
            error={errors.password} hint={invite ? "at least 10 characters" : undefined} />
          <FormAlert message={errors.form ?? null} />
          <button type="submit" disabled={busy} className={adminButton("primary", "w-full")}>{busy ? "one moment…" : "next"}</button>
        </form>
      )}
    </AuthCard>
  );
}
