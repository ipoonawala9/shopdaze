# Plan 4b: Storefront Refresh Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The shop gets a short menu (home, categories on hover, collections, about) that sits see-through over the full-screen hero, a collections page, a home page led by the current collection, product photos that can be browsed on the grid and in a full-screen viewer, and account forms with a country-code dropdown and city/state filled in from the pincode.

**Architecture:**
- **Menu data comes from the server.** A small server component reads `/api/categories` through the existing cached `serverFetch` and passes it into the client header as a slot. The header reads the path (for the see-through look on `/`) inside `<Suspense>`, as `NavLinks` does today.
- **Product media.** Product cards gain a `photos` list from the API and become a native scroll-snap strip with arrows. The product page keeps its gallery and opens a new full-screen viewer that also plays videos.
- **Pincodes are static files.** A build script turns the government pincode directory into small JSON files under `public/pincodes/`. The form fetches the one file it needs. No API, no database, no third party at runtime.
- **Phones are stored as E.164** (`+919284830809`) for accounts. Delivery addresses keep a 10-digit Indian mobile number, because the courier delivers only in India.

**Tech Stack:** Plans 1–4's stack. No new runtime dependencies.

**Spec:** `docs/specs/2026-11-27-daze-store-design.md` (§7 catalogue, product page, cart and checkout; §8 customer data; §9 visual design) plus the developer's requests of 1 Dec 2026, reproduced here:

1. Menu: a "home" button; no product types on the bar; a "categories" item that opens a dropdown of categories on hover, like bonkerscorner.com; a separate page for everything.
2. Home: remove "summer, but make it dazé"; title "what's on the menu?" without "collection 1", then its products.
3. Menu: a "collections" item opening a page of all collections; the upcoming one is "christmas".
4. First hero banner full screen with the menu see-through over it. (The banners, 7.5 s timing, arrows and admin editing are already built.)
5. On a product, a complete full-screen view where you can move to the next image; on product lists, browse a product's images without opening it, like bonkerscorner.com.
6. Account form: a country-code dropdown on the phone number; entering a pincode fills in state and city (`411037` → Maharashtra, Pune).

## Global Constraints

- Plans 1–4's Global Constraints still apply: lowercase UI copy, palette and fonts, integer paise, ProblemDetail errors, `prefers-reduced-motion` respected, mobile first (375 px, no sideways scroll), visible keyboard focus.
- **Next.js 16:** read `frontend/node_modules/next/dist/docs/` before using a Next API. `usePathname` / params inside `<Suspense>`, no segment config. Hidden previous routes stay mounted, so e2e uses `:visible`. The lint rule against setState in effects is enforced.
- Storefront routes live in `src/app/(shop)/`. `internal/`, `api/`, `admin-console/` and `proxy.ts` are not touched.
- **Sizes of things:** at most 6 photos per product card; hero 100svh minus the announcement bar; interactive targets at least 24 × 24 px.
- **Indian addresses only:** address phones stay 10 digits starting 6–9. State must be one of `INDIAN_STATES`.
- Migrations start at **V27**.
- **Downloading the pincode file needs the developer's yes** (file, source and size stated) before Task 7's Step 1.

## Deviations and scope calls (recorded so the developer can check them)

1. **"about" stays in the menu.** The request named home, categories and collections; about is the brand story and has no other prominent link.
2. **The home section shows the first live collection in the admin's sort order** that has products, under its own name. Reordering collections in the console changes it. No new setting.
3. **Signup asks for a phone (required in the form, optional in the API)** and offers an optional delivery address. The address is saved to the address book after the account exists, so a problem with it never loses the account.
4. **Delivery addresses show a fixed +91.** The courier needs an Indian number for the person receiving the parcel.
5. **City is the postal district**, tidied for big cities (Bengaluru, Delhi, Gurugram, Noida, Mumbai…). It's a starting point: the shopper can change both fields.
6. **The "christmas" collection is seeded as coming soon** with no products, so it shows on day one. The admin edits it from the console.
7. **Published products in a "coming soon" collection can still be bought** (Plan 4's recorded ruling; the developer hasn't chosen otherwise).
8. **OTP sign-in and Blue Dart are not here** (Plans 4c, 4d).

## Review Focus

1. **Opening the categories menu without a mouse, and moving the mouse from the button into the panel.** Click, Enter and Escape work, the panel doesn't close on the way in, and focus returns to the button. Test: Task 1 `clickOpensEscapeClosesAndRefocuses`, `movingIntoThePanelKeepsItOpen`.
2. **The see-through header anywhere it would be unreadable:** other pages, after scrolling, with the menu or the categories panel open. It's solid there. Test: Task 1 `solidOffHome`, `solidAfterScroll`, `solidWhileCategoriesOpen`.
3. **Phone numbers typed or pasted in odd ways:** `+91 98765 43210` pasted with +91 already chosen, a leading 0, spaces and dashes, a +1 or +971 number, an existing 10-digit number saved before this plan. Test: Task 6 `pastedCountryCodeIsNotDoubled`, `PhoneNumbersTest`, `existingNumbersBecomeE164`.
4. **Pincode autofill:** an unknown pincode, the file failing to load, a slow answer for an old pincode arriving after a new one, and a city the shopper typed themselves. The form always stays usable and a typed value is never overwritten. Test: Task 7 `unknownPincodeLeavesFields`, `failedLoadLeavesFields`, `staleAnswerIgnored`, `typedCityIsKept`.
5. **Products with no photo, one photo or only a first-sorted video, and swiping a card.** No empty arrows, no broken image, and a swipe doesn't open the product. Test: Task 4 `onePhotoHasNoArrows`, `noPhotoShowsBlank`, `arrowsDontNavigate`; Task 5 `videoPlaysInViewer`.

---

## File structure (new or changed)

```
frontend/src/
├─ lib/        site.ts (NAV), menu-store.ts, types.ts, dial-codes.ts, phone.ts, pincodes.ts
├─ components/layout/  Header.tsx, NavLinks.tsx, MobileMenu.tsx, SiteChrome.tsx, ShopFrame.tsx,
│                      CategoriesMenu.tsx (client panel), CategoriesNav.tsx (server loader)
├─ components/collections/ CollectionCard.tsx, CollectionChips.tsx
├─ components/home/    TheDrop.tsx → FeaturedCollection.tsx, Hero.tsx (under the header)
├─ components/product/ ProductCard.tsx, CardPhotos.tsx, Gallery.tsx, MediaViewer.tsx
├─ components/ui/      PhoneField.tsx
├─ components/account/ AddressFields.tsx, AddressForm.tsx, ProfileForm.tsx
├─ components/auth/    AuthForm.tsx, SignupAddress.tsx
└─ app/(shop)/         collections/page.tsx, collections/[slug]/page.tsx, page.tsx
frontend/scripts/build-pincodes.mjs, frontend/public/pincodes/*.json
frontend/e2e/          browse.spec.ts, account.spec.ts, admin.spec.ts
backend/src/main/java/com/daze/
├─ catalog/    ProductSearchRepository.java, dto/ProductCard.java
├─ common/     PhoneNumbers.java
├─ auth/       AuthService.java, AuthController.java, dto/SignupRequest.java
├─ user/       AccountService.java
└─ inventory/  E2eStockReset.java
backend/src/main/resources/db/migration/ V27__collections_refresh.sql, V28__phone_e164.sql
```

---

### Task 1: The menu and the see-through header

**Files:**
- Create: `lib/menu-store.ts`, `components/layout/CategoriesNav.tsx`, `components/layout/CategoriesMenu.tsx`
- Modify: `lib/site.ts`, `components/layout/{Header,NavLinks,MobileMenu,SiteChrome,ShopFrame}.tsx`, `components/home/Hero.tsx`, `components/layout/Logo.tsx`, `app/globals.css`
- Test: `components/layout/CategoriesMenu.test.tsx`, `components/layout/Header.test.tsx`, `components/layout/MobileMenu.test.tsx`, `components/home/Hero.test.tsx` (extend)

**Interfaces:**
- `NAV` becomes `[{ href: "/", label: "home" }, { href: "/collections", label: "collections" }, { href: "/about", label: "about" }]`. The categories item is rendered between "home" and "collections" from its own component.
- `useMenu` (zustand): `{ categoriesOpen: boolean; setCategoriesOpen(open: boolean): void }`.
- `CategoriesNav({ variant }: { variant: "bar" | "drawer" })` (server): `await connection()`, reads `serverFetch<Category[]>("/api/categories")`, keeps those with `productCount > 0`, and on any error uses `[]`. It renders `CategoriesMenu categories={…} variant={variant}`.
- `SiteChrome` and `Header` take `categories: ReactNode` and `drawerCategories: ReactNode` slots; `ShopFrame` fills each with `<Suspense fallback={…}><CategoriesNav variant=…/></Suspense>`. The bar's fallback is a plain link "categories" to `/categories`.
- `CategoriesMenu` bar variant:
  - a `<button aria-expanded aria-controls>` "categories" with a chevron
  - opens on mouse enter of the button or panel (`pointerType === "mouse"` only), closes 150 ms after leaving both; click and Enter toggle; Escape closes and refocuses the button; following a link, focus leaving both, or a route change closes it
  - the panel is a full-width cream sheet under the header: a column with "shop all" (`/shop`), each category (`/shop/{slug}`), and "see all categories" (`/categories`); beside it, image tiles for the first two categories that have an `imageUrl`
- Drawer variant: an accordion with the same links.
- `Header`:
  - `overlay = pathname === "/" && !scrolled && !categoriesOpen && !mobileMenuOpen`. `overlay` sets `data-overlay="true"`, no background, cream text and icons, and a logo drop shadow. Otherwise today's solid cream.
  - The path is read in a child inside `<Suspense>` whose fallback is the solid header.
  - The header's height is a CSS variable `--header-h` set in `globals.css` (104 px from `sm`, 88 px below).
- `Hero`: `-mt-[var(--header-h)] h-[calc(100svh-2rem)] min-h-[540px]` with a top scrim (`from-ink/55`) tall enough for the menu. Dots become at least 24 × 24 px targets. A video's `autoPlay` attribute is added only after mount, so reduced-motion visitors never see it start.

- [ ] **Step 1: Write failing tests.**
  - `CategoriesMenu.test.tsx`: `listsCategoriesWithProductsOnly`, `hoverOpensForMouseOnly`, `movingIntoThePanelKeepsItOpen` (fake timers), `clickOpensEscapeClosesAndRefocuses`, `followingALinkCloses`, `noCategoriesStillOffersShopAll`.
  - `Header.test.tsx` (mock `usePathname`): `seeThroughOnHomeAtTop`, `solidOffHome`, `solidAfterScroll`, `solidWhileCategoriesOpen`; and the bar shows exactly home, categories, collections, about.
  - `MobileMenu.test.tsx`: `categoriesAccordionListsLinks`, `linkClosesTheDrawer`.
  - `Hero.test.tsx`: `dotsAreAtLeast24px` (class check), `noAutoplayAttributeBeforeMount` (renderToString has no `autoplay`).
- [ ] **Step 2:** Run `npx vitest run src/components/layout src/components/home`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces, loading the frontend-design skill first. Check 375, 768 and 1280 px in a browser: the hero's first buttons are visible without scrolling, and the menu is readable over the seeded photo.
- [ ] **Step 4:** Run `npx vitest run`, `npm run lint`, `npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(storefront): short menu with a categories dropdown and a see-through header over the hero`.

---

### Task 2: Collections page and coming-soon collections

**Files:**
- Create: `db/migration/V27__collections_refresh.sql`, `app/(shop)/collections/page.tsx`, `components/collections/{CollectionCard,CollectionChips}.tsx`
- Modify: `lib/types.ts` (`Collection`), `app/(shop)/collections/[slug]/page.tsx`
- Test: `components/collections/CollectionCard.test.tsx`, `catalog/CatalogApiTest` (or the existing collections API test; extend)

**Schema (V27):**
- `insert into collections (slug, name, description, state, teaser, sort_order) values ('christmas', 'christmas', null, 'COMING_SOON', 'coming soon', 10) on conflict (slug) do nothing;`
- `update collections set banner_url = '/lifestyle/group-1.webp' where slug = 'whats-on-the-menu' and banner_url is null;`

**Interfaces:**
- `type Collection = { slug: string; name: string; description: string | null; bannerUrl: string | null; isNew: boolean; discountPercent: number | null; state: "LIVE" | "COMING_SOON"; teaser: string | null }`.
- `CollectionChips({ collection })`: "coming soon" when `COMING_SOON`; otherwise "new" when `isNew` and `"{n}% off"` when `discountPercent`.
- `CollectionCard({ collection })`: a link to `/collections/{slug}` with the banner (or a blush panel with the name when there's none), the chips, the name, and the teaser or description.
- `/collections`: title "collections", every collection from `GET /api/collections` in order, a single card spanning full width when there's only one, and "new drops are on their way" when there are none.
- `/collections/[slug]`:
  - shows the chips and, when set, the banner
  - `LIVE`: as today, but `MenuCard` is left out when there are no products
  - `COMING_SOON`: teaser (or "coming soon"), then `JoinTheClub` under "be the first to know"; no menu card, filters or grid

- [ ] **Step 1: Write failing tests.**
  - `CollectionCard.test.tsx`: `comingSoonShowsTeaserAndNoDiscountChip`, `newAndDiscountChips`, `noBannerShowsName`.
  - Backend: `christmasIsListedAsComingSoon` — `GET /api/collections` includes `christmas` with `state COMING_SOON` after migrations.
- [ ] **Step 2:** Run `npx vitest run src/components/collections` and the backend class. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run the same, then the full `mvn -q test` (tests that count collections are updated to expect the seeded one), `npx vitest run`, `npm run lint`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(storefront): collections page with new, discount and coming-soon collections`.

---

### Task 3: Home page led by the current collection

**Files:**
- Create: `components/home/FeaturedCollection.tsx` (replaces `TheDrop.tsx`)
- Modify: `app/(shop)/page.tsx`; delete `components/home/TheDrop.tsx`
- Test: `components/home/FeaturedCollection.test.tsx`

**Interfaces:**
- `pickFeatured(collections: Collection[], load: (slug: string) => Promise<ProductPage>): Promise<{ collection: Collection; page: ProductPage } | null>`, exported for the test: the first `LIVE` collection, in order, whose page has at least one product; looks at no more than 3.
- `FeaturedCollection` (server): `Section title={collection.name}` with no kicker, `CollectionChips`, "see it all" → `/collections/{slug}`, and `ProductGrid` of up to 6 products (`/api/products?collection={slug}&pageSize=6`). With none, it shows the newest 6 products under "shop all" (`/api/products?sort=newest&pageSize=6`).
- The home page's Suspense fallback keeps the title "what's on the menu?".

- [ ] **Step 1: Write failing tests:** `skipsComingSoonAndEmptyCollections`, `stopsAfterThree`, `titleIsTheCollectionNameWithNoKicker`.
- [ ] **Step 2:** Run `npx vitest run src/components/home`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run `npx vitest run`, `npm run lint`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(storefront): home leads with the current collection`.

---

### Task 4: Browse a product's photos on the grid

**Files:**
- Create: `components/product/CardPhotos.tsx`
- Modify: `catalog/dto/ProductCard.java`, `catalog/ProductSearchRepository.java`, `lib/types.ts`, `components/product/ProductCard.tsx`
- Test: `components/product/CardPhotos.test.tsx`, `components/product/ProductCard.test.tsx` (update), the existing product-list API test (extend)

**Interfaces:**
- API: `ProductCard` gains `List<String> photos` (IMAGE rows only, sort order, at most 6), appended last (not `images`: `ProductDetail` already uses that name for its media). `image` and `hoverImage` stay. One subquery per row: `array(select i.url … kind = 'IMAGE' order by i.sort_order, i.id limit 6)`.
- `ProductCardData` gains `photos: string[]`; `ProductDetail` becomes `Omit<ProductCardData, "photos"> & {…}` (its API shape doesn't change).
- `CardPhotos({ href, name, photos, alt, soldOut, priority })`:
  - a horizontal scroll-snap strip inside a link to `href` with `tabIndex={-1} aria-hidden="true"` (the name below is the real link)
  - with 2+ photos: "previous photo of {name}" / "next photo of {name}" buttons outside the link, visible on hover or keyboard focus for a mouse, always reachable by keyboard; dots below the photo; swipe is native scrolling
  - photos after the first load lazily, and only once the card has been hovered, focused or scrolled
  - with a mouse, hovering shows the second photo and leaving returns to the first (spec §9), unless the arrows were used during that hover
  - the arrows call `preventDefault` / `stopPropagation`, so they never open the product; the strip has `data-lenis-prevent`
- `ProductCard` keeps its price, name and "sold out" label; the name is the only accessible link.

- [ ] **Step 1: Write failing tests.**
  - `CardPhotos.test.tsx`: `onePhotoHasNoArrows`, `noPhotoShowsBlank`, `arrowsDontNavigate`, `nextThenPreviousMoveTheStrip`, `laterPhotosLoadOnlyAfterInteraction`, `hoverShowsSecondPhotoForMouse`.
  - `ProductCard.test.tsx`: `nameIsTheOnlyAccessibleLink`.
  - Backend: `cardsCarryUpToSixPhotosAndNoVideos`.
- [ ] **Step 2:** Run those tests. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run the full `mvn -q test`, `npx vitest run`, `npm run lint`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(storefront): browse a product's photos from the product grid`.

---

### Task 5: Full-screen product viewer, with videos

**Files:**
- Create: `components/product/MediaViewer.tsx`
- Modify: `components/product/Gallery.tsx`, `app/(shop)/products/[slug]/page.tsx`, `components/ui/useFocusTrap.ts` only if needed
- Test: `components/product/MediaViewer.test.tsx`, `components/product/Gallery.test.tsx`

**Interfaces:**
- `type Media = { url: string; alt: string; kind?: "IMAGE" | "VIDEO"; posterUrl?: string | null }`.
- `MediaViewer({ media, name, index, onIndex, onClose }: { media: Media[]; name: string; index: number | null; onIndex(i: number): void; onClose(): void })`:
  - `index === null` renders nothing; otherwise a `fixed inset-0` dialog (`aria-label` = name) in ink, above the header, using `useFocusTrap`
  - the current item at `object-contain`, the full width and height of the screen; photos at `sizes="100vw"`
  - with 2+ items: "previous" / "next" buttons, a "2 / 6" counter, arrow keys, swipe (40 px, mostly horizontal), wrapping at the ends; a close button and Escape
  - a video plays with `controls playsInline` and its poster, and pauses when the viewer moves on or closes
- `Gallery` shows every item in order, videos included (poster with a play mark on both the mobile strip and the desktop grid). Tapping or clicking any item opens the viewer at it. The old zoom `Modal` is removed.

- [ ] **Step 1: Write failing tests.**
  - `MediaViewer.test.tsx`: `opensAtTheChosenItem`, `nextAndArrowKeysWrap`, `escapeCloses`, `videoPlaysInViewer` (video element with controls and poster), `oneItemHasNoArrows`.
  - `Gallery.test.tsx`: `clickingAPhotoOpensTheViewer`, `videoShowsItsPoster`.
- [ ] **Step 2:** Run `npx vitest run src/components/product`. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces.
- [ ] **Step 4:** Run `npx vitest run`, `npm run lint`, `npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(storefront): full-screen product viewer with videos`.

---

### Task 6: Phone numbers with a country code

**Files:**
- Create: `db/migration/V28__phone_e164.sql`, `common/PhoneNumbers.java`, `lib/dial-codes.ts`, `lib/phone.ts`, `components/ui/PhoneField.tsx`
- Modify: `auth/dto/SignupRequest.java`, `auth/AuthController.java`, `auth/AuthService.java`, `user/AccountService.java` (`updateProfile`), `components/auth/AuthForm.tsx`, `components/account/ProfileForm.tsx`, `components/account/AddressForm.tsx` (fixed "+91" prefix)
- Test: `common/PhoneNumbersTest.java`, `user/AccountApiTest.java`, `auth/AuthFlowTest.java` (extend), `lib/phone.test.ts`, `components/ui/PhoneField.test.tsx`, `components/auth/AuthForm.test.tsx` (extend or create)

**Schema (V28):** `update users set phone = '+91' || phone where phone ~ '^[6-9][0-9]{9}$'`

**Interfaces:**
- `PhoneNumbers.normalise(String raw): String` → E.164 or null when blank:
  - strips spaces, `-`, `(`, `)`, `.`; a leading `00` becomes `+`
  - no `+` → must satisfy `IndianPhone` → `+91…`
  - `+91…` → the rest must satisfy `IndianPhone`
  - otherwise `^\+[1-9]\d{6,14}$`
  - else `BadRequestException("enter a valid mobile number with its country code")`
- `SignupRequest` gains `@Size(max = 24) String phone` (optional); `AuthService.signup(email, password, name, phone)` normalises it before hashing. `updateProfile` uses `PhoneNumbers`. Addresses keep `IndianPhone`.
- `DIAL_CODES: { iso: string; name: string; dial: string }[]`: India first, then every country alphabetically; when two share a dial code the main one comes first in lookups (`1` → US, `7` → RU, `44` → GB).
- `lib/phone.ts`: `splitPhone(e164: string | null): { iso: string; national: string }` (longest matching dial; default IN) and `joinPhone(iso, national): string | null` (strips formatting and a leading 0; a national part that already starts with `+` or with the chosen dial code plus a full-length number isn't doubled).
- `PhoneField({ id, label, value, onChange, error, required })`: a labelled select ("country code", options `"+91 · India"`) beside a `tel` input; `value`/`onChange` are E.164 strings.
- Signup form: full name, email, mobile number (required), password. Profile form uses `PhoneField` (optional). `AddressForm` shows a non-editable "+91" before the mobile number.

- [ ] **Step 1: Write failing tests.**
  - `PhoneNumbersTest`: `indianFormsBecomeE164` (`9876543210`, `098765-43210`, `+91 98765 43210`, `0091…`), `keepsOtherCountries` (`+1 415 555 0132`, `+971501234567`), `rejectsNonsense` (`12345`, `+0123`, `+91 12345 67890`).
  - `AccountApiTest`: expectations become E.164; `existingNumbersBecomeE164` (insert a 10-digit number, run V28's statement, read it back).
  - `AuthFlowTest`: `signupStoresPhone`, `signupWithoutPhoneStillWorks`, `badPhoneIs400`.
  - `phone.test.ts`: `splitsIndia`, `longestDialWins` (`+971…` vs `+97…`), `pastedCountryCodeIsNotDoubled`, `stripsLeadingZero`; `DIAL_CODES` has unique iso codes, numeric dials, and the spot values IN 91, US 1, GB 44, AE 971, SG 65, AU 61.
  - `PhoneField.test.tsx`: `changingCountryKeepsTheNumber`. `AuthForm.test.tsx`: `signupNeedsAPhone`, `sendsE164`.
- [ ] **Step 2:** Run those tests. Expected: FAIL.
- [ ] **Step 3: Implement** per the Interfaces. Check that Razorpay's prefilled contact and the console's customer page show the number sensibly.
- [ ] **Step 4:** Run the full `mvn -q test`, `npx vitest run`, `npm run lint`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(account): phone numbers with a country code`.

---

### Task 7: City and state from the pincode

**Files:**
- Create: `frontend/scripts/build-pincodes.mjs`, `frontend/public/pincodes/*.json` (generated, committed), `lib/pincodes.ts`, `components/account/AddressFields.tsx` (the fields and their validation, moved out of `AddressForm` so both forms use them), `components/auth/SignupAddress.tsx`
- Modify: `components/account/AddressForm.tsx`, `components/auth/AuthForm.tsx`, `docs/` (a short `docs/pincodes.md`: source, licence, how to refresh)
- Test: `lib/pincodes.test.ts`, `scripts/build-pincodes.test.ts`, `components/account/AddressForm.test.tsx` (extend or create), `components/auth/SignupAddress.test.tsx`

**Prerequisite:** the All India Pincode Directory CSV (Department of Posts, data.gov.in, Government Open Data Licence). Ask the developer before downloading, naming the exact file, source and size, or use a copy they provide. The CSV isn't committed. Without it, do everything except the generated files and report the task as blocked on the data.

**Interfaces:**
- `node scripts/build-pincodes.mjs <csv> <outDir>`:
  - reads `Pincode`, `District` and `StateName` by header name, case-insensitively
  - per pincode, the most common (district, state) pair; ties go alphabetically
  - district → title case, then the tidy map: Mumbai Suburban → Mumbai; Bangalore / Bengaluru Urban → Bengaluru; Gurgaon → Gurugram; Gautam Buddha Nagar → Noida; every Delhi district → Delhi; Kamrup Metro → Guwahati; Ahmadabad → Ahmedabad
  - state → one of `INDIAN_STATES` through an alias map (Orissa, Pondicherry, Chattisgarh, Uttaranchal, `&` for "and", the two former Dadra and Daman territories…); an unknown state stops the script and lists it
  - writes `{aa}.json` per first two digits: `{"411037":["Pune","Maharashtra"], …}` with sorted keys; prints totals
- `lookupPincode(pin: string): Promise<{ city: string; state: string } | null>`: fetches `/pincodes/{aa}.json` once per prefix and keeps it; a bad pin, 404 or network error → `null` (a failed fetch isn't remembered).
- `AddressFields({ draft, errors, onChange })` renders the fields with no `<form>`; `validateAddress(draft): Record<string, string>` lives beside it. Autofill in `AddressFields`:
  - the pincode comes before city and state
  - at 6 valid digits, look it up; fill city and state when each is empty **or still holds the last autofilled value**
  - a newer pincode makes an older answer ignored; both fields stay editable
  - a quiet line under the pincode: "we filled in {city}, {state} — change it if that's not right", or nothing when unknown
- `SignupAddress`: a "add your delivery address now (optional)" disclosure in the signup form using `AddressFields` (mobile number prefilled when the account phone is +91). After signup succeeds, `POST /api/account/addresses`; if that fails, go on to the account with "your account is ready — we couldn't save the address, add it here", linking to `/account/addresses`.

- [ ] **Step 1: Write failing tests.**
  - `build-pincodes.test.ts` (a small inline CSV): `mostCommonDistrictWins`, `tidiesCitiesAndStates`, `unknownStateStops`.
  - `pincodes.test.ts`: `findsAPincode`, `unknownIsNull`, `networkErrorIsNullAndRetried`, `oneFetchPerPrefix`; and, against the committed files, `realData` (`411037` → Pune, Maharashtra; `400050` → Mumbai, Maharashtra; every state in `INDIAN_STATES`; at least 18 000 pincodes).
  - `AddressForm.test.tsx`: `fillsCityAndState`, `unknownPincodeLeavesFields`, `failedLoadLeavesFields`, `staleAnswerIgnored`, `typedCityIsKept`.
  - `SignupAddress.test.tsx`: `addressIsOptional`, `failedAddressStillFinishesSignup`.
- [ ] **Step 2:** Run those tests. Expected: FAIL.
- [ ] **Step 3: Implement**, then generate the files from the approved CSV.
- [ ] **Step 4:** Run `npx vitest run`, `npm run lint`, `npm run build`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(account): city and state filled in from the pincode`.

---

### Task 8: Browser tests, local clean-up and docs

**Files:**
- Modify: `e2e/browse.spec.ts`, `e2e/support/helpers.ts` (signup and address steps), `e2e/admin.spec.ts`, `inventory/E2eStockReset.java`, `docs/superpowers/plans/README.md`
- Create: `e2e/account.spec.ts`
- Test: the specs themselves; `inventory/E2eStockResetTest` (or the existing one, extended)

**Interfaces:**
- `helpers.ts`: `signupVerified` fills the mobile number; `buyOne` fills the pincode before city and state and still sets both explicitly.
- `browse.spec.ts`:
  - `"menu opens categories and reaches dresses"` (hover, then click "dresses"; also with the keyboard)
  - `"header is see-through on home and solid on shop"`
  - `"collections page lists christmas as coming soon"`
  - `"browse photos on a card, then full screen"` (card arrows don't navigate; open the product; open the viewer; next; Escape)
  - the existing four keep their intent with updated selectors, and the mobile check adds `/collections`, `/collections/christmas` and `/signup`
- `account.spec.ts` `"signup with a UAE number and an address from a pincode"`: choose +971, add the address section, type `411037`, see Pune and Maharashtra filled, create the account, find the address under `/account/addresses`.
- `admin.spec.ts` archives the product it created at the end, through the console.
- `E2eStockReset` (e2e profile only) also archives any ACTIVE product whose name starts with `e2e top ` at boot, so leftovers from earlier runs disappear from the local shop. Its test proves other products are untouched.
- Roadmap: Plan 4b "built".

- [ ] **Step 1: Write the failing specs and the reset test.**
- [ ] **Step 2:** Run `npx playwright test e2e/browse.spec.ts e2e/account.spec.ts`. Expected: FAIL where the new specs need selectors or data not yet in place.
- [ ] **Step 3: Implement** the helpers, reset and any small product fix the specs reveal (test first; list each in the report).
- [ ] **Step 4:** Run the full `mvn -q test`, `npx vitest run`, `npm run lint`, `npm run build` and `npx playwright test`. Expected: all PASS. Then a browser check of home, /shop, a product, /collections and /signup at 375 and 1280 px.
- [ ] **Step 5: Commit** `test(e2e): refreshed storefront, signup with phone and pincode`.

---

## Not in this plan

- OTP sign-in: Plan 4c, waiting on GoKwik's answer.
- Blue Dart: Plan 4d, waiting on API keys.
- Stopping sales of products in coming-soon collections: waiting on the developer's choice.
- Quick "add to bag" on the product grid (the reference site has one): not asked for; needs a size choice on the card.
- Reviews, wishlist and other spec non-goals.
