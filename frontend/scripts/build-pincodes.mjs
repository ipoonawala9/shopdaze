// Turns the All India Pincode Directory (Department of Posts, data.gov.in) into small files the address form reads.
// usage: node scripts/build-pincodes.mjs <directory.csv> public/pincodes      See docs/pincodes.md.
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import path from "node:path";
import { pathToFileURL } from "node:url";

const STATES = [
  "Andhra Pradesh", "Arunachal Pradesh", "Assam", "Bihar", "Chhattisgarh", "Goa", "Gujarat", "Haryana",
  "Himachal Pradesh", "Jharkhand", "Karnataka", "Kerala", "Madhya Pradesh", "Maharashtra", "Manipur",
  "Meghalaya", "Mizoram", "Nagaland", "Odisha", "Punjab", "Rajasthan", "Sikkim", "Tamil Nadu", "Telangana",
  "Tripura", "Uttar Pradesh", "Uttarakhand", "West Bengal",
  "Andaman and Nicobar Islands", "Chandigarh", "Dadra and Nagar Haveli and Daman and Diu", "Delhi",
  "Jammu and Kashmir", "Ladakh", "Lakshadweep", "Puducherry",
];
const ALIASES = {
  "orissa": "Odisha", "pondicherry": "Puducherry", "chattisgarh": "Chhattisgarh", "chhatisgarh": "Chhattisgarh", "uttaranchal": "Uttarakhand",
  "new delhi": "Delhi", "nct of delhi": "Delhi", "telengana": "Telangana", "tamilnadu": "Tamil Nadu",
  "dadra and nagar haveli": "Dadra and Nagar Haveli and Daman and Diu", "daman and diu": "Dadra and Nagar Haveli and Daman and Diu",
  "the dadra and nagar haveli and daman and diu": "Dadra and Nagar Haveli and Daman and Diu",
  "dadra and nagar hav.": "Dadra and Nagar Haveli and Daman and Diu", "andaman and nico.in.": "Andaman and Nicobar Islands", "megalaya": "Meghalaya",
  "andaman and nicobar": "Andaman and Nicobar Islands", "jammu and kashmir": "Jammu and Kashmir",
};
/** District names shoppers don't use for their city. */
const CITIES = {
  "Mumbai Suburban": "Mumbai", "Mumbai Subueban": "Mumbai", "Chandighar": "Chandigarh", "Pondicherry": "Puducherry", "Mumbai City": "Mumbai", "Bangalore": "Bengaluru", "Bengaluru Urban": "Bengaluru", "Bangalore Urban": "Bengaluru",
  "Gurgaon": "Gurugram", "Gautam Buddha Nagar": "Noida", "Kamrup Metro": "Guwahati", "Kamrup Metropolitan": "Guwahati", "Ahmadabad": "Ahmedabad",
};
/** Became Ladakh in 2019, after the directory's older files. */
const LADAKH = new Set(["Leh", "Leh Ladakh", "Kargil"]);
/** Union-territory districts the directory files under the state around them. */
const PUDUCHERRY = new Set(["Pondicherry", "Puducherry", "Karaikal", "Mahe", "Yanam"]);
const NONE = new Set(["", "NA", "N/A", "NULL"]);

const byLower = new Map(STATES.map((s) => [s.toLowerCase(), s]));
const tidy = (s) => s.replace(/&/g, " and ").replace(/\s+/g, " ").trim();
const title = (s) => tidy(s).toLowerCase().replace(/(^|[\s(-])([a-z])/g, (_, gap, letter) => gap + letter.toUpperCase());

/** @returns {string[][]} */
function parseCsv(text) {
  const rows = [];
  let row = [];
  let cell = "";
  let quoted = false;
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    if (quoted) {
      if (c === '"' && text[i + 1] === '"') { cell += '"'; i++; }
      else if (c === '"') quoted = false;
      else cell += c;
    } else if (c === '"') quoted = true;
    else if (c === ",") { row.push(cell); cell = ""; }
    else if (c === "\n") { row.push(cell.replace(/\r$/, "")); rows.push(row); row = []; cell = ""; }
    else cell += c;
  }
  if (cell || row.length) { row.push(cell.replace(/\r$/, "")); rows.push(row); }
  return rows;
}

export function buildPincodes(csvText) {
  const [header, ...rows] = parseCsv(csvText.replace(/^﻿/, ""));
  const column = (name) => {
    const i = header.findIndex((h) => h.trim().toLowerCase() === name);
    if (i < 0) throw new Error(`no "${name}" column in: ${header.join(", ")}`);
    return i;
  };
  const [pinAt, districtAt, stateAt] = [column("pincode"), column("district"), column("statename")];

  const counts = new Map(); // pin -> Map("city|state" -> n)
  const unknown = new Set();
  for (const r of rows) {
    const pin = (r[pinAt] ?? "").trim();
    const rawDistrict = (r[districtAt] ?? "").trim();
    const rawState = (r[stateAt] ?? "").trim();
    if (!/^[1-9]\d{5}$/.test(pin) || NONE.has(rawDistrict.toUpperCase()) || NONE.has(rawState.toUpperCase())) continue;
    const key = tidy(rawState).toLowerCase();
    let state = byLower.get(key) ?? ALIASES[key];
    if (!state) { unknown.add(rawState); continue; }
    const district = title(rawDistrict.replace(/\([^)]*\)/g, " ")); // "Raigarh(Mh)"
    if (state === "Jammu and Kashmir" && LADAKH.has(district)) state = "Ladakh";
    if (PUDUCHERRY.has(district)) state = "Puducherry";
    const city = state === "Delhi" ? "Delhi" : CITIES[district] ?? district;
    const pair = `${city}|${state}`;
    const pairs = counts.get(pin) ?? new Map();
    pairs.set(pair, (pairs.get(pair) ?? 0) + 1);
    counts.set(pin, pairs);
  }
  if (unknown.size) throw new Error(`unknown states: ${[...unknown].join(", ")} — add them to ALIASES`);

  /** @type {Record<string, Record<string, [string, string]>>} */
  const files = {};
  for (const pin of [...counts.keys()].sort()) {
    const [best] = [...counts.get(pin)].sort(([a, x], [b, y]) => y - x || a.localeCompare(b, "en"));
    const [city, state] = best[0].split("|");
    (files[pin.slice(0, 2)] ??= {})[pin] = [city, state];
  }
  return { files, total: counts.size };
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [csv, out] = process.argv.slice(2);
  if (!csv || !out) {
    console.error("usage: node scripts/build-pincodes.mjs <directory.csv> <outDir>");
    process.exit(1);
  }
  const { files, total } = buildPincodes(readFileSync(csv, "utf8"));
  mkdirSync(out, { recursive: true });
  for (const [prefix, pins] of Object.entries(files)) writeFileSync(path.join(out, `${prefix}.json`), JSON.stringify(pins));
  console.log(`${total} pincodes in ${Object.keys(files).length} files`);
}
