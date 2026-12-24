# Next 6 build issues, batch 5 (planning for #207)

Each section is ready to paste as a GitHub issue. Same format as `next-6d.md`. Goal: installs, retention, crash safety, policy and Pro conversion (USD 9.99 one-time, 75-recipe free limit) at no running cost.

**Duplicate check.** Written against `main` at 625345e (merge of #206). Sources checked:
- *Merged history:* the full `git log` of `main` (every commit subject from the initial commit to #206), plus a search of `app/src/main` and `app/src/test` for the code each idea would touch.
- *Earlier backlog docs:* `next-6.md`, `next-6b.md`, `next-6c.md` and `next-6d.md`. Every build issue of batch 4 has shipped: #183 quick-add suggestions, #195 Tell a friend, #196 shopping list share, #197 disk-full handling, #199 Data safety guard tests, #200 example week on the Meal plan, #201 last-time note. None is repeated here.
- *Open and closed GitHub issues:* **not checked.** `gh` was not permitted in this job, so the issue list could not be queried. The check against issue titles is limited to the issue numbers in commit subjects and backlog docs. **A maintainer should skim the open and closed issue list once before filing; if a title below already exists, drop it.** Each spec also has an "Audit first" step: if the audit finds the behavior already present, the issue shrinks to the missing test or is dropped.

Already in the app and not repeated: Cook again row, Cook step restore, merged week ingredients, share as image, migration chain test, large-font layouts, metric/US units, shopping sections, shopping quick-add suggestions, shopping list share, recipe filters, Pro meter tap, StrictMode and screen smoke test, Cook text size, keep-screen-on in Cook mode, edit shopping item, empty state, hardened link import, non-fatal reporting, disk-full handling, Free vs Pro comparison, wide layouts, Tell a friend, Data safety guard tests, example week for free users, last-time note, backup export and restore with reminders, Paprika/link/shared-URL/photo imports, In-App Review, in-app update, Pro prompts, the "Shared from Spoonfile" footer, and ingredient text in recipe search.

**Flagged changes.** None of the six needs a Room migration, a backup-format change, a billing change or a new permission. None adds an exported component, an intent filter or a manifest entry. Anything that did was left out (see "Considered and left out"). Each spec repeats its own "Do not touch" list.

Constraints for all six: no `versionCode` or `versionName` change, no workflow or secret change, no billing-price change, no new paid service or dependency. Run `./gradlew assembleDebug testDebugUnitTest lint` before the PR and paste the summary in the PR body. All new strings go in all 6 locales (`values`, `-de`, `-es`, `-fr`, `-it`, `-pt-rBR`). Analytics events carry no recipe titles, URLs, notes or other user data, and a new event name or param must be added to the allow-lists in `DataSafetyGuardTest` on purpose. The AD_ID permission and Ad ID collection stay on.

Order is by expected impact.

---

## 1. Installs: paste recipe text to start a recipe

**Problem.** Most people already have recipes as text: a note, a chat message, an email. Today the app imports from a link, a scan, a file or a photo. A new user who copies a recipe from a messaging app has no direct path, so they leave or retype. A "Paste text" path makes the first recipe a ten-second job, and the first saved recipe is the strongest retention signal.

**Scope.**
- Audit how `SharedTextUrl.kt` treats shared text (URLs only) and how `ScanViewModel`/`CleanupScreen.kt` use `LineRoleGuesser` to turn lines into ingredients and steps.
- Add a "Paste text" action next to the existing add-recipe actions. It opens a plain multi-line field (the user pastes or types; the app never reads the clipboard on its own). On Continue, the text goes through `LineRoleGuesser` into the existing cleanup screen, then the normal preview and save.
- Respect the free 75 limit exactly as the other imports do. Cap the pasted length (reuse the limits used by backup restore) and trim safely.
- Log `import_started` and `import_saved` with the existing method param and a new value `paste`. No text in events.
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, the manifest, the OCR engine, or link import.
- Out of scope: automatic clipboard detection, a share-target for plain text (intent filter), and AI parsing.

**Acceptance criteria.**
- Pasting a 6-line ingredient list and 4 steps reaches cleanup with lines pre-assigned, and saving creates a recipe.
- Empty or whitespace-only text keeps Continue disabled. A huge paste is capped without a crash.
- At the free limit the user sees the same Pro prompt path as other imports.
- No clipping at font scale 2.0; all 6 locales and dark theme.

**Tests.**
- Unit test for the text-to-cleanup-lines mapping (empty, huge, mixed line endings, emoji).
- ViewModel test: limit handling and the `paste` method value; no user text in analytics.
- Compose test: Continue disabled until text exists; callback fires once.
- `DataSafetyGuardTest` allow-list updated for the new method value, if it lists values.

**Files touched.** `ui/importer/` (new paste screen and ViewModel, small change to the cleanup entry), `ui/AppNavHost.kt`, `ui/recipes/` entry point, `analytics/Analytics.kt`, `res/values*/strings.xml`, tests above.

---

## 2. Retention: "What should I cook?" pick button

**Problem.** The most common reason to open a cooking app is not "find recipe X", it is "I do not know what to make". With a growing library, scrolling is the only answer. A one-tap suggestion gives a reason to open the app on an ordinary day.

**Scope.**
- Audit `RecipesScreen.kt`, the recipe filters (#161) and the last-cooked data (#63). Add a "Surprise me" action that picks one recipe at random from the current filtered list, preferring ones not cooked in the last 14 days, and opens its detail. A "Try another" action on a small result card re-rolls (never the same recipe twice in a row when more than one exists).
- Pure on-device logic. Uses stored data only; no new field.
- Hidden when there are fewer than 2 recipes. Free for everyone. Log `recipe_pick` with no extra data.
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, the filters' behavior, sorting, or the Pro prompts.
- Out of scope: recommendations from the web, AI, and meal-plan auto-fill.

**Acceptance criteria.**
- With 10 recipes, 8 cooked yesterday, the pick comes from the 2 others. If all were cooked recently it still returns one.
- The pick honors active filters and an active search.
- Row is at least 48dp, has a content description, and works at font scale 2.0.

**Tests.**
- `RecipePickerTest` (pure function, injectable random): recency preference, filters, single recipe, re-roll never repeats, empty.
- Compose test: action hidden with 0 or 1 recipes; callback fires once.
- `LayoutRegressionTest` addition at `fontScale = 2.0f`.

**Files touched.** new `domain/RecipePicker.kt`, `ui/recipes/RecipesScreen.kt`, `ui/recipes/RecipesViewModel.kt`, `analytics/Analytics.kt`, `res/values*/strings.xml`, tests above.

---

## 3. Crash safety: process-death restoration for import, scan and Pro flows

**Problem.** Android kills background apps freely, and a cook often switches to a messaging or timer app mid-flow. Cook mode (#146) and Edit (draft restore) already survive that. The import preview, scan cleanup, link import and Meal plan sheets keep state in plain ViewModel fields in places, so a process death can reset them, or worse, restore a screen whose arguments are gone and crash on a null or missing id.

**Scope.**
- Audit `ImportLinkViewModel`, `ScanViewModel`, `PaprikaImportViewModel`, `MealPlanViewModel` and the matching screens for state that is not in `SavedStateHandle` or `rememberSaveable`, and for nav arguments read with `!!` or unchecked casts.
- For each flow decide: restore a small, serializable subset (URL field text, selected rows), or return the user to the flow start with no crash. Never persist large bitmaps or full page bodies in saved state (size limit of the saved-state bundle); never keep recipe text in logs.
- A missing or stale argument after restore must route back to a safe screen with no exception.
- Report any caught failure through the existing `CrashReporter` with a fixed tag (#181), no user data.
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, Cook step restore (#146), Edit draft restore, or the manifest.
- Out of scope: persisting in-flight network requests, and a new draft table.

**Acceptance criteria.**
- With `StateRestorationTester` (or `recreate()`), each listed flow either keeps its small state or lands on its start screen. No exception in either case.
- The saved state of each flow stays far below the 1 MB bundle limit (assert on a worst-case input).

**Tests.**
- One restoration test per flow, including a missing-argument case.
- ViewModel tests using `SavedStateHandle` seeded with partial or stale data.
- Extend `ScreenSmokeTest` with a recreate pass for the same screens if it is cheap.

**Files touched.** the four ViewModels and their screens under `ui/importer/` and `ui/mealplan/`, `ui/AppNavHost.kt` (argument handling only), tests above.

---

## 4. Policy: release-config guard test (cleartext, backups, debuggable)

**Problem.** `DataSafetyGuardTest` guards permissions, exported components, analytics names and the listing text. A few other settings also decide whether the Data safety form and privacy text stay true: whether cleartext HTTP is allowed, whether Android auto-backup can copy app data off the device, whether the release build is debuggable, and whether the release build keeps shrinking and the Crashlytics mapping upload on. A casual edit to any of them breaks a promise ("your data stays on the device") with no failing test.

**Scope.**
- Audit `AndroidManifest.xml`, `res/xml*/` backup and data-extraction rules, the network security config (if any) and `app/build.gradle.kts` release type. Add source-guard tests, in the style of `DataSafetyGuardTest` and `BackupRulesTest` (extend, do not duplicate), that fail when:
  - `android:usesCleartextTraffic="true"` or a cleartext-permitting network config appears (link import already upgrades or rejects plain `http`; the test pins what is true today);
  - `android:debuggable` is set, or the release build type sets `isDebuggable = true` or `isMinifyEnabled = false`;
  - the backup rules no longer exclude what they exclude today (compare against the current files, with a message that says which file to update and which disclosure to re-check);
  - `targetSdk` and `compileSdk` fall below 36.
- Short note in `docs/play-listing.md` that lists what these guards cover.
- Tests and docs only. No app code change. If the audit finds a setting that is already wrong, stop and comment on the issue instead of fixing it in the same PR.
- Do not touch: app code, Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, or listing copy rules.
- Out of scope: legal text, consent flow, a new privacy screen.

**Acceptance criteria.**
- All new tests pass on `main` as it is.
- Flipping each guarded setting by hand makes exactly the matching test fail (checked once and noted in the PR).

**Tests.** The guards above, each with a failure message naming the file to update.

**Files touched.** new or extended tests under `app/src/test/kotlin/com/postpole/spoonfile/policy/` and `backup/`, `docs/play-listing.md` (short note only).

---

## 5. Pro conversion: make "Add to meal plan" a demo for free users

**Problem.** #200 added a read-only example week on the Meal plan tab. But a free user meets the feature first on a recipe: the detail screen has "Add to this week's meal plan (Pro)". If that tap only shows a lock or a generic Pro screen, the best moment, a user holding a recipe they like, still asks for money for an unseen thing.

**Scope.**
- Audit `RecipeDetailScreen.kt`, `RecipeDetailMealPlanTest` and how a free user's tap is routed today. Make the free tap open a small sheet that shows the example week (reuse the #200 preview composable, no second copy) with that recipe's title shown as one sample slot, a short line "Plan your week with Pro", and one "See Pro" button to the Pro screen.
- Nothing is written to the database. Pro users are unaffected. Existing recipes are never locked or hidden. Show the Play Billing price string on the Pro screen as today; never a hard-coded price.
- Reuse the existing Pro entry event with a new `source` value (for example `detail_meal_plan`); add no new event.
- Do not touch: Room schema, backup format, billing code, product ids, the price, the 75 limit, `versionCode`/`versionName`, workflows, secrets, `ProGate` rules, or other Pro prompts.
- Out of scope: trials, discounts, countdowns, and any dark pattern.

**Acceptance criteria.**
- A free user tapping the action sees the sheet and no data change; the button opens the Pro screen with the new `source`.
- A Pro user still adds to the plan exactly as before.
- Readable at font scale 2.0, dark theme and in all 6 locales; the sheet can always be dismissed.

**Tests.**
- Compose test: free state shows sheet and CTA; Pro state does not; CTA fires the callback once.
- ViewModel test: no meal plan writes in the free state; analytics source value is the new one and carries no title.
- `DataSafetyGuardTest` allow-list updated for the new `source` value, if it lists values.
- `LayoutRegressionTest` addition at `fontScale = 2.0f`.

**Files touched.** `ui/recipe/RecipeDetailScreen.kt`, `ui/recipe/RecipeDetailViewModel.kt`, `ui/mealplan/MealPlanScreen.kt` (extract the preview composable only), `res/values*/strings.xml`, tests above.

---

## 6. Installs: share the Meal plan week as an image card

**Problem.** Recipe shares carry an image card with the Play link (#148), and the week can be shared as text (#64). A week of dinners is the most social thing the app produces, and a plain text list shows the app to nobody. A clean image card of the week is the best organic ad the app can make, and it makes Pro visible to the sender's friends without any prompt.

**Scope.**
- Audit `ui/share/RecipeCardRenderer.kt`, `ui/mealplan/MealPlanShareText.kt` and the existing share overflow on the Meal plan screen. Add "Share as image" next to the text share (Pro only, same gate as the text share). Render a 7-day card with the same style, the app name and the Play link, from the week already on screen.
- Reuse the safe share launcher, the cache `FileProvider` path and the disk-full handling from #197. No new provider, no new permission. Delete older share images from the cache as the recipe card does.
- Titles are truncated to fit; an empty week disables the action.
- Log `meal_plan_share_image` with no extra data (add to the `DataSafetyGuardTest` allow-list).
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, the manifest, the recipe card layout, or the text share.
- Out of scope: custom themes for the card, and sharing to a specific app.

**Acceptance criteria.**
- A week with 5 meals renders a card with 7 day rows, empty days shown as empty, readable at 1080 px width.
- Very long titles, 6 locales and dark system theme render without clipping (the card itself always uses its own light style).
- A render or write failure shows the existing handled message and reports once to `CrashReporter`; no crash with no share handler.

**Tests.**
- Pure layout test for the card model (truncation, empty days, 7 rows).
- Renderer test with a failing output stream (follows `StorageFailureTest`).
- Compose test: menu item present for Pro and gated for free; callback fires once.

**Files touched.** `ui/share/RecipeCardRenderer.kt` (or a sibling `WeekCardRenderer.kt`), `ui/mealplan/MealPlanScreen.kt`, `ui/mealplan/MealPlanViewModel.kt`, `analytics/Analytics.kt`, `res/values*/strings.xml`, tests above.

---

## Considered and left out

- **Cook timer notification in the background.** Needs `POST_NOTIFICATIONS` and likely a foreground service. Left out.
- **Share text or an image into Spoonfile (`SEND text/plain` for recipes, `SEND image/*`).** Adds an intent filter on the exported `MainActivity`. Left out; item 1 uses an in-app paste field instead.
- **Per-app language picker.** Needs an `android:localeConfig` manifest entry. Left out.
- **Home-screen widget or app shortcuts.** A widget adds an exported receiver; shortcuts are a manifest change.
- **Favorites, tags or collections, cook count or history.** Need new columns or tables, a Room migration and a backup-format change.
- **Free trial, discount, lifetime-price tests, or a new Pro product.** Billing and price changes.
- **Weekly "what to cook" reminder notification.** Needs `POST_NOTIFICATIONS`. Item 2 is the in-app version.
- **Cloud sync or accounts.** Breaks the "data stays on the device" rule.
- **Any change to backup contents, Room, billing, the limit or the price.** Not needed for the six above.
