import { createHmac } from "node:crypto";

const ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
const STEP_MS = 30_000;

function base32Decode(input: string): Buffer {
  const clean = input.replace(/[\s=]/g, "").toUpperCase();
  let bits = 0;
  let value = 0;
  const out: number[] = [];
  for (const ch of clean) {
    const idx = ALPHABET.indexOf(ch);
    if (idx < 0) throw new Error(`not base32: ${ch}`);
    value = (value << 5) | idx;
    bits += 5;
    if (bits >= 8) {
      out.push((value >>> (bits - 8)) & 0xff);
      bits -= 8;
    }
  }
  return Buffer.from(out);
}

/** The 30-second step a moment falls in. */
export const stepOf = (at: number) => Math.floor(at / STEP_MS);

/** RFC 6238 (SHA-1, 6 digits, 30 s) for the authenticator secret shown on the enrolment screen. */
export function totp(base32Secret: string, at: number = Date.now()): string {
  const counter = Buffer.alloc(8);
  counter.writeBigUInt64BE(BigInt(stepOf(at)));
  const mac = createHmac("sha1", base32Decode(base32Secret)).update(counter).digest();
  const offset = mac[mac.length - 1] & 0x0f;
  const bin = ((mac[offset] & 0x7f) << 24) | (mac[offset + 1] << 16) | (mac[offset + 2] << 8) | mac[offset + 3];
  return String(bin % 1_000_000).padStart(6, "0");
}

/**
 * A code for a step not in `usedSteps`, waiting for the next step when the current one was used (the API never accepts
 * a code twice). Records the step it used.
 */
export async function nextTotp(secret: string, usedSteps: Set<number>): Promise<string> {
  for (;;) {
    const now = Date.now();
    const step = stepOf(now);
    if (!usedSteps.has(step)) {
      usedSteps.add(step);
      return totp(secret, now);
    }
    await new Promise((r) => setTimeout(r, (step + 1) * STEP_MS - now + 250));
  }
}
