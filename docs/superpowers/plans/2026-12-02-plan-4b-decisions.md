# Plan 4b decisions log

Rulings made while building the storefront refresh, in order, then what was found and left. From the build ledger.

## Rulings

- Ruling: branch in the main checkout, not a worktree — same as Plans 2–4, merged that way — cost if wrong: none.
- Task 1: Ruling: footer keeps its shop links as SHOP_LINKS (NAV no longer has them); MobileMenu rendered outside <header> (a blurred bar traps fixed children) — cost if wrong: none
- Task 6: Ruling: only +91 typed without "+" is de-duplicated (12 digits starting 91); other countries only when pasted with + or 00 — national lengths vary — cost if wrong: a doubled code the shopper can see and fix
- Task 6: Ruling: pasting a full international number switches the country select to match — otherwise the box would show +91 beside a UAE number — cost if wrong: none
- Task 7: Ruling: vitest include gains scripts/**/*.test.ts so the builder is tested where it lives — cost if wrong: none
- Task 7: Ruling: Leh/Kargil rows under J&K become Ladakh (older directory files predate 2019) and all Delhi districts become "Delhi" — cost if wrong: editable field
- Task 7: Ruling: an opened but untouched address section is ignored; a partly filled one is checked before the account is created — cost if wrong: none
- Task 8: Ruling: the new browser specs passed on their first run (features were already built), so there is no RED for them; auth.spec was the one that failed (signup now needs a phone) and was updated — cost if wrong: weaker evidence for those specs
- Final: Ruling: pincode rows whose state is an outlier in its 3-digit area are left out rather than corrected (union-territory enclaves exempt) — a blank is safer than a wrong state — cost if wrong: that pincode is typed by hand
- Final: Ruling: the solid header on the home error page comes from the error page saying so (a store flag), not from the hero announcing itself — announcing would flash a solid bar on every normal load — cost if wrong: another hero-less "/" state would need the same flag
- Final: Ruling: the new copy goes in V29 (V27 already ran on the local database) — cost if wrong: none
- Final: Ruling: "declined to judge" items stand — iOS Safari specifics, browser autofill of the country select, Firefox focus of scroll containers, coming-soon purchases (developer's choice), 768 px, collection banners from the console — cost if wrong: low

## Fixed in the final review's pass

- strip was a keyboard stop inside an aria-hidden link — theStripIsNotAKeyboardStop + e2e "browse photos" RED→GREEN
- 38 px dead zone between "categories" and its panel — theHoverAreaReachesThePanel + e2e slow-hand path RED→GREEN (close delay 300 ms)
- panel couldn't be closed by tapping elsewhere / Escape on a hover-opened panel — tapOutsideCloses, escapeClosesAHoverOpenedPanel RED→GREEN
- see-through header over the home error page — solidWhenHomeHasNoHero, tellsTheHeaderThereIsNoHero RED→GREEN; hero fallback gets a scrim
- launched collection still saying "coming soon" — aLaunchedCollectionDropsItsTeaser, christmasIsListedAsComingSoon RED→GREEN (V29 also drops "collection 1 … 25% off" from the seeded description)
- wheel over card photos leaving Lenis — data-lenis-prevent-horizontal, theStripIsNotAKeyboardStop RED→GREEN
- panning a zoomed photo moving to the next — panningAZoomedPhotoDoesNotMoveOn RED→GREEN
- wrong states and noisy city names in the pincode data — cleansDirectoryNoise, leavesOutAStateThatDoesNotBelongThere, realData RED→GREEN (6 pincodes left out)
- "+91null" stored for punctuation-only phones — PhoneNumbersTest.rejectsNonsense RED→GREEN
- an unknown pincode keeping the previous pincode's autofilled city/state — unknownPincodeClearsWhatWeFilled RED→GREEN

## Deferred minors

- openedByHover not reset on close; hover over a keyboard-open panel can close it under focus
- card index can lose a quick second "next" during smooth scroll; arrows hidden for coarse-pointer keyboards (iPad)
- a vertical scroll starting on a card loads its other photos
- viewer with a single video traps Tab on "close"; neighbours not preloaded; "play … full screen" doesn't start playback
- role=status hint hidden while empty may not announce; editing a saved address never hints at a mismatching city
- hero scrim contrast with very bright banners; hero 2rem short with no announcement; +1/+7/+44 shown as US/RU/GB; profile phone errors shown at the top; signup address section can't be collapsed
