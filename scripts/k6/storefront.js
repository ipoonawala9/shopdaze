// A short browsing load against the live storefront, to confirm the API stays inside Render's 512 MB.
// Run:  k6 run -e BASE_URL=https://<storefront> scripts/k6/storefront.js
// Watch Render → the API service → Metrics → Memory while it runs. See docs/deploy.md.
import http from "k6/http";
import { check, sleep } from "k6";

const BASE = (__ENV.BASE_URL || "http://localhost:3000").replace(/\/$/, "");

export const options = {
  stages: [
    { duration: "30s", target: 20 },
    { duration: "2m", target: 20 },
    { duration: "30s", target: 0 },
  ],
  thresholds: {
    http_req_failed: ["rate<0.01"],
    http_req_duration: ["p(95)<800"],
  },
};

// 429s are the rate limits doing their job, not failures
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 399 }, 429));

const letters = "abcdefghijklmnopqrstuvwxyz";
const pick = (list) => list[Math.floor(Math.random() * list.length)];

export default function () {
  check(http.get(`${BASE}/`), { "home 200": (r) => r.status === 200 });

  const list = http.get(`${BASE}/api/products?sort=featured`);
  check(list, { "products 200": (r) => r.status === 200 });
  const slugs = (list.json("items") || []).map((p) => p.slug);
  if (slugs.length > 0) {
    const slug = pick(slugs);
    check(http.get(`${BASE}/products/${slug}`), { "product page 200": (r) => r.status === 200 });
    http.get(`${BASE}/api/products/${slug}/recommendations`);
    http.get(`${BASE}/api/recommendations/for-you?recent=${slug}`);
  }
  http.get(`${BASE}/api/search/suggest?q=${pick(letters)}${pick(letters)}${pick(letters)}`);

  sleep(1 + Math.random() * 2);
}
