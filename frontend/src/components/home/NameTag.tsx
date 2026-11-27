"use client";

import { AnimatePresence, motion, useReducedMotion } from "framer-motion";
import { useEffect, useState } from "react";

const NAMES = ["riya", "ananya", "meher", "zoya", "tara", "you"];

/**
 * The brand's signature: every parcel is packed with the customer's name. A paper gift tag,
 * tied on with string, that cycles through names. Static ("packed for you") for reduced motion.
 */
export function NameTag({ className = "" }: { className?: string }) {
  const reduce = useReducedMotion();
  const [i, setI] = useState(NAMES.length - 1);

  useEffect(() => {
    if (reduce) return;
    const id = setInterval(() => setI((n) => (n + 1) % NAMES.length), 2400);
    return () => clearInterval(id);
  }, [reduce]);

  const name = reduce ? "you" : NAMES[i];

  return (
    <div className={`pointer-events-none select-none ${className}`} aria-label="every order is packed with your name" role="img">
      <svg aria-hidden="true" width="90" height="70" viewBox="0 0 90 70" className="absolute -top-14 left-6 text-cream/90">
        <path d="M5 2 C 30 30, 55 10, 62 62" fill="none" stroke="currentColor" strokeWidth="1.5" strokeDasharray="1 0" />
      </svg>
      <motion.div
        initial={reduce ? false : { rotate: -14, y: -10, opacity: 0 }}
        animate={{ rotate: -8, y: 0, opacity: 1 }}
        transition={{ type: "spring", stiffness: 90, damping: 12, delay: 0.5 }}
        className="relative w-52 origin-top-left rounded-[10px] bg-cream px-5 pb-5 pt-7 shadow-[0_18px_40px_-12px_rgba(31,26,28,0.45)] [clip-path:polygon(18%_0,82%_0,100%_14%,100%_100%,0_100%,0_14%)]"
      >
        <span className="absolute left-1/2 top-2.5 h-3 w-3 -translate-x-1/2 rounded-full border-2 border-pink/70 bg-blush" />
        <p className="text-[10px] uppercase tracking-[0.2em] text-muted">packed for</p>
        <div className="relative h-14">
          <AnimatePresence mode="wait">
            <motion.p
              key={name}
              initial={reduce ? false : { opacity: 0, y: 8, filter: "blur(4px)" }}
              animate={{ opacity: 1, y: 0, filter: "blur(0px)" }}
              exit={{ opacity: 0, y: -8, filter: "blur(4px)" }}
              transition={{ duration: 0.45 }}
              className="absolute inset-0 font-script text-5xl leading-[1.3] text-pink-deep"
            >
              {name}
            </motion.p>
          </AnimatePresence>
        </div>
        <p className="mt-1 border-t border-dashed border-line pt-2 text-[10px] lowercase text-muted">with love, dazé</p>
      </motion.div>
    </div>
  );
}
