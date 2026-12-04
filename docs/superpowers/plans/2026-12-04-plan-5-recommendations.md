# Plan 5: Recommendations & ML Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Product pages show "complete the look", "you may also like" and "recently viewed"; the home page shows "picked for you". A content model serves from day one. A nightly job learns from real behaviour (co-occurrence and an implicit-feedback ALS model), checks itself offline against the content model, and only takes over when it's better and there's enough data. The admin sees the model's metrics, a conversion funnel, and can pin "complete the look" pairings.

**Architecture:**
- **Everything runs in the API's JVM, in plain Java,** on a catalogue of tens to hundreds of products. The output is small tables (`product_similarity`, `product_embeddings`) read through the catalogue cache. Nothing heavy happens on a request.
- **Three signals, one blend.** Content similarity (features + TF-IDF, cosine) always exists. Co-occurrence (Jaccard over paid orders and add-to-cart days) and ALS item similarity fade in with data volume. A product's "you may also like" is the blended top 8.
- **Events are consent-gated twice.** The storefront only sends them after "accept all", and the API ignores them unless the `daze_consent=all` cookie came with the request. Purchases are read from orders, never tracked.
- **Personalised rows are built from what the browser sends** (its recently viewed slugs) plus, for a signed-in shopper, their own events and orders. No per-person model is stored.

**Tech Stack:** Plans 1–4b's stack. No new dependencies (linear algebra is small and hand-written: Cholesky on k × k).

**Spec:** `docs/specs/2026-11-27-daze-store-design.md` §7 "Recommendations" and "ML pipeline (trained model)", §6 `events` / `product_similarity`, §8 cookie consent and PII rules, §13 Neon compute; Plan 4's deviations 1–2 (funnel card and pairings moved here).

## Global Constraints

- Plans 1–4b's Global Constraints still apply (Java 25, Boot 4.1.3, JdbcClient, ProblemDetail, lowercase copy, Next 16 rules, 375 px, reduced motion, audit for admin writes, no outbound calls in transactions).
- **Event weights** (spec): VIEW 1, ADD_TO_CART 3, PURCHASE 5. Purchases come from `order_items` of `PAID`/`REFUNDED` SALE orders.
- **Consent:** without `daze_consent=all` the API stores nothing (204) and sets no cookie; the storefront keeps recently viewed in `sessionStorage` only. With consent: anonymous id cookie `daze_aid` (UUID, HttpOnly, SameSite=Lax, Secure per config, 365 days) and `localStorage`.
- **No PII in events:** actor ids, product id, type, time. Events older than **180 days** are deleted nightly. Deleting an account deletes its events.
- **Publish rule** (spec): the learned scores replace the old ones only when ALS precision@4 on the held-out set beats the content baseline **and** at least **200 actors have ≥ 3 interactions**.
- **Nightly job** at **03:15 Asia/Kolkata**; it skips the heavy steps when nothing changed since the last run (no new events, orders or product edits), to keep Neon's compute asleep (§13).
- **Memory:** training reads at most the 20 000 most recent actors and 200 000 interactions; k = 16 factors.
- Migrations start at **V30**.

## Deviations and scope calls

1. **"Picked for you" has no stored user vectors.** It averages the vectors of the products the shopper recently viewed, added or bought (sent by the browser, plus their own history when signed in) in ALS space when a model is published, else content space. Simpler, and nothing about a person is kept beyond their events.
2. **Purchases aren't events.** They're read from orders at training time, so they count even without analytics consent (they're order records the shop keeps anyway) but only as basket co-occurrence and ALS input, never shown back to anyone else.
3. **Complete the look rules:** tops ↔ bottoms; sets and dresses get nothing until accessories exist; admin pins override and come first.
4. **A "cookie choices" link in the footer** reopens the banner, and choosing "essential only" there forgets this browser's events. The spec requires consent; withdrawal should be as easy.

## Review Focus

1. **A shopper who chose "essential only" or never answered.** No event row, no `daze_aid` cookie, recently viewed lives only for the tab. Test: Task 1 `noConsentStoresNothing`, `recentlyViewedIsSessionOnlyWithoutConsent`.
2. **Tiny or empty data:** a brand-new shop, one product, a product with no description, every product in one category, all products sold out. Rows fall back to bestsellers or hide; nothing throws or divides by zero. Test: Task 2 `emptyAndSingleProductCatalogues`, Task 5 `notEnoughDataNeverPublishes`, Task 6 `fallsBackToBestsellers`.
3. **Hidden products leaking into recommendations:** drafts, archived, products in hidden collections, the product itself, duplicates across rows. Test: Task 6 `onlyActiveOtherProducts`, `noDuplicatesAcrossRows`.
4. **Abuse of the events endpoint:** floods, unknown slugs, made-up types, huge bodies, no CSRF. Test: Task 1 `rateLimited`, `unknownProductIgnored`, `badTypeIs400`.
5. **The nightly job meeting a model that's worse, a crash halfway, or a second run at once.** The last good scores stay; a failed run is recorded; runs never overlap. Test: Task 5 `worseModelIsNotPublished`, `failureKeepsPreviousScores`, `runsDoNotOverlap`.

---

### Task 1: Consent-gated events and recently viewed

**Files:**
- Create: `db/migration/V30__events.sql`, `recommendation/EventService.java`, `recommendation/EventController.java`, `recommendation/dto/EventRequest.java`; frontend `lib/events.ts`, `lib/recently-viewed.ts`, `components/product/TrackView.tsx`
- Modify: `security/SecurityConfig.java` (rate limit `events` 60/min per IP on `POST /api/events`), `user/AccountService.java` (delete events on account deletion), `components/product/ProductPurchase.tsx` (track add to bag), `components/layout/{CookieBanner,Footer}.tsx` (a "cookie choices" link)
- Test: `recommendation/EventApiTest.java`, `lib/events.test.ts`, `lib/recently-viewed.test.ts`, `components/layout/CookieBanner.test.tsx` (extend)

**Schema (V30):** `events(id bigint generated always as identity primary key, user_id uuid references users(id) on delete cascade, anon_id uuid, type text not null check (type in ('VIEW','ADD_TO_CART')), product_id uuid not null references products(id) on delete cascade, created_at timestamptz not null default now(), check (user_id is not null or anon_id is not null))`; indexes on `(created_at)`, `(user_id, created_at desc)`, `(anon_id, created_at desc)`, `(product_id)`.

**Interfaces:**
- `POST /api/events {type: "VIEW"|"ADD_TO_CART", slug}` → 204 always (also when ignored). CSRF as usual. Ignored when: no `daze_consent=all` cookie, unknown or non-ACTIVE slug, or the same actor recorded the same (type, product) in the last 30 minutes. Otherwise stores the event with the signed-in user's id (if any) and the `daze_aid` cookie's id, setting a new `daze_aid` when absent. Bad type or slug shape → 400.
- `POST /api/events/forget` → 204: deletes events with this browser's `daze_aid`, and expires the cookie. (Signed-in shoppers' events tied to their account stay until account deletion.)
- `AccountService.deleteAccount` deletes `events where user_id = :id`.
- Storefront: `track(type, slug)` posts only when `getConsent() === "all"`, fire-and-forget, never throws. `TrackView({ slug })` on the product page tracks a VIEW once per mount and pushes to recently viewed. `ProductPurchase` tracks ADD_TO_CART after a successful add.
- `recentlyViewed`: `push(slug)`, `list(): string[]` (newest first, at most 12, no duplicates), backed by `localStorage` key `daze_recent` with consent "all", else `sessionStorage`; switching to "essential" clears the `localStorage` copy. Changing consent to "essential" also calls `/api/events/forget`.
- Footer link "cookie choices" clears the consent cookie and shows the banner again.

- [ ] **Step 1: Write failing tests.** `EventApiTest`: `noConsentStoresNothing` (204, no row, no `Set-Cookie: daze_aid`), `consentStoresAndSetsAnonCookie`, `signedInEventCarriesUser`, `repeatWithin30MinutesIsIgnored`, `unknownProductIgnored`, `draftProductIgnored`, `badTypeIs400`, `rateLimited` (61st → 429), `forgetDeletesThisBrowsersEvents`, `deletingAccountDeletesEvents`. Frontend: `events.test.ts` `sendsOnlyWithConsent`, `neverThrows`; `recently-viewed.test.ts` `newestFirstNoDuplicatesMax12`, `recentlyViewedIsSessionOnlyWithoutConsent`, `essentialClearsTheLocalCopy`; `CookieBanner.test.tsx` `cookieChoicesReopensTheBanner`, `choosingEssentialForgets`.
- [ ] **Step 2:** Run them. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run the full backend suite, `npx vitest run`, `npm run lint`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(recommendations): consent-gated browsing events and recently viewed`.

---

### Task 2: Content model

**Files:**
- Create: `db/migration/V31__recommendations.sql`, `recommendation/ProductFeatures.java`, `recommendation/ContentModel.java`, `recommendation/RecommendationStore.java`, `recommendation/Vectors.java`
- Modify: `admin/catalog/ProductAdminService.java` (after-commit: request a content rebuild)
- Test: `recommendation/ContentModelTest.java`, `recommendation/RecommendationStoreTest.java`

**Schema (V31):**
- `product_similarity(product_id uuid references products on delete cascade, similar_product_id uuid references products on delete cascade, kind text check (kind in ('SIMILAR','COMPLEMENT','ALSO_BOUGHT','LEARNED')), score double precision not null, primary key (product_id, kind, similar_product_id))`
- `product_pairings(product_id uuid references products on delete cascade, paired_product_id uuid references products on delete cascade, sort_order int not null, primary key (product_id, paired_product_id), check (product_id <> paired_product_id))`
- `product_embeddings(product_id uuid references products on delete cascade, space text not null check (space in ('CONTENT','LEARNED')), vector real[] not null, primary key (product_id, space))`
- `model_runs(id bigint generated always as identity primary key, started_at timestamptz not null, finished_at timestamptz, status text not null check (status in ('RUNNING','PUBLISHED','KEPT','FAILED','SKIPPED')), actors int, eligible_actors int, interactions int, precision_learned double precision, recall_learned double precision, precision_baseline double precision, recall_baseline double precision, note text)`

**Interfaces:**
- `ProductFeatures` (record per ACTIVE product): `category`, `colourFamilies`, `patternTags`, `priceBand` (`LOW` < ₹1,000 ≤ `MID` ≤ ₹2,000 < `HIGH` on the shopper price), `words` (lowercased description + name + nickname, letters only, minus an English stopword list, words of 3+ letters).
- `ContentModel.vectors(List<ProductFeatures>): Map<UUID, double[]>` — blocks concatenated and each L2-normalised then weighted: category ×1.0, colours ×0.8, patterns ×0.8, price band ×0.4, TF-IDF (log-scaled tf, smoothed idf) ×1.0; whole vector L2-normalised. `similar(vectors, k = 12): Map<UUID, List<Scored>>` by cosine, excluding self, scores > 0 only.
- `RecommendationStore.replace(kind, Map<UUID, List<Scored>>)` and `replaceEmbeddings(space, Map<UUID, double[]>)` — one transaction each, delete-then-insert; after commit `CatalogService.evictAll()` and revalidate `catalog`.
- `RecommendationIndex.requestContentRebuild()` — single-flight, debounced 5 s, on a virtual thread; computes SIMILAR and CONTENT embeddings for ACTIVE products. Called after product writes and at startup when `product_similarity` is empty.

- [ ] **Step 1: Write failing tests.** `ContentModelTest`: `sameCategoryAndColourIsNearest` (Lemonade Set's nearest is Avocado Set), `descriptionWordsCount`, `stopwordsIgnored`, `emptyAndSingleProductCatalogues` (no exception, empty results), `noDescriptionStillHasAVector`. `RecommendationStoreTest`: `replaceSwapsAtomically`, `archivingAProductRebuilds` (via `ProductAdminService`, with the debounce at 0 in tests).
- [ ] **Step 2:** Run. Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4:** Run the full backend suite. Expected: PASS.
- [ ] **Step 5: Commit** `feat(recommendations): content similarity from product features and descriptions`.

---

### Task 3: Complete the look, with pinned pairings

**Files:**
- Create: `recommendation/CompleteTheLook.java`, `admin/catalog/PairingAdminController.java`; frontend `components/admin/products/PairingsEditor.tsx`
- Modify: `recommendation/RecommendationIndex.java` (COMPLEMENT on rebuild), admin product page
- Test: `recommendation/CompleteTheLookTest.java`, `admin/catalog/PairingAdminApiTest.java`, `PairingsEditor.test.tsx`

**Interfaces:**
- Complement categories: `tops` → `bottoms`, `bottoms` → `tops`; others none.
- `CompleteTheLook.score(a, b)` = 0.6 × colour harmony + 0.4 × content cosine. Harmony: 1.0 when they share a colour family, 0.8 when either is a neutral (`white`, `black`, `cream`, `beige`, `grey`, `denim`), 0.5 otherwise. Top 6 per product stored as COMPLEMENT.
- `GET /api/admin/products/{id}/pairings` → `[{productId, slug, name, imageUrl}]`; `PUT … {productIds: [≤4 ids]}` — any category, ACTIVE or DRAFT, not itself, no duplicates; replaces the list in order; audited (`PAIRINGS_UPDATED`); after commit evicts and revalidates. Pinned pairings come first on the storefront and aren't required to be complements.
- `PairingsEditor` on the product page: search the catalogue (`GET /api/admin/products?q=`), add up to 4, reorder with move buttons, remove, save.

- [ ] **Step 1: Write failing tests.** `CompleteTheLookTest`: `topsPairWithBottoms`, `setsAndDressesGetNone`, `sharedColourBeatsClash`. `PairingAdminApiTest`: `replacesInOrderAndAudits`, `selfOrFiveIs400`, `customerCannotReach`. `PairingsEditor.test.tsx`: `addsReordersAndSaves`, `stopsAtFour`.
- [ ] **Step 2:** Run. Expected: FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4:** Run backend + vitest + lint. Expected: PASS.
- [ ] **Step 5: Commit** `feat(recommendations): complete the look with pinned pairings`.

---

### Task 4: Customers also bought (co-occurrence)

**Files:**
- Create: `recommendation/Interactions.java` (reads baskets and interaction triples), `recommendation/CoOccurrence.java`
- Test: `recommendation/CoOccurrenceTest.java`, `recommendation/InteractionsTest.java`

**Interfaces:**
- `Interactions.baskets(Instant since)`: one basket per paid SALE order (`PAID`, `REFUNDED`) and one per actor-day of ADD_TO_CART events (actor = user id if present else anon id; day in IST); only products still ACTIVE; baskets of size ≥ 2.
- `Interactions.triples(int maxActors, int maxRows)`: `(actorKey, productId, weight, lastAt)` summed with VIEW 1 / ADD_TO_CART 3 / PURCHASE 5 (purchases from orders, attributed to the user), the most recent actors first.
- `CoOccurrence.jaccard(baskets, minSupport = 2, k = 12)`: `co(i,j) / (n_i + n_j − co(i,j))`, pairs below support dropped. Stored as ALSO_BOUGHT. Basket count is returned for the blend weight.

- [ ] **Step 1: Write failing tests:** `jaccardOfKnownBaskets` (hand-computed values), `belowSupportDropped`, `inactiveProductsLeftOut`, `cartDaysUseIndianDates`, `purchasesWeighFive`, `mostRecentActorsFirst`.
- [ ] **Step 2–4:** Run (FAIL), implement, run the backend suite (PASS).
- [ ] **Step 5: Commit** `feat(recommendations): customers also bought from orders and bag adds`.

---

### Task 5: ALS training, offline evaluation and guarded publish

**Files:**
- Create: `recommendation/Als.java`, `recommendation/Evaluation.java`, `recommendation/TrainingJob.java`, `recommendation/RecommendationIndex.java` (nightly orchestration)
- Test: `recommendation/AlsTest.java`, `recommendation/EvaluationTest.java`, `recommendation/TrainingJobTest.java`

**Interfaces:**
- `Als.train(List<Triple> triples, Params p): Model` — implicit ALS (Hu–Koren–Volinsky): confidence `1 + alpha·w`, preference 1; `k = 16`, `lambda = 0.1`, `alpha = 10`, `iterations = 10`, seeded random init (seed 42); each step solves k × k by Cholesky using the YᵀY trick. `Model(itemIds, itemFactors, userIds, userFactors)`.
- `Evaluation.leaveLatestOut(triples)`: for actors with ≥ 3 distinct products, hold out the most recent; train on the rest. `precisionRecall(rank: actor → ranked products, heldOut, k = 4)`. The baseline ranks by summed content cosine to the actor's training items; the learned model by user · item. Already-seen items are excluded from both.
- `TrainingJob.run(): RunResult` (`@Scheduled(cron = "0 15 3 * * *", zone = "Asia/Kolkata")`), guarded by a `ReentrantLock` (a second call returns SKIPPED) and by "nothing changed since the last finished run" (SKIPPED, recorded):
  1. insert `model_runs` RUNNING;
  2. rebuild content (Task 2) and complements (Task 3);
  3. co-occurrence (Task 4) → ALSO_BOUGHT;
  4. evaluate; if `eligible_actors ≥ 200` and learned precision@4 > baseline precision@4 → train on all data, store LEARNED item similarity (cosine of item factors, top 12) and LEARNED embeddings, status PUBLISHED; else status KEPT and the previous LEARNED rows are left as they were;
  5. delete events older than 180 days;
  6. any exception → FAILED with the exception class in `note`, previous scores untouched.
- `GET /api/admin/models` → the last 30 runs; `POST /api/admin/models/run` (step-up) runs it now, async; audited.

- [ ] **Step 1: Write failing tests.** `AlsTest`: `recoversPlantedTaste` (two synthetic groups of actors who like disjoint product sets: each actor's top 3 are from their group), `choleskySolvesKnownSystem`, `deterministicWithSeed`. `EvaluationTest`: `holdsOutTheLatest`, `precisionOfKnownRanking`. `TrainingJobTest`: `notEnoughDataNeverPublishes`, `worseModelIsNotPublished` (feed noise so the baseline wins), `publishesWhenBetterAndEnoughData` (synthetic 250 actors), `failureKeepsPreviousScores`, `runsDoNotOverlap`, `skipsWhenNothingChanged`, `purgesOldEvents`.
- [ ] **Step 2–4:** Run (FAIL), implement, run the full backend suite (PASS). Record the synthetic training time in the report; it must stay under 10 s on a laptop.
- [ ] **Step 5: Commit** `feat(recommendations): nightly ALS with offline evaluation and guarded publish`.

---

### Task 6: Serving the rows

**Files:**
- Create: `recommendation/RecommendationService.java`, `recommendation/RecommendationController.java`, `recommendation/dto/{ProductRecommendations, ForYou}.java`
- Modify: `config/CacheConfig.java` (cache `recommendations`, evicted with the catalogue)
- Test: `recommendation/RecommendationApiTest.java`

**Interfaces:**
- Blend weights from the latest data: `wCo = min(0.4, baskets / 500)`, `wLearned = model published ? min(0.4, eligibleActors / 1000) : 0`, `wContent = 1 − wCo − wLearned`. Score = Σ w·score per kind (missing = 0).
- `GET /api/products/{slug}/recommendations` → `ProductRecommendations(List<ProductCard> completeTheLook, List<ProductCard> youMayAlsoLike)`: complete the look = pinned pairings then COMPLEMENT, up to 4; you may also like = blended SIMILAR/ALSO_BOUGHT/LEARNED, up to 8, never repeating a complete-the-look item. Only ACTIVE products, never the product itself; sold-out ones go last. Cached per slug. Unknown/inactive slug → 404.
- `GET /api/recommendations/for-you?recent=slug,slug,…` (≤ 12 slugs, unknown ones ignored) → `ForYou(String reason, List<ProductCard> items)` up to 8:
  - inputs: the recent slugs, plus for a signed-in shopper their last 30 days of events and their paid orders;
  - vector = average of those products' LEARNED embeddings when published, else CONTENT; rank ACTIVE products not among the inputs by cosine; `reason = "picked for you"`;
  - no inputs → bestsellers (`sold_count` desc, then featured), `reason = "bestsellers"`.
  - Not cached (personal); rate limit 60/min per IP.

- [ ] **Step 1: Write failing tests:** `completeTheLookPinsFirst`, `onlyActiveOtherProducts`, `noDuplicatesAcrossRows`, `soldOutGoLast`, `blendFavoursCoPurchaseWhenDataGrows`, `forYouUsesRecentViews`, `fallsBackToBestsellers`, `signedInHistoryCounts`, `unknownSlug404`, `rateLimited`.
- [ ] **Step 2–4:** Run (FAIL), implement, run the full backend suite (PASS).
- [ ] **Step 5: Commit** `feat(recommendations): product and personal recommendation endpoints`.

---

### Task 7: Storefront rows

**Files:**
- Create: `components/product/RecommendationRows.tsx`, `components/product/RecentlyViewed.tsx`, `components/home/PickedForYou.tsx`, `components/product/CardRow.tsx`
- Modify: `app/(shop)/products/[slug]/page.tsx`, `app/(shop)/page.tsx`, `lib/types.ts`
- Test: `RecommendationRows.test.tsx`, `RecentlyViewed.test.tsx`, `PickedForYou.test.tsx`

**Interfaces:**
- Product page, under the details: `RecommendationRows` (server, cached via `serverFetch`, inside `<Suspense>`): "complete the look" (hidden when empty) and "you may also like"; then `RecentlyViewed` (client: from `recentlyViewed.list()` minus this product, up to 8, cards fetched with `GET /api/products?slugs=` — add that filter to the product list API, max 12, order preserved; hidden when empty). Errors hide the row, never the page.
- `CardRow({ title, products })`: a horizontal scroll-snap row of `ProductCard`s on phones, a 4-column grid from `lg`.
- Home: `PickedForYou` (client, after hydration) between the featured collection and categories: calls `/api/recommendations/for-you?recent=…`; titles "picked for you" or "bestsellers" by `reason`; skeleton while loading; hidden on error or no items.

- [ ] **Step 1: Write failing tests:** `hidesEmptyCompleteTheLook`, `recentlyViewedSkipsThisProduct`, `recentlyViewedHiddenWhenEmpty`, `pickedForYouSendsRecentAndTitlesByReason`, `pickedForYouHidesOnError`; backend `productsBySlugsKeepsOrder`.
- [ ] **Step 2–4:** Run (FAIL), implement with the frontend-design skill, check 375 / 1280 px, run vitest + lint + build (PASS).
- [ ] **Step 5: Commit** `feat(storefront): complete the look, you may also like, recently viewed and picked for you`.

---

### Task 8: Admin — model metrics and the funnel

**Files:**
- Create: `app/admin-console/models/page.tsx`, `components/admin/models/ModelRuns.tsx`
- Modify: `admin/overview/OverviewQuery.java` + dto (funnel), `components/admin/overview/OverviewCards.tsx`, `components/admin/AdminNav.tsx` ("models")
- Test: `ModelRuns.test.tsx`, `OverviewApiTest.java` (extend), `OverviewCards.test.tsx` (extend)

**Interfaces:**
- Overview gains `funnel: {viewed, addedToBag, ordered}` for the last 30 days: distinct actors with a VIEW, distinct actors with an ADD_TO_CART, distinct users with a paid SALE order. The card shows the three counts and the step-to-step percentages, with a note "only shoppers who accepted cookies are counted in the first two".
- Models page: the latest run as a headline (status, when, eligible actors vs the 200 needed, learned vs baseline precision@4 and recall@4), a "run now" button (step-up), and the last 30 runs as a table (stacked cards below 640 px).

- [ ] **Step 1: Write failing tests:** `funnelCountsDistinctActors`, `funnelShowsPercentages`, `latestRunHeadline`, `runNowNeedsStepUpAndRefreshes`.
- [ ] **Step 2–4:** Run (FAIL), implement, run backend + vitest + lint (PASS).
- [ ] **Step 5: Commit** `feat(admin): model metrics and conversion funnel`.

---

### Task 9: Browser tests and docs

**Files:**
- Create: `e2e/recommendations.spec.ts`, `docs/recommendations.md`
- Modify: `docs/superpowers/plans/README.md`, `docs/admin-setup.md` (models page), e2e helpers if needed

**Interfaces:**
- `recommendations.spec.ts`:
  - `"essential-only shoppers aren't tracked"`: choose "essential only", view two products, the test-only count endpoint (`GET /api/test/events/count?anon=` under the e2e profile, or a DB count via an e2e route) shows none; recently viewed shows the first product on the second product's page within the tab.
  - `"accepted shoppers see recently viewed and picked for you"`: accept all, view two products, go home: "picked for you" lists products other than those two.
  - `"product page shows complete the look"`: a top shows a bottoms row; a set shows none.
- `docs/recommendations.md`: how the three signals blend, the publish rule, the nightly time, what's stored and for how long, how to run the job from the console, and what the metrics mean.

- [ ] **Step 1–4:** Write the specs, watch them fail where routes or data are missing, implement the small e2e route, run every suite (mvn, vitest, lint, build, Playwright). Expected: all PASS.
- [ ] **Step 5: Commit** `test(e2e): recommendations and consent; recommendation docs`.

---

## Not in this plan

- Accessories as a category (complete the look for sets and dresses): when the shop sells them.
- A/B testing between models on live traffic: the offline gate is the safety net at this size.
- Emailing recommendations: no email marketing in v1.
