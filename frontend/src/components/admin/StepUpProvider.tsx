"use client";

import { createContext, type ReactNode, useCallback, useContext, useMemo, useRef, useState } from "react";
import { StepUpDialog } from "./StepUpDialog";

type StepUp = { request: () => Promise<boolean> };

const StepUpContext = createContext<StepUp | null>(null);

/**
 * Owns the one step-up dialog. `request()` opens it and resolves true once the password or code is accepted, false if
 * cancelled. Requests made while it's open share the same answer.
 */
export function StepUpProvider({ children }: { children: ReactNode }) {
  const [open, setOpen] = useState(false);
  const pending = useRef<{ promise: Promise<boolean>; resolve: (ok: boolean) => void } | null>(null);

  const request = useCallback(() => {
    if (pending.current) return pending.current.promise;
    let resolve: (ok: boolean) => void = () => {};
    const promise = new Promise<boolean>((r) => {
      resolve = r;
    });
    pending.current = { promise, resolve };
    setOpen(true);
    return promise;
  }, []);

  const done = useCallback((ok: boolean) => {
    const current = pending.current;
    pending.current = null;
    setOpen(false);
    current?.resolve(ok);
  }, []);

  const value = useMemo(() => ({ request }), [request]);
  return (
    <StepUpContext.Provider value={value}>
      {children}
      {open && <StepUpDialog onDone={done} />}
    </StepUpContext.Provider>
  );
}

export function useStepUp(): StepUp {
  const ctx = useContext(StepUpContext);
  if (!ctx) throw new Error("useStepUp needs a StepUpProvider");
  return ctx;
}
