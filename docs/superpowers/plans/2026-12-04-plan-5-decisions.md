# Plan 5 decisions log

Rulings made while building recommendations, in order, then what the final review found and what was left. From the build ledger.

## Rulings

- T2 names RecommendationIndex.requestContentRebuild but lists it under Task 5 Create; Ruling: create RecommendationIndex in Task 2 (rebuild only), extend in 3 and 5 — the interface is needed by Task 2's archive test — cost if wrong: none.
- T5→T6: blend weights need baskets and eligibleActors from the latest run; model_runs gains `baskets int` — Ruling: add column in V31 — cost: none.
- Task 2: Ruling: RecommendationStore exposes one publish(similarities-by-kind, embeddings-by-space) instead of replace()+replaceEmbeddings() — one transaction and one cache eviction/revalidation per rebuild — cost if wrong: none (internal API).
- Task 2: Ruling: publish key-share-locks referenced products in id order and skips vanished ones — a hard delete racing a rebuild deadlocked in tests — cost: a tiny extra query.
- Task 3: Ruling: pinned-pairings PUT is last-write-wins (no expectedUpdatedAt) — a list of ≤4 ids edited by one founder; audit keeps before/after — cost if wrong: two admins editing the same product's pins at once lose one edit.
- Task 3: Ruling: PairingView also carries status so the editor can mark drafts "hidden until live" — cost: none.
- Task 5: Ruling: model_runs gains input_mark (edited V31, not yet applied anywhere: local DB is at V29) — the "nothing changed" check needs a stored fingerprint — cost: none.
- Task 5: Ruling: LEARNED similarity/embeddings use shopper-space vectors e_i = Lᵀy_i (XᵀX = LLᵀ), not raw item factors — raw factors are near-orthogonal when products < factors, so same-taste pieces didn't look alike — cost if wrong: a slightly different notion of "alike" than plain factor cosine.
- Task 5: Ruling: purge of 180-day-old events runs before the nothing-changed check, so it happens every night even when the run is SKIPPED — cost: none.
- Task 5: Ruling: the console's run now is forced (ignores nothing-changed); a run already in progress makes it a no-op — cost: none.
- Task 6: Ruling: the learned weight uses eligible_actors of the latest PUBLISHED run and applies only while LEARNED rows exist; the co-purchase weight uses baskets of the latest PUBLISHED/KEPT run — cost: none.
- Task 6: Ruling: for-you falls back from LEARNED to CONTENT space when no input has a learned vector, and to bestsellers (minus the inputs) when nothing ranks — cost: none.
- Task 7: Ruling: CardRow is a 2-column grid on phones (4 from lg), not a sideways scroller — each card already swipes through its photos, and nested horizontal swipes fight — cost if wrong: longer rows on phones.
- Task 7: Ruling: the home "picked for you" row shows 4 pieces (one row at desktop), not 8 — keeps the home page balanced between the featured collection and categories — cost: fewer suggestions on home.
- Task 8: Ruling: the console section is labelled "suggestions" (route /models) — plain words for the founder — cost: none.
- Task 8: Ruling: the models page leads with "right in top 4" (recall@4) and shows precision@4 as the smaller figure — with one held-out piece per shopper precision is recall/4, so recall reads more naturally; the publish rule still compares precision — cost: none.
- Task 9: Ruling: the footer 'cookie choices' click is retried until the banner shows — the production build can render the footer before it hydrates, so the first click can land on a button with no handler yet; a real click after load reopens it (checked in the browser) — if wrong, a shopper who clicks during the first moment of load would need a second click
- Task 9: Ruling: e2e proves no tracking by asserting no POST /api/events, no daze_aid cookie and no localStorage, not via a test-only count endpoint — keeps test hooks out of the API — costs nothing if wrong beyond a weaker check of server-side rows
- Final: Ruling: re-graded the suggest cache to Important — a regression this branch made (every keystroke hits the database) — and the funnel's paid share to Important — the founder would read "450% of bag adders" — cost if wrong: two small extra fixes
- Final: Ruling: events are bounded by a 500-a-day cap per address instead of HMAC-signed browser ids — signing doesn't stop a script minting new ids; the cap bounds storage and anonymous bag adds no longer make baskets — cost if wrong: an office or college sharing one address stops being tracked past 500 events a day; the learned model can still be nudged by minted ids, but only past 200 eligible shoppers and only if it beats content
- Final: Ruling: rate-limit buckets are kept for a day after last use (was an hour) so the daily bucket isn't forgotten — shorter windows refill fully within an hour, so they behave the same — cost: more memory, still capped at 100,000 buckets
- Final: Ruling: without consent, picked for you uses neither a signed-in shopper's events nor their orders — the spec says only in-session signals without analytics consent — cost if wrong: those shoppers see bestsellers more often
- Final: Ruling: the declined-to-judge items stand — one-instance ReentrantLock (one Render instance), pins fill the first slots, recently viewed may repeat you-may-also-like, strict > publish margin, evictAll also clears delhivery-pins, the nightly job wakes Neon daily, sold-out-only rows show sold-out last — cost if wrong: low; the lock needs a Postgres advisory lock if the API ever scales out

## Fixed in the final review's pass

- one address could fill the database and steer "customers also bought" — EventApiTest.dailyCapPerAddress, InteractionsTest.anonymousBagAddsMakeNoBaskets RED→GREEN (500 events a day per address; only signed-in shoppers' bags make baskets)
- choosing essential only while signed in left the account's events in use — EventApiTest.forgetAlsoForgetsTheSignedInShopper, RecommendationApiTest.signedInHistoryNeedsConsent RED→GREEN
- picked for you hid new drops once a learned model was live — RecommendationApiTest.forYouStillShowsNewArrivalsOnceALearnedModelIsLive RED→GREEN (content and learned are now blended)
- search suggestions had stopped being cached — CatalogApiTest.suggestionsAreCached RED→GREEN
- the funnel could show "450% of bag adders" — OverviewCards paidStepHasNoShareBecauseItCountsEveryBuyer RED→GREEN

## Deferred minors

- "running…" sticks on the suggestions page when run now is pressed during another run, until a reload
- a crash mid-run leaves a RUNNING row until the next run
- a collection discount doesn't refresh price bands until a product changes
- the `daze_aid` cookie lasts 365 days against consent's 180
- every picked-for-you call reloads all embeddings from the database
- an admin who accepted cookies is tracked under an anonymous id
