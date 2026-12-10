# Next 6 build issues, batch B (planning for #155)

Each section is ready to paste as a GitHub issue. Same format as `next-6.md` (PR #144). Ordered by expected impact on installs, retention and Pro conversion (USD 9.99 one-time, 75-recipe free limit).

**Duplicate check.** Written against `main` at 4c8a6e9. Everything in `next-6.md` has shipped (#145 Cook again, #146 cook step restore, #147 merged week ingredients, #148 share as image, #149 migration chain test, #150 large-font layouts and cached thumbnails) and is not repeated. Also already shipped: sort and List/Grid memory, favorites filter, search, Clear search and filters, cook timers, ingredients drawer, "How did it go?" sheet, duplicate recipe, shopping list Undo, meal plan (Pro), Pro prompts (`recipe_cap_near`, `imports_3`, `cooked_week`), share footer, In-App Review, backup restore hardening, `SafeLaunch`.

**Flags.** None of the six needs a Room migration, a backup-format change, a billing change or a security change. Item 6 adds a manifest `<meta-data>` entry and an XML resource, but no permission. Item 3 touches the settings DataStore only, never Room.

Constraints for all six: no `versionCode` or `versionName` change, no workflow or secret change, no billing-price change, no new paid service, no new dependency. Run `./gradlew assembleDebug testDebugUnitTest lint` before the PR and paste the summary in the PR body. All new strings go in all 6 locales (`values`, `-de`, `-es`, `-fr`, `-it`, `-pt-rBR`). Analytics events carry no recipe titles, ingredient text or other user data.

---

## 1. Pro conversion: let free users see what the meal plan does before they hit the gate

**Problem.** The meal plan is the strongest Pro feature (plan, merged shopping list, Today's plan card), and the calendar icon is visible to everyone. A free user who taps it should understand the value in seconds. A bare lock screen converts worse than a preview.

**Scope.**
- Audit what a non-Pro user sees today on `MealPlanScreen` and in "Add to meal plan" on recipe detail.
- Show free users a read-only sample week (two or three fixed sample entries, not their own recipes, labelled "Example") above a short benefit list and a single "Unlock with Pro" button that opens the existing Pro screen. Nothing is written to the database.
- Add `meal_plan_gate_view` and `meal_plan_gate_tap` analytics events (no params).
- Do not change gating: free users still cannot add or edit plan entries. No price or product change.
- Out of scope: a trial, a discount, and any change to `BillingRepository`.

**Acceptance criteria.**
- A free user sees the sample week, the benefits and the button; a Pro user sees the real plan with no change.
- The sample entries are not stored in Room or DataStore.
- The button opens the Pro screen. Back returns to the Recipes list.
- Works in all 6 locales, dark theme and at font scale 1.5.

**Tests.**
- Compose/Robolectric test in the style of `TodayPlanCardTest`: free shows the preview, Pro does not.
- `MealPlanViewModelTest`: gate events fire once per visit; no DAO writes for a free user.

**Files touched.** `ui/mealplan/MealPlanScreen.kt`, `ui/mealplan/MealPlanViewModel.kt`, `analytics/Analytics.kt`, `res/values*/strings.xml`, tests above.

---

## 2. Retention/UX: "Quick" filter for recipes under 30 minutes

**Problem.** The most common weeknight question is "what can I make fast?". The list can search and filter favorites or categories, but not by time, even though every recipe already stores `totalMinutes`.

**Scope.**
- Add a "Under 30 min" filter chip next to the favorites filter on the Recipes list. A recipe matches when `totalMinutes` is set and at most 30, or when `totalMinutes` is null and `prepMinutes + cookMinutes` (both set) is at most 30. Recipes with no time data never match.
- Combines with search, favorites and category (all must match). Included in `hasActiveFilters` and cleared by "Clear search and filters". The "Cook again" row and Today's plan card hide while it is on, like other filters.
- Not remembered across app restarts (same as search).
- Free for everyone. Add a `filter_quick` analytics event (no params).
- Out of scope: custom time ranges, DB column or migration, filtering by rating.

**Acceptance criteria.**
- The chip shows only recipes at 30 minutes or less; with none, the existing no-results state appears with a Clear action.
- A recipe with exactly 30 minutes matches; 31 does not.
- Chip state survives rotation.
- 48dp touch target; chip has a content description; works in all locales.

**Tests.**
- `RecipeListViewModelTest`: boundary 30/31, null total with prep+cook, no data, combined with favorites and search, `hasActiveFilters`.
- `NoResultsTest`/`SearchClearTest` addition: Clear resets the chip.

**Files touched.** `ui/recipes/RecipeListViewModel.kt`, `ui/recipes/RecipeListScreen.kt`, `analytics/Analytics.kt`, `res/values*/strings.xml`, tests above.

---

## 3. Crash-safety/test: corrupt settings file and extreme recipe content must never crash the app

**Problem.** Two cheap crash sources remain unchecked. (a) A corrupted settings DataStore file (full disk, interrupted write, restored backup) throws on first read and can crash the app at launch, every launch. (b) Imported or pasted recipes can be extreme (a 5,000-character title, 300 ingredients, servings of 0, blank lines only), and the detail, edit and Cook mode screens have no test that they render without crashing.

**Scope.**
- Audit how DataStore is built in `di/AppModule.kt` / `data/SettingsRepository.kt`. If there is no `ReplaceFileCorruptionHandler`, add one that resets to defaults and reports a non-fatal through `Analytics.recordNonFatal`. Reads should fall back to defaults on `IOException`.
- Add render-smoke tests for recipe detail, edit and Cook mode with extreme content. Fix any crash found (guard divide-by-zero in servings scaling, empty step list, very long text with `maxLines`/ellipsis).
- If both already hold, the PR is tests only; say so in the PR body.
- Out of scope: Room (no schema or migration change), backup format, new screens.

**Acceptance criteria.**
- A garbage-bytes settings file opens with default settings and no crash; the next write succeeds.
- Detail, edit and Cook mode render for: servings 0 or null, no ingredients, no steps, 5,000-character title, 300 ingredients, emoji and RTL text.
- No new user-visible strings are required.

**Tests.**
- `SettingsRepositoryTest`: corrupt file falls back to defaults and then persists a new value.
- Robolectric/Compose smoke tests (style of `LayoutRegressionTest` and `DetailTestSupport.kt`) for the extreme cases above.

**Files touched.** `di/AppModule.kt`, `data/SettingsRepository.kt` (only if a defect is found), `domain/QuantityScaler.kt` (only if a defect is found), new test file(s) under `ui/recipe/` and `data/`.

---

## 4. Retention/UX: scaled servings carry through to Cook mode and the shopping list

**Problem.** A user who scales a recipe from 4 to 6 servings expects the same amounts in the Cook mode ingredients drawer and on the shopping list. If either reverts to the original amounts, they will under-buy at the shop, which is the kind of mistake that makes people stop trusting an app.

**Scope.**
- Audit that "Add to shopping list" and the Cook mode ingredients drawer use the currently shown servings (the override in `RecipeDetailViewModel`), not the saved servings. Reuse `QuantityScaler`; do not add a second parser.
- Fix any path that uses unscaled amounts. Lines that cannot be scaled are copied unchanged.
- Meal plan entries are out of scope (they use saved servings).
- If it all already works, convert this issue to the missing tests only and say so in the PR.
- Out of scope: persisting the override across app restarts, unit conversion, any DB change.

**Acceptance criteria.**
- Scaling 4 to 6 and tapping Add to shopping list adds the 6-serving amounts.
- Cook mode's drawer shows the same amounts as the detail screen.
- Unparseable lines ("salt to taste") are unchanged. Servings of 0 or null never crash.

**Tests.**
- `RecipeDetailViewModelTest`/`ShoppingRepositoryTest`: add-to-list at an override servings value.
- `CookIngredientsSheetTest` addition: scaled amounts are shown.

**Files touched.** `ui/recipe/RecipeDetailViewModel.kt`, `ui/recipe/CookModeScreen.kt`, `data/ShoppingRepository.kt` (only if a defect is found), tests above.

---

## 5. Accessibility/retention: text size control in Cook mode

**Problem.** People cook with the phone propped a metre away. Larger system fonts are handled (#150), but a user should be able to make step text bigger in the one screen where it matters, without changing the whole phone. Cook mode is where retention is won or lost.

**Scope.**
- Add A− and A+ buttons in the Cook mode top bar that step the step-text size through 4 levels (100%, 125%, 150%, 200% of the base size). This multiplies the system font scale; it does not replace it.
- Persist the choice in the existing settings DataStore (one new int key). It is read and written with the other settings; no Room or backup change (the key is not exported).
- Buttons are at least 48dp and have content descriptions. Disable A− at the smallest level and A+ at the largest.
- Add a `cook_text_size` analytics event with the level as the only param.
- Out of scope: other screens, font family, per-recipe sizes.

**Acceptance criteria.**
- Each tap changes the step text size one level; the choice survives rotation and an app restart.
- At level 4 combined with system font scale 2.0, the step text and the Next button are still reachable (the step text scrolls).
- Timers and the ingredients drawer are unchanged.

**Tests.**
- `SettingsRepositoryTest`: default, set, clamp of out-of-range stored values.
- Compose test next to `CookStepRestorationTest`: buttons change the level and disable at the ends.
- `LayoutRegressionTest` addition at fontScale 2.0 with level 4.

**Files touched.** `ui/recipe/CookModeScreen.kt`, `data/SettingsRepository.kt`, `analytics/Analytics.kt`, `res/values*/strings.xml`, tests above.

---

## 6. Installs/retention: launcher shortcuts (long-press the icon)

**Problem.** Long-pressing the icon currently shows nothing. Shortcuts for "Add recipe from link", "Shopping list" and "Meal plan" put the three most repeated actions one gesture from the home screen, and show up in the launcher's suggestion surfaces, which helps a small app get reopened.

**Scope.**
- Add static shortcuts in `res/xml/shortcuts.xml`, registered with the `android.app.shortcuts` meta-data on `MainActivity`: Add from link, Shopping list, Meal plan. Labels (short and long) in all 6 locales.
- Handle the shortcut intent extra in `MainActivity` and navigate to the route. Unknown or missing extras are ignored. Respect the existing single-top behaviour and the saved-destination logic (see `SavedDestinationTest`).
- Meal plan opens the existing screen, so Pro gating (and the item 1 preview) is unchanged. Add from link respects the 75-recipe cap exactly like the normal Add button.
- Add a `shortcut_open` analytics event with a target param (`link`, `shopping`, `plan`).
- Out of scope: dynamic or pinned shortcuts, widgets, new permissions.

**Acceptance criteria.**
- Each shortcut opens its screen from a cold start and when the app is already open.
- An intent with an unknown target opens the normal start screen without a crash.
- A free user at the 75-recipe cap who uses "Add from link" gets the normal Pro prompt, not a bypass.
- `ManifestPermissionsTest` still passes (no new permission, AD_ID untouched).

**Tests.**
- Unit test for the intent-to-route mapper (known, unknown, missing extra).
- Robolectric test that `shortcuts.xml` parses and has three entries with non-empty labels in each locale.
- `SavedDestinationTest` addition: a shortcut route wins over the restored destination.

**Files touched.** `AndroidManifest.xml` (meta-data only), new `res/xml/shortcuts.xml`, `MainActivity.kt`, `ui/AppNavHost.kt`, `analytics/Analytics.kt`, `res/values*/strings.xml`, tests above.
