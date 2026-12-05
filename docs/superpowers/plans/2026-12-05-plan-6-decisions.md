# Plan 6 decisions log

Rulings made while hardening the store for launch, in order, then what the pre-launch security review found and what was left. From the build ledger.

## Rulings

- Ruling: branch plan-6-hardening in the main checkout, like Plans 2–5 — cost if wrong: none.
- Ruling: no attribution trailers on commits, per the user (5 Dec) — overrides the harness reminder — cost: none.
- Task 1: Ruling: OSV-Scanner (google/osv-scanner-action v2.7.1) + dependency-review instead of OWASP dependency-check — dependency-check needs an NVD key and ~1 GB download per run — cost if wrong: a different advisory database. Ruling: CI on GitHub can only be proven after the final push; locally checked YAML validity and npm audit — cost: a fix-forward commit if GitHub disagrees.
- Task 2: Ruling: CSP without nonces (Next's 'without nonces' policy, inline scripts allowed) — nonces force per-request rendering and break partial prerendering (cacheComponents) — cost if wrong: an injected inline script isn't stopped by CSP; React escaping and the sanitizer remain the XSS defence. Ruling: e2e walk runs in fake-payments mode, so Razorpay's real checkout.js isn't exercised; its hosts are allowed per Razorpay's docs and the launch checklist asks for a live test payment — cost: a CSP gap on the real Razorpay modal would show only on the first live test. Added 'the watcher catches a blocked host' so the walk can't pass vacuously.
- Task 4: Ruling: ProductionReadiness also rejects SPRING_PROFILES_ACTIVE containing local/e2e/test and smtp with a blank SPRING_MAIL_PASSWORD — both are dev-only states the plan's list implies — cost: none. Finding: EnvExampleTest passed on first run (backend docs were complete); the frontend guard caught NEXT_PUBLIC_PAYMENTS_MODE missing. The two ApplicationContextRunner wiring tests were written after the class and passed first time (they'd fail if @Profile were dropped or the hook didn't throw).
- Task 5: Ruling: ran memory-check.sh --local (local jar in eclipse-temurin:25-jre, the Dockerfile's JVM flags, --memory=512m --cpus=0.5) instead of a full docker build — the build images (maven:3.9-eclipse-temurin-25, temurin 25-jre-alpine) aren't on this machine and pulling them is a download the user hasn't approved — cost if wrong: Alpine vs Ubuntu JRE base differs slightly in native memory. Ruling: MaxRAMPercentage 60 → 50 — first run at 60% peaked 473 MB (over the 460 budget) and the worst-case sum (307 heap + 128 metaspace + 64 code cache + native) passes 512 — runs at 50%: 357 MB and 367 MB peak (JVM RSS ~380–390 MB, anon ~365, file cache ~53), 3000/3000 200s, no OOM; the second 60% run was 365 MB, so the 473 looks like a startup spike — cost if wrong: more frequent GC on a 256 MB heap. Added an anon/file/RSS breakdown to the script.
- Final: Ruling: re-graded to Important by effect — email provider typo (every email silently stops), published dev PROXY_SECRET (bypasses every per-address limit and the admin allowlist if copied), staging courier (real orders never picked up), k6 hitting rate limits (the live memory check looks heavier than it is), deploy order (first deploy refuses to start) — cost if wrong: five small extra fixes
- Final: Ruling: render.yaml uses autoDeployTrigger: checksPass; Vercel can't be gated from the repo, so deploy.md and the checklist tell the founder to turn on Deployment Checks — cost if wrong: a storefront change that fails CI can still go live until that's on
- Final: Ruling: config and doc fixes (render.yaml, deploy.md, checklist, k6 script) have no failing test — they're settings and prose, checked by reading and YAML parse — cost: none
- Final: Ruling: declined-to-judge items stand — Razorpay's real modal under the CSP (live test payment on the checklist), whether dependency-review@v5 and the osv pom scan run (first GitHub run proves it), memory of the 03:15 job and receipt PDFs at a 256 MB heap, per-IP limits under carrier NAT, signup saying an account exists (5/hour/IP, spec only requires it for forgot-password), no step-up on price edits (earlier plans decided), XSRF cookie without Secure behind the proxy, Delhivery webhook token in Render's request logs — cost if wrong: low; the Razorpay CSP and the CI run are the ones to watch

## Fixed in the final review's pass

- an email provider typo (`gmail`, `smtpp`) passed the production guard while every email silently stopped — ProductionReadinessTest.anEmailProviderTheAppDoesntKnow RED→GREEN
- the repository's published proxy secrets passed the guard — theRepositorysPublishedSecretsAreRefused RED→GREEN
- a staging courier address in production wasn't flagged — stagingCourierIsFlagged RED→GREEN
- Render deployed commits that failed CI — `autoDeployTrigger: checksPass`; deploy.md says how to gate Vercel
- following deploy.md in order made the first deploy refuse to start — step 2 now gathers every value first
- the live k6 run mostly measured rate-limit 429s — the two rate-limited calls are left out

## Deferred minors

- `DAZE_EMAIL_OPS` (where exchange alerts go) isn't in `.env.example`, and the backend guard can't see variables bound without a `${…}` placeholder
- workflow actions are pinned to version tags, not commit SHAs
- the CSP walk doesn't load real Cloudinary images, because the seeded photos are local files

## Measured

- API memory under Render's cap (512 MB, half a CPU), 3,000 browsing requests at 20 at a time: peaks of 357 and 367 MB with the heap at 50%; 473 MB in one run at 60%

## Caught by the first real GitHub runs

- `ci` backend: `RecommendationApiTest.fallsBackToBestsellers` assumed no piece had sold more than 50; GitHub's test order let checkout tests push Avocado Set past that. The test now reproduces that state and sets the bestseller relative to the rest (failed, then passed).
- `dependency-scan`: `cross-spawn` 7.0.6 (pulled in by eslint, build-time only) had one critical and one high advisory; updated to 7.1.2, plus a low `minimatch` fix. `npm audit` is clean, dev tools included.
- `ci` e2e: the admin spec's "create shipment" needed a courier pickup location that only the local database had; the e2e profile's startup step now sets one on a fresh database (checked by clearing it locally first). The forgot-password spec raced logout's redirect home; it now waits for it.
