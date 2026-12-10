# Next 6 build issues (planning for #143)

Each section is ready to paste as a GitHub issue. Goal: grow organic installs plus Pro and ads revenue toward USD 2/day.

**Duplicate check.** Written against `main` at 50758ca. These already exist and are not repeated here:
- Sort and List/Grid are remembered; favorites filter; search covers title and ingredients; Clear search and filters.
- Cook mode: timers, check-off ingredients drawer, "How did it go?" sheet, keep screen on, `lastCookedAt`.
- Duplicate recipe; confirm before discarding edits; import preview warnings.
- Shopping list: Undo, remove one item, skip lines already on the list for that recipe, share.
- Meal plan (Pro): add from detail, Move, Undo, copy week, add week to shopping list, Today's plan card.
- Pro prompts: `recipe_cap_near`, `imports_3`, `cooked_week`.
- Share text footer with Play link (Settings switch); `SafeLaunch` for share intents; missing or revoked photo URIs show a placeholder.
- In-App Review after the 10th saved recipe; 48dp targets and content-description tests on recipe screens.
- Backup restore hardening; `MigrationTest` for 1→2 and 2→3.

Constraints for all six: no `versionCode` or `versionName` change, no workflow or secret change, no billing-price change. No new paid service. Run `./gradlew assembleDebug testDebugUnitTest lint` before the PR and paste the summary in the PR body. All new strings go in all 6 locales (`values`, `-de`, `-es`, `-fr`, `-it`, `-pt-rBR`).

---

## 1. Retention/UX: "Cook again" row of recently cooked recipes on the Recipes tab

**Problem.** `lastCookedAt` is saved on every finished Cook mode and there is a "Last cooked" sort. But the home screen gives a returning user no one-tap way back to what they cooked lately. Most weeknight cooking repeats a few dishes, so this is the cheapest return-visit hook.

**Scope.**
- On the Recipes list, show a "Cook again" horizontal row above the list when at least 3 recipes have `lastCookedAt != null`. Show up to 8, newest first.
- Hide it while a search, a category filter or the favorites filter is active, the same rule as the Today's plan card.
- Free for everyone. Tapping a card opens the recipe detail.
- Add a `cook_again_tap` analytics event (no recipe title or other user data).
- Out of scope: any new DB column or migration; the query should reuse existing data.

**Acceptance criteria.**
- With fewer than 3 cooked recipes the row is absent.
- With 3 or more it shows up to 8, most recently cooked first.
- Hidden when `hasActiveFilters` is true.
- Row is a `LazyRow` with stable keys; each card has a content description of the recipe title and is at least 48dp tall.
- Works in all 6 locales and in dark theme; no layout break at font scale 1.5.

**Tests.**
- `RecipeListViewModelTest`: threshold of 3, cap of 8, ordering, hidden with filters.
- A Robolectric/Compose test, in the style of `TodayPlanCardTest`, that the row renders and a tap navigates.

**Files touched.** `ui/recipes/RecipeListViewModel.kt`, `ui/recipes/RecipeListScreen.kt`, `data/RecipeDao.kt` (only if a new query is needed), `analytics/Analytics.kt`, `res/values*/strings.xml`, tests above.

---

## 2. Retention/UX: Cook mode remembers the current step (rotation, process death)

**Problem.** Cook mode keeps timers, the checked-ingredient set and sheet visibility with `rememberSaveable`, but the current step position needs to be confirmed to survive rotation and the system killing the app while the user is on another app mid-recipe. If it does not, the user loses their place in a messy kitchen, which is the worst moment to churn.

**Scope.**
- Audit `CookModeScreen.kt` for where the current step index lives. If it is not saved across rotation and process death, store it with `rememberSaveable` (or the `SavedStateHandle` if it lives in a ViewModel).
- Clamp the restored index to the recipe's step count in case the recipe changed.
- If it already survives both, convert this issue into the missing tests only and say so in the PR.
- Out of scope: persisting position across a full app restart, and new screens.

**Acceptance criteria.**
- Rotating the device or recreating the activity on step 4 of 7 keeps step 4.
- A restored index higher than the last step is clamped to the last step.
- A recipe with no steps does not crash.

**Tests.**
- Compose/Robolectric test using `StateRestorationTester` or `ActivityScenario.recreate()` that checks the step after recreation.
- Unit test for the clamp function.

**Files touched.** `ui/recipe/CookModeScreen.kt` (and `RecipeDetailViewModel.kt` only if state belongs there), new test next to `CookIngredientsSheetTest.kt`.

---

## 3. Pro value: combine the same ingredient across recipes when adding the week to the shopping list

**Problem.** "Add this week's ingredients to the shopping list" (Pro) copies each recipe's lines separately, and "skip lines already on the list" only de-duplicates within one recipe. A week with three recipes that use onions produces three "onion" lines and the shopper has to add them up. A merged list is the clearest everyday benefit of the meal plan and a good reason to keep Pro.

**Scope.**
- In the meal-plan to shopping path (`MealPlanViewModel` / `MealPlanRepository` / `ShoppingRepository`), merge lines whose normalized name and unit match, summing quantities. Reuse the parsing in `domain/QuantityScaler.kt` rather than writing a second parser.
- Lines whose quantity or unit cannot be parsed, or whose units differ ("2 cups flour" and "200 g flour"), are kept as separate lines. Never drop or guess.
- Keep it in the same transaction as the current add; keep the existing re-entry guard.
- Show the number of lines added, as the current snackbar does.
- Pro only, like the rest of the meal plan. No price or gating change.
- Out of scope: unit conversion, and changing manual "add from recipe" behavior.

**Acceptance criteria.**
- "2 onions" + "1 onion" becomes one "3 onions" line.
- "1 cup flour" + "200 g flour" stay as two lines.
- Unparseable lines such as "salt to taste" appear once, not once per recipe.
- Items already on the list are still skipped; checked items are unaffected.
- Fractions ("1/2", "1 1/2", "½") sum correctly.

**Tests.**
- Pure unit tests for the merge function (same unit, mixed units, fractions, unparseable, case and whitespace differences, plural vs singular if supported).
- `MealPlanViewModelTest`: week with overlapping ingredients yields the merged list and the right "added" count.
- `ShoppingRepositoryTest`: transaction is all-or-nothing.

**Files touched.** `domain/QuantityScaler.kt` (shared helper) or a new `domain/IngredientMerger.kt`, `ui/mealplan/MealPlanViewModel.kt`, `data/MealPlanRepository.kt`, `data/ShoppingRepository.kt`, tests above.

---

## 4. ASO/share growth hook: share a recipe as an image card with the Play link

**Problem.** Text shares already carry a "Shared from Spoonfile" footer, but a plain text message is easy to ignore. A good-looking recipe card image is what people post in family chats and social feeds, and each one can carry the app name and Play link to bring in organic installs at no cost.

**Scope.**
- Add "Share as image" to the recipe detail share menu. Render a card (title, photo if present and loadable, servings and total time, first 6 ingredients with "+N more", and a "Spoonfile" footer line) to a `Bitmap` of fixed width, for example 1080 px.
- Write the PNG to the app cache directory and share it through the existing `FileProvider` (`xml/file_paths.xml`) with `ACTION_SEND` and `image/png`. The Play link goes in the accompanying `EXTRA_TEXT` only when the existing Settings footer switch is on.
- Launch through `SafeLaunch`, so a missing handler never crashes. Use the safe image loader for the photo, so a revoked or missing URI is skipped.
- Add a `share` analytics event with `ShareSource.RECIPE_IMAGE`.
- Free for everyone. No new permission. Delete old card files from the cache before writing a new one.
- Out of scope: custom themes, templates, and sharing meal plans or shopping lists as images.

**Acceptance criteria.**
- The share sheet receives an image URI with a read grant; the image opens in a viewer.
- A recipe with no photo, a very long title, or 0 ingredients still renders without a crash.
- Turning the footer switch off removes the Play link from the text, with no other change.
- No stale card files remain after repeated shares.

**Tests.**
- Unit test for the card-content builder (ingredient cap, "+N more", missing fields).
- Test that the share intent has `image/png`, a content URI and `FLAG_GRANT_READ_URI_PERMISSION` (follow `ShareViewModelTest` and `SafeLaunchTest`).
- Test that a missing or unreadable photo falls back to a card without one.

**Files touched.** new `ui/share/RecipeCardRenderer.kt`, `ui/share/ShareLauncher.kt`, `ui/share/ShareViewModel.kt` (new `ShareSource`), `ui/recipe/RecipeDetailScreen.kt`, `res/xml/file_paths.xml` (only if the cache path is not already exposed), `res/values*/strings.xml`, tests above.

---

## 5. Crash-safety/test: migration chain test and a guard against destructive migration

**Problem.** `MigrationTest` covers 1→2 and 2→3 separately. A user on a very old install updates straight from version 1 to the latest, so the full chain needs a test. And nothing stops a future change from adding `fallbackToDestructiveMigration()`, which would silently wipe a user's recipes, the worst failure for an app where all data is local.

**Scope.**
- Add a test that creates a v1 database with data (reuse `createV1`), opens it with the real `AppDatabase` migration list, and checks that all rows survive and the new columns and tables have their defaults.
- Add a test that the schema JSON for the current version exists in `app/schemas` and matches `AppDatabase.version`.
- Add a test or lint-style check (reading `data/AppDatabase.kt` and `di/AppModule.kt` source text, in the style of `ManifestPermissionsTest`) that fails if `fallbackToDestructiveMigration` appears in main sources.
- If any of these fails on current code, fix the code in the same PR and say what it was.
- No schema change and no version bump.

**Acceptance criteria.**
- v1 data survives 1→3 (recipes, ingredients, steps, categories, shopping items, `lastCookedAt` null).
- Tests fail if a migration is removed from the list or the destructive fallback is added.

**Tests.** Extend `data/MigrationTest.kt`; add a small source-guard test in `data/` or next to `ManifestPermissionsTest`.

**Files touched.** `app/src/test/kotlin/com/postpole/spoonfile/data/MigrationTest.kt`, one new test file, and `AppDatabase.kt` / `AppModule.kt` only if a defect is found.

---

## 6. Accessibility/performance: large-font layouts and smoother recipe list scrolling

**Problem.** Many users of a kitchen app are older or cooking at arm's length and use a large system font size. Recipe cards, Cook mode and the shopping rows have not been checked at font scale 2.0, where clipped or overlapping text makes the app unusable. Separately, the recipe list shows photos for up to 75+ recipes, so decoding full-size images in a scrolling grid risks jank on low-end devices.

**Scope.**
- Accessibility: add Robolectric/Compose tests that render the recipe list row and grid card, the Cook mode step page, and `ShoppingItemRow` at `fontScale = 2.0f` and assert the title, primary button and checkbox are displayed and not clipped (extend `LayoutRegressionTest`). Fix any clipping found (`maxLines` with ellipsis, `heightIn(min=...)` instead of fixed heights, wrapping rows).
- Performance: check that list and grid thumbnails are decoded at display size (not full resolution) and cached in memory, using the existing `ImageStore` / `SafeImage` path. If they are not, add downsampling with `inSampleSize` or Coil-free `BitmapFactory` bounds decoding and a small `LruCache`, with no new dependency.
- Keep the 48dp touch targets from the earlier accessibility work.
- Out of scope: redesigns, new dependencies, and baseline profiles.

**Acceptance criteria.**
- At font scale 2.0 no title or button is clipped on the three screens above, and nothing is unreachable.
- A thumbnail for a 4000×3000 photo decodes to roughly the display size (assert on the decoded bitmap's dimensions).
- A corrupt or missing image still shows the placeholder (the existing behavior must not regress).

**Tests.**
- `LayoutRegressionTest` additions at fontScale 2.0.
- `SafeImageTest` additions for downsampled decoding and the cache.

**Files touched.** `ui/recipes/RecipeListScreen.kt`, `ui/recipe/CookModeScreen.kt`, `ui/shopping/ShoppingListScreen.kt`, `data/SafeImage.kt`, `data/ImageStore.kt`, `ui/LayoutRegressionTest.kt`, `data/SafeImageTest.kt`.
