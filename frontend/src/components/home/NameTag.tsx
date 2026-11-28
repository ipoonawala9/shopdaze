"use client";

import { AnimatePresence, motion, useReducedMotion } from "framer-motion";
import { useEffect, useState } from "react";
import { PaperTag } from "@/components/brand/PaperTag";

const NAMES = ["riya", "ananya", "meher", "zoya", "tara", "you"];

/**
 * The brand's signature on the home hero: every parcel is packed with the customer's name. The
 * paper tag swings in and cycles through names. Static ("packed for you") for reduced motion.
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
        <path d="M5 2 C 30 30, 55 10, 62 62" fill="none" stroke="currentColor" strokeWidth="1.5" />
      </svg>
      <motion.div
        initial={reduce ? false : { rotate: -6, y: -10, opacity: 0 }}
        animate={{ rotate: 0, y: 0, opacity: 1 }}
        transition={{ type: "spring", stiffness: 90, damping: 12, delay: 0.5 }}
        className="origin-top-left"
      >
        <PaperTag
          nameSlot={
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
          }
        />
      </motion.div>
    </div>
  );
}
