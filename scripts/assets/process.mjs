// Turns the brand's raw photos into web-ready WebP files and the transparent logo.
// Usage: node process.mjs <rawDir> <frontendPublicDir>
import { mkdir, readFile } from "node:fs/promises";
import path from "node:path";
import sharp from "sharp";

const [rawDir, publicDir] = process.argv.slice(2);
if (!rawDir || !publicDir) throw new Error("usage: node process.mjs <rawDir> <publicDir>");
const mapping = JSON.parse(await readFile(new URL("./mapping.json", import.meta.url), "utf8"));

async function photo(src, dest, width) {
  await mkdir(path.dirname(dest), { recursive: true });
  // rotate() applies EXIF orientation; WebP output drops all metadata (GPS, camera) by default.
  await sharp(path.join(rawDir, src)).rotate().resize({ width, withoutEnlargement: true }).webp({ quality: 80 }).toFile(dest);
}

for (const [slug, files] of Object.entries(mapping.products)) {
  for (const [i, file] of files.entries()) {
    await photo(file, path.join(publicDir, "products", slug, `${i + 1}.webp`), 1600);
  }
}
for (const [name, file] of Object.entries(mapping.lifestyle)) {
  await photo(file, path.join(publicDir, "lifestyle", `${name}.webp`), name.startsWith("hero") ? 2000 : 1200);
}

// Logo: knock out the white background, keeping soft anti-aliased edges without a white fringe.
const { data, info } = await sharp(path.join(rawDir, "logo.png")).removeAlpha().raw().toBuffer({ resolveWithObject: true });
const out = Buffer.alloc(info.width * info.height * 4);
for (let p = 0, q = 0; p < data.length; p += 3, q += 4) {
  const [r, g, b] = [data[p], data[p + 1], data[p + 2]];
  const distance = Math.max(255 - r, 255 - g, 255 - b);
  const a = Math.min(1, distance * 3 / 255);
  const unmix = (c) => (a === 0 ? 0 : Math.max(0, Math.min(255, Math.round((c - 255 * (1 - a)) / a))));
  out[q] = unmix(r); out[q + 1] = unmix(g); out[q + 2] = unmix(b); out[q + 3] = Math.round(a * 255);
}
const logo = sharp(out, { raw: { width: info.width, height: info.height, channels: 4 } }).trim();
const trimmed = await logo.png().toBuffer();
await mkdir(path.join(publicDir, "brand"), { recursive: true });
await sharp(trimmed).resize({ width: 600 }).webp({ quality: 90, alphaQuality: 100 }).toFile(path.join(publicDir, "brand", "logo.webp"));
await sharp(trimmed).resize({ width: 600 }).png().toFile(path.join(publicDir, "brand", "logo.png"));
await sharp(trimmed).resize({ width: 180, height: 180, fit: "contain", background: { r: 255, g: 248, b: 243, alpha: 1 } }).png().toFile(path.join(publicDir, "brand", "icon.png"));

// Social share card: group photo, 1200x630.
await sharp(path.join(rawDir, mapping.lifestyle["hero-2"])).rotate().resize(1200, 630, { fit: "cover", position: "attention" }).jpeg({ quality: 82 }).toFile(path.join(publicDir, "brand", "og.jpg"));

console.log("done");
