# Next 6 build issues, batch 2 (planning for #155)

Each section is ready to paste as a GitHub issue. Same format as `next-6.md` (PR #144). Goal: installs, retention and Pro conversion (USD 9.99 one-time, 75-recipe free limit) at no running cost.

**Duplicate check.** Written against `main` at 4c8a6e9. All six items in `next-6.md` have shipped and are not repeated: #145 Cook again row, #146 Cook mode step restore, #147 merged week ingredients, #148 share as image, #149 migration chain test and destructive-migration guard, #150 large-font layouts and cached thumbnails. Also already in the app: sort, grid, favorites and category filters, search, Cook mode timers and ingredient drawer, cook feedback, duplicate recipe, shopping Undo, meal plan, Pro prompts, share footer, In-App Review, backup hardening, text share target (links from the browser), servings scaling (`QuantityScaler`), and the Recipes top-bar counter "N of 75 recipes" (`recipes_counter`, shown to non-Pro users, tappable to Pro, red at the limit, `RecipeListScreen.kt:185-198`) plus the at-limit `LimitBanner` (`recipes_limit_banner`).

**Flagged changes.** None of the six needs a Room migration, a backup-format change, a billing change or a security/permission change. That includes no new manifest permission and no new exported component. Items 1, 2 and 3 compute their result at display time on purpose, to avoid a new DB column. Anything that looked like it needed one was left out (see "Considered and left out").

Constraints for all six: no `versionCode` or `versionName` change, no workflow or secret change, no billing-price change, no new paid service or dependency. Run `./gradlew assembleDebug testDebugUnitTest lint` before the PR and paste the summary in the PR body. All new strings go in all 6 locales (`values`, `-de`, `-es`, `-fr`, `-it`, `-pt-rBR`). Analytics events carry no recipe titles or other user data.

Order is by expected impact.

---

## 1. Installs/UX: show ingredient amounts in metric or US units (display only)

**Problem.** Many recipes people import or paste are written in cups, ounces and °F, while five of the six app locales (de, es, fr, it, pt-BR) cook in grams, millilitres and °C. Today the user has to convert by hand mid-cook. Imported recipes are the main way new users fill the app, so this removes a real reason to uninstall.
**Scope.**
- Add a Settings option "Ingredient units": "As written" (default), "Metric", "US". Store it in DataStore (`SettingsRepository`), not in Room.
- Convert at display time only, on recipe detail and Cook mode ingredient lists, using a new pure `domain/UnitConverter.kt` that reuses `QuantityScaler.split` and `parse` (no second parser). Never change the stored text, and never convert in backups, exports or text shares.
- Supported: cup, tbsp, tsp, fl oz, pint, quart, oz, lb to ml, l, g, kg and back; °F and °C inside step text is out of scope.
- Weight vs volume is never mixed ("1 cup flour" is not converted to grams, since that needs density). Lines that cannot be parsed, have no unit, or use an unsupported unit are shown as written.
- Round to a sensible precision (for example 237 ml becomes 240 ml, 1.5 oz becomes 43 g). Servings scaling still applies first.
- Free for everyone.
- Out of scope: density-based cup-to-gram tables, converting temperatures, and a per-recipe override.

**Acceptance criteria.**
- With "Metric", "2 cups milk" shows about "475 ml" and "1 lb butter" shows about "454 g". With "US", "250 g sugar" shows about "8.8 oz".
- "As written" shows exactly the stored line.
- "1 cup flour" stays in cups under Metric (volume to weight is not guessed).
- Fractions ("1/2", "1 1/2", "½") convert correctly. Lines such as "salt to taste" are untouched.
- The choice survives an app restart. Stored recipe text is unchanged.

**Tests.**
- `UnitConverterTest`: each supported unit both ways, fractions, rounding, unsupported unit, no unit, mixed weight and volume, scaled amounts.
- `SettingsRepositoryTest`: default and persistence.
- Compose/Robolectric test that detail shows the converted line while the Edit screen shows the original.

**Files touched.** new `domain/UnitConverter.kt`, `data/SettingsRepository.kt`, `ui/settings/SettingsScreen.kt` and `SettingsViewModel.kt`, `ui/recipe/RecipeDetailScreen.kt`, `ui/recipe/CookModeScreen.kt`, `res/values*/strings.xml`, tests above.

---

## 2. Retention/UX: group the shopping list by store section

**Problem.** The shopping list is a flat list in the order items were added. After "add week to shopping list" it is a mix of produce, dairy and pantry items, so the shopper walks the store back and forth. A grouped list is the difference between "I use this in the shop" and "I use a notes app". Shopping is the weekly return-visit habit.

**Scope.**
- Group unchecked items under headers (Produce, Dairy and eggs, Meat and fish, Bakery, Pantry, Frozen, Other) with a keyword classifier in a new pure `domain/AisleClassifier.kt`. Compute the group at display time from `ShoppingItemEntity.text`. Do not add a column and do not change `position`.
- Keyword lists per locale (the 6 app locales) in string arrays so they can be translated. Matching is case-insensitive and ignores quantity and unit words (reuse `QuantityScaler.split`). Anything unmatched goes to "Other", which is always last.
- A Settings or list-menu switch "Group by store section" (DataStore, default on). Off shows today's flat order.
- Checked items stay in their existing checked section. Undo, remove and share keep working. Shared text lists items in the same group order only when grouping is on.
- Free for everyone.
- Out of scope: user-editable sections, drag between sections, store-specific ordering.

**Acceptance criteria.**
- "2 onions", "milk" and "chicken thighs" land under Produce, Dairy and eggs, and Meat and fish.
- An unknown item appears under Other, never dropped. An empty group shows no header.
- Toggling grouping off restores the previous order exactly. Item `position` values are not rewritten.
- Headers are exposed as headings for TalkBack; no layout break at font scale 2.0.

**Tests.**
- `AisleClassifierTest`: keywords per locale, quantity and unit stripping, plural forms, unknown items, mixed case.
- `ShoppingListViewModelTest`: grouping on and off, checked items, Undo.
- Compose test in the style of `LayoutRegressionTest` for headers at fontScale 2.0.

**Files touched.** new `domain/AisleClassifier.kt`, `ui/shopping/ShoppingListViewModel.kt`, `ui/shopping/ShoppingListScreen.kt`, `data/SettingsRepository.kt`, `res/values*/strings.xml` (labels and keyword arrays), tests above.

---

## 3. Retention/UX: "Quick" and "Not cooked yet" filters on the Recipes tab

**Problem.** Once a user has 30+ recipes the list is a long scroll. The question at 6pm is "what can I make in 30 minutes?" or "what have I saved but never tried?". The data is already there (`totalMinutes`, `lastCookedAt`), but the only filters are favorites and category. Helping people actually cook from the box is what keeps them past week two.

**Scope.**
- Add two filter chips next to the favorites filter: "Under 30 min" (`totalMinutes` or, when null, `prepMinutes + cookMinutes`, is at most 30) and "Not cooked yet" (`lastCookedAt IS NULL`). They can combine with each other, with search and with the category filter.
- Recipes with no time at all are excluded from "Under 30 min" (never guess).
- Count the chips in `hasActiveFilters`, so "Clear search and filters" resets them and the Cook again row hides, as for the other filters (see #145).
- Filter state is not persisted across restarts. It survives rotation and process death with the same mechanism the existing filters use.
- Empty result shows the existing "no matches" state with Clear.
- Free for everyone. Add a `filter_used` analytics event with a `target` param (`quick` or `uncooked`).
- Out of scope: a custom time slider, sorting by time, any new DB column or migration. Do the filter in the existing query or in memory in the ViewModel.

**Acceptance criteria.**
- A 25-minute recipe appears under "Under 30 min", a 45-minute one does not, and one with no time does not.
- A recipe cooked once never appears under "Not cooked yet".
- Chips combine with search and category (logical AND). Clear resets everything.
- Chip targets are at least 48dp and have content descriptions. No clipping at font scale 1.5.

**Tests.**
- `RecipeListViewModelTest`: both filters, the null-time rule, combinations, `hasActiveFilters`.
- `RecipeDaoTest` only if the query changes.
- Compose test that a chip toggles the list and Clear restores it.

**Files touched.** `ui/recipes/RecipeListViewModel.kt`, `ui/recipes/RecipeListScreen.kt`, `data/RecipeDao.kt` and `RecipeRepository.kt` (only if filtering moves into SQL), `analytics/Analytics.kt`, `res/values*/strings.xml`, tests above.

---

## 4. Pro conversion: make the existing recipe counter measurable and calmer at the limit

**Problem.** The Recipes top bar already shows `recipes_counter` ("N of 75 recipes", `RecipeListScreen.kt:185-198`) to every non-Pro user. It is built from `Limits.FREE_RECIPE_LIMIT`, turns red at the limit and is tappable to open Pro. A `LimitBanner` (`recipes_limit_banner`) also shows at the limit. So the meter is shipped and is not rebuilt here. Two gaps remain: (a) we cannot tell whether the counter ever drives a Pro view, because its tap logs nothing; (b) at the limit the counter turns error-red and the banner only says what is blocked, not that existing recipes are safe. Red text plus a block message reads like a trap and risks bad reviews.

**Scope (delta on the existing counter and banner only).**
- Keep the top-bar counter as is (position, text, visibility, tap target). Do not add a second counter or a list footer line.
- Log `pro_meter_tap` (no extra data) when the counter is tapped, and attribute the resulting Pro-screen view with the existing source param.
- At the limit, change the counter color from `error` red to a neutral emphasis color, and reword `recipes_limit_banner` to: "You've reached the free limit of 75 recipes. Your recipes are safe and stay on your device. Pro lets you add more." The number stays a format arg from `Limits.FREE_RECIPE_LIMIT`.
- Same wording style as the existing prompts: pay once, no subscription. No countdown, no dark patterns, no new popups. Existing recipes are never locked or hidden.
- Out of scope: any change to the limit, the price, the paywall, the other prompts (`recipe_cap_near`, `imports_3`, `cooked_week`) or the counter's visibility rules.

**Acceptance criteria.**
- Tapping the counter opens the Pro screen and logs exactly one `pro_meter_tap`. Pro users never see the counter, as today.
- At the limit the counter is not error-red, and the banner shows the new wording in all 6 locales.
- Below the limit, counter text and behavior are unchanged.
- Readable in dark theme and at font scale 2.0.

**Tests.**
- `RecipeListViewModelTest`: existing `showCounter` assertions still pass; add a case that the counter tap logs `pro_meter_tap` once.
- Compose test in the style of `TodayPlanCardTest` that tapping the counter calls `onOpenPro` and that the at-limit banner renders the new text.

**Files touched.** `ui/recipes/RecipeListScreen.kt`, `ui/recipes/RecipeListViewModel.kt` (tap handler), `analytics/Analytics.kt`, `res/values*/strings.xml` (`recipes_limit_banner`), tests above.

---

## 5. Crash-safety/quality: StrictMode in debug builds and an empty-and-odd-data smoke test for every screen

**Problem.** Crashes and ANRs are the fastest way to lose a new install and to get one-star reviews. Recent crash-safety work was reactive (share intents, photo URIs, restore). Two cheap proactive checks are missing: nothing flags disk or network work on the main thread during development, and no test opens each screen with the awkward data real users produce (zero recipes, a 300-character title, 0 ingredients, no steps, a recipe whose photo file is gone, a recipe with `servings = 0.0`).

**Scope.**
- Debug builds only: enable `StrictMode` (thread policy: detect disk reads and writes and network on the main thread, `penaltyLog`; VM policy: leaked closables and Activity leaks, `penaltyLog`). Start it in `SpoonfileApp.onCreate` behind `BuildConfig.DEBUG`. Use log only, never `penaltyDeath`. Release behavior is unchanged.
- Add a Robolectric smoke test that composes each main screen (Recipes in list and grid, Recipe detail, Edit, Cook mode, Shopping, Meal plan with Pro, Settings, Categories, Pro) with: no data; a recipe with a 300-character title, no ingredients, no steps, no photo; a recipe whose `imageFile` points to a missing file; and `servings` of 0 or null. Assert it renders without an exception and shows the screen's empty or fallback state.
- Fix any crash this finds in the same PR and list each fix in the PR body.
- Any division, `first()`, `!!` or `substring` that the test shows to be unsafe on empty or zero input is made safe. Do not change behavior for valid data.
- Out of scope: new screens, Crashlytics configuration, ANR tooling in release, and any change to the schema.

**Acceptance criteria.**
- `StrictMode` is not enabled in release builds (guard covered by a test or the manifest/build check already used in this repo).
- The smoke test covers every screen listed and fails if a screen throws on any of the awkward inputs.
- Release and debug behavior is identical apart from log output.

**Tests.**
- New `ui/ScreenSmokeTest.kt` (parameterized over screens and fixtures), using the existing Hilt-free Compose test style.
- A small test that the StrictMode setup is behind the debug flag.

**Files touched.** `SpoonfileApp.kt`, new `app/src/test/kotlin/com/postpole/spoonfile/ui/ScreenSmokeTest.kt`, plus screens or ViewModels only where a defect is found.

---

## 6. Retention/accessibility: adjustable text size in Cook mode (remembered)

**Problem.** Cook mode is used at arm's length, with messy hands, often by older users. The system font scale is a blunt tool because it changes every app. A big, quick "A+ / A−" control in Cook mode makes the step text readable without leaving the recipe, and it is the screen where users decide whether the app is worth keeping. It builds on the large-font work in #150 (layouts already tested at font scale 2.0).

**Scope.**
- Add a text-size control to the Cook mode top bar: three or four steps (Normal, Large, Larger, Largest), multiplying the step body and ingredient drawer text on top of the system font scale. Cap the product so layouts still fit (use the 2.0 layouts verified in #150 as the maximum; clamp the combined scale).
- Remember the choice in DataStore (`SettingsRepository`), shared across recipes. Default Normal.
- The control keeps a 48dp target and a content description that states the current size. The step navigation buttons and timers never move off-screen at the largest size: long step text scrolls inside the page.
- Free for everyone. Add a `cook_text_size` analytics event with the chosen level (no recipe data).
- Out of scope: font family changes, changing text size outside Cook mode, and any new screen.

**Acceptance criteria.**
- Each size visibly enlarges the step text. The choice persists across rotation, process death and app restart.
- At the largest size with system font scale 2.0 the Back, Next and Done buttons are displayed and reachable, and the step text scrolls instead of clipping.
- A recipe with no steps still shows the "no steps" state without a crash.

**Tests.**
- `SettingsRepositoryTest`: default, persistence, unknown stored value falls back to Normal.
- Unit test for the clamp function (system scale times level).
- `LayoutRegressionTest` addition: Cook mode step page at the largest level and fontScale 2.0, with the buttons displayed.

**Files touched.** `data/SettingsRepository.kt`, `ui/recipe/CookModeScreen.kt`, `analytics/Analytics.kt`, `res/values*/strings.xml`, `ui/LayoutRegressionTest.kt`, tests above.

---

## Considered and left out

- **Cook timer notification when the app is in the background.** Strong retention value, but it needs the `POST_NOTIFICATIONS` permission (and likely a foreground service), which is a permission and security-surface change. Not essential, so left out. Worth a separate, flagged issue if the team wants it.
- **Share a photo or screenshot of a recipe into Spoonfile (`SEND image/*`).** Good activation path into the scan flow, but it adds an intent filter on the exported `MainActivity`. Left out as a security-surface change.
- **Any change to backup contents or to Room.** Not needed for the six above.
