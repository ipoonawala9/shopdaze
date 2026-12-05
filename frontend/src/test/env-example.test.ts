import { readdirSync, readFileSync, statSync } from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

const root = path.resolve(__dirname, "../..");

function sources(dir: string): string[] {
  return readdirSync(dir).flatMap((name) => {
    const full = path.join(dir, name);
    if (statSync(full).isDirectory()) return sources(full);
    return /\.(ts|tsx)$/.test(name) && !/\.test\.tsx?$/.test(name) ? [full] : [];
  });
}

describe(".env.example", () => {
  it("documentsEveryVariableTheStorefrontReads", () => {
    const files = [...sources(path.join(root, "src")), ...readdirSync(root).filter((f) => /\.ts$/.test(f)).map((f) => path.join(root, f))];
    const read = new Set<string>();
    for (const f of files) {
      for (const m of readFileSync(f, "utf8").matchAll(/process\.env\.([A-Z][A-Z0-9_]*)/g)) read.add(m[1]);
    }
    for (const builtIn of ["NODE_ENV", "CI"]) read.delete(builtIn);
    expect(read.size).toBeGreaterThan(0);
    const example = readFileSync(path.join(root, "../.env.example"), "utf8");
    const missing = [...read].filter((name) => !new RegExp(`^${name}=`, "m").test(example)).sort();
    expect(missing).toEqual([]);
  });
});
