export function buildPincodes(csvText: string): { files: Record<string, Record<string, [string, string]>>; total: number; dropped: string[] };
