# Next 6 build issues, batch 3 (planning for #177)

Each section is ready to paste as a GitHub issue. Same format as `next-6.md` and `next-6b.md`. Goal: installs, retention, crash safety and Pro conversion (USD 9.99 one-time, 75-recipe free limit) at no running cost.

**Duplicate check.** Written against `main` at 8f80c88. Everything in `next-6.md` (#145 to #150) and `next-6b.md` (#159 to #164) has shipped and is not repeated: Cook again row, Cook step restore, merged week ingredients, share as image, migration chain test and destructive-migration guard, large-font layouts and cached thumbnails, metric/US units, shopping list grouped by store section, "Under 30 min" and "Not cooked yet" filters, Pro meter tap and calmer limit banner, StrictMode plus the screen smoke test, and the Cook mode text size control. #168 (edit a shopping item) has also shipped. Also already in the app and not repeated: backup export and restore with backup reminders (`lastBackupAt`), Paprika import, link import and shared-text import, photo scan (OCR), In-App Review, Pro prompts, and the share footer.

**Flagged changes.** None of the six needs a Room migration, a backup-format change, a billing change or a new permission. None adds an exported component or an intent filter. Anything that did was left out (see "Considered and left out"). Each spec repeats its own "Do not touch" list.

Constraints for all six: no `versionCode` or `versionName` change, no workflow or secret change, no billing-price change, no new paid service or dependency. Run `./gradlew assembleDebug testDebugUnitTest lint` before the PR and paste the summary in the PR body. All new strings go in all 6 locales (`values`, `-de`, `-es`, `-fr`, `-it`, `-pt-rBR`). Analytics events carry no recipe titles, URLs, notes or other user data.

Order is by expected impact.

---

## 1. Installs/activation: a useful first-run empty state on the Recipes tab

**Problem.** A new install opens to an empty Recipes list. Most users arrive wanting their existing recipes inside the app, and the app has four ways to do that (link, shared text from the browser, photo scan, Paprika file) plus manual entry. If the empty screen does not show them, a user who does not find the right one in the first minute uninstalls. This is the cheapest activation fix there is.

**Scope.**
- Audit the current empty state in `RecipeListScreen.kt`. Replace or extend it so that with zero recipes (and no active search or filter) it shows a short headline and up to four large action buttons: "Import from a link", "Scan a recipe", "Import from Paprika" and "Write your own". Each opens the existing screen. No new flow.
- Under the buttons, one line: "Your recipes stay on this device." Do not mention Pro or the limit here.
- The "no matches" state (search or filters active) is unchanged.
- Log `empty_state_action` with a `target` param (`link`, `scan`, `paprika`, `manual`). Reuse `AnalyticsParams.TARGET`.
- Free for everyone.
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, the import screens themselves, or the Pro prompt logic.
- Out of scope: sample recipes seeded into the database (that would write user data and count against the 75 limit), a tutorial carousel, and a new onboarding screen.

**Acceptance criteria.**
- With zero recipes the four actions show and each opens the right screen. With one or more recipes the state is gone.
- Buttons are at least 48dp, have content descriptions, and nothing clips at font scale 2.0 (the screen scrolls).
- Dark theme and all 6 locales look right.

**Tests.**
- Compose/Robolectric test in the style of `TodayPlanCardTest`: empty state shows four actions, each callback fires once, and the state is absent with one recipe.
- `LayoutRegressionTest` addition at `fontScale = 2.0f`.
- `RecipeListViewModelTest` only if the "empty" signal is new.

**Files touched.** `ui/recipes/RecipeListScreen.kt`, `ui/AppNavHost.kt` (only if callbacks need wiring), `analytics/Analytics.kt`, `res/values*/strings.xml`, tests above.

---

## 2. Crash safety: harden link import against hostile or broken pages

**Problem.** Link import is the main way new users fill the app, and it parses arbitrary third-party HTML and JSON-LD. Pages can be huge, truncated, mis-encoded, redirect in loops, answer 200 with a login wall, or carry malformed JSON-LD. Any uncaught exception, out-of-memory or hang here is a crash or ANR during the most important first session.

**Scope.**
- Audit `WebPageFetcher`, `JsonLdRecipeParser`, `MicrodataRecipeParser`, `IsoDuration` and `ImportLinkViewModel`. Add tests with awkward fixtures (see below) and fix whatever they break.
- Enforce, if not already present: a hard cap on downloaded bytes (for example 2 MB, stop reading and parse what was read or fail cleanly), connect and read timeouts, a redirect limit, `http` and `https` only, and a content-type check that tolerates a missing header.
- Parsers must never throw on bad input: wrong types (`recipeIngredient` as a string, number or object), `@graph` nesting, an empty array, a 5,000-ingredient list, `NaN` or negative durations, very long strings (cap fields to the same limits the Edit screen uses), and invalid UTF-8.
- Every failure maps to an existing user-facing error message in the ViewModel. No stack trace and no raw exception text is shown.
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, the INTERNET permission, the import preview UI, or the URL-cleaning rules from #119.
- Out of scope: new parsers, JavaScript rendering, and a new dependency.

**Acceptance criteria.**
- Each fixture below ends in either a valid preview or a handled error. None throws out of the ViewModel and none blocks the main thread.
- A 50 MB response is cut off at the cap without an OOM.
- A normal recipe page still imports exactly as before (existing parser tests unchanged and green).

**Tests.**
- Parser tests with fixtures: malformed JSON, wrong types, `@graph`, empty arrays, huge arrays, bad durations, long strings, bad encoding.
- `WebPageFetcher` test with a local `MockWebServer`-style stub or the fake already used in this repo: oversize body, slow body (timeout), redirect loop, `ftp://` URL, missing content-type, 404 and 500.
- `ImportLinkViewModelTest`: every failure type surfaces a handled error state.

**Files touched.** `importer/web/*`, `ui/importer/ImportLinkViewModel.kt`, tests above, `res/values*/strings.xml` only if a new error message is needed.

---

## 3. Crash safety/quality: Crashlytics non-fatals for caught failures, with no user data

**Problem.** Recent crash work (share intents, photo URIs, restore, imports) catches exceptions so the app does not die. But a caught exception that goes nowhere is invisible: we cannot see which import sites break, how often restore fails, or whether a handler fails silently. Crashlytics is already required in every app. Non-fatal reports are the cheapest way to turn "never crashes" into "we know what is failing", and they need no new service.

**Scope.**
- Add a small `CrashReporter` interface (`recordNonFatal(tag: String, t: Throwable)`) with a Firebase Crashlytics implementation bound in `AppModule`, and a no-op fake for tests. Follow how `Analytics` and `FirebaseAnalyticsImpl` are split.
- Call it from existing catch blocks that currently swallow or only map an exception: link import, photo scan, Paprika import, backup export and restore, `SafeLaunch` and `SafeImage`. The `tag` is a fixed short string such as `import_link` or `restore`.
- No user data: never put a recipe title, URL, note, file name, path or exception message built from user text into a key, tag or log line. Report the throwable only, and sanitize if its message can carry a URL.
- Rate-limit per tag (for example one report per tag per app session) so a loop cannot spam.
- Keep the build working without `google-services.json`: the implementation must be a safe no-op when Crashlytics is not configured, as the template already assumes.
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, the Crashlytics Gradle configuration, the AD_ID permission, or any `tools:node="remove"` rule (forbidden).
- Out of scope: ANR tooling, custom Crashlytics dashboards, and logging of any user content.

**Acceptance criteria.**
- A forced failure in each listed call site records exactly one non-fatal with the expected tag, and a second failure with the same tag in the same session records none.
- No report contains a string taken from user input (covered by a test that feeds a title and URL into the failing path and asserts they are absent).
- Behavior seen by the user is identical to today.

**Tests.**
- `CrashReporterTest` for the rate limit and the tag allow-list.
- ViewModel and repository tests that inject the fake and assert one call per failure, with the tag.
- A source-guard test in the style of `ManifestPermissionsTest` that the AD_ID permission is still present.

**Files touched.** new `analytics/CrashReporter.kt` and `FirebaseCrashReporter.kt`, `di/AppModule.kt`, the catch sites listed in Scope, tests above.

---

## 4. Pro conversion: a clear "Free vs Pro" comparison on the Pro screen

**Problem.** The Pro screen is where every prompt and the recipes counter lead. Before paying USD 9.99 a user wants to see in one glance what they get that they do not have now. If the screen only lists Pro features, a free user cannot tell which of them are actually locked (higher recipe limit, meal plan, and so on) and which are already free, so the offer reads as vague. Clarity converts better than extra prompts, and it does not add any popup.

**Scope.**
- Audit `ProScreen.kt` and add a compact two-column comparison (Free, Pro) of the real differences, taken from the code (`Limits`, `ProGate`): recipe limit (75 vs unlimited), meal plan, and any other gated feature that exists. Do not list anything that is not actually gated.
- Show the user's current count, for example "You have 68 of 75 recipes", for non-Pro users, using the same data as the recipes counter.
- Keep: the price string from Play Billing (never hard-coded), the "pay once, no subscription" wording, and the existing restore-purchase button. State plainly that existing recipes are never locked or hidden.
- Pro users who open this screen see the existing owned state, unchanged.
- Log nothing new. The existing `pro_screen_view` and its `source` attribution stay as they are.
- Do not touch: Room schema, backup format, billing code, product ids, the price, the 75 limit, `versionCode`/`versionName`, workflows, secrets, the other Pro prompts, or `ProGate` rules.
- Out of scope: new paywall screens, countdowns, discounts, free trials, and any dark pattern.

**Acceptance criteria.**
- Every Free/Pro row matches a real check in the code. A unit test fails if a listed feature is not gated.
- The count line shows the current number and never exceeds the limit text. It is hidden for Pro users.
- Readable in dark theme and at font scale 2.0 (rows wrap, nothing clips). Works in all 6 locales.

**Tests.**
- `ProViewModelTest`: count line state for 0, 74, 75 recipes and for a Pro user.
- Compose test that the comparison and price render, and that the purchase and restore buttons still call the same callbacks.
- `LayoutRegressionTest` addition at `fontScale = 2.0f`.

**Files touched.** `ui/pro/ProScreen.kt`, `ui/pro/ProViewModel.kt`, `res/values*/strings.xml`, tests above.

---

## 5. Retention/UX: quick-add suggestions on the Shopping list

**Problem.** Shopping is the weekly return-visit habit, and typing items one by one on a phone is the friction that sends people back to a notes app. The app already knows the words: every ingredient in every saved recipe, and every item the user has added before. Suggesting them as they type makes manual adding a two-tap action.

**Scope.**
- While typing in the add-item field, show up to 5 suggestions below it. Source: distinct ingredient names from saved recipes and the text of current and recently removed shopping items, matched by case-insensitive prefix or word-prefix. Compute in the ViewModel from existing flows. No new table and no new column.
- Strip quantity and unit with `QuantityScaler.split` so suggestions are names ("onion"), and keep what the user typed if they add the quantity themselves ("2 onion" keeps "2").
- Tapping a suggestion fills the field or adds the item in one tap (pick one and document it in the PR). Items already on the list are not suggested.
- Hide suggestions for an empty field. Keep the existing Undo, group-by-section and edit behavior (#160, #168) working.
- Free for everyone. Log `shopping_suggestion_tap` with no extra data.
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, `position` values, or the aisle classifier.
- Out of scope: a persisted history table, voice input, and barcode scanning.

**Acceptance criteria.**
- Typing "on" with a saved recipe containing "2 onions, diced" suggests "onions". An item already on the list is not suggested.
- No more than 5 suggestions, with stable ordering (prefix matches first, then alphabetical).
- Typing stays smooth with 75 recipes and about 1,000 ingredients (matching is off the main thread or bounded).
- Suggestion rows are at least 48dp with content descriptions, and nothing clips at font scale 2.0.

**Tests.**
- `ShoppingSuggestionsTest` (pure function): prefix, word-prefix, plural, quantity stripping, exclusion of items already listed, cap of 5, empty input.
- `ShoppingListViewModelTest`: suggestions update as the text changes and exclude list items.
- Compose test that tapping a suggestion adds or fills as chosen.

**Files touched.** new `domain/ShoppingSuggestions.kt`, `ui/shopping/ShoppingListViewModel.kt`, `ui/shopping/ShoppingListScreen.kt`, `data/RecipeRepository.kt` or `RecipeDao.kt` (only if a distinct-ingredient-name read is needed, read-only), `analytics/Analytics.kt`, `res/values*/strings.xml`, tests above.

---

## 6. Installs/quality: tablet and landscape layouts for recipe detail and Cook mode

**Problem.** Kitchens use tablets, and phones propped against the wall sit in landscape. On a wide screen a phone layout stretches text across the full width, or leaves large blank areas, which looks unfinished in the Play Store's tablet and foldable review and hurts ratings on those devices. Play also ranks apps that adapt to large screens higher on tablets.

**Scope.**
- Use `WindowSizeClass` or `LocalConfiguration` (no new dependency if the Material 3 window-size-class artifact is not already present, so check `libs.versions.toml` first) to switch layouts at widths of 600dp or more.
- Recipe detail: ingredients and steps side by side on wide screens, photo and header above. Narrow screens are unchanged.
- Cook mode: constrain the step text to a readable maximum width and center it, with the ingredients drawer as a side panel on wide screens. Keep the Back, Next and Done buttons reachable, and keep the text size control from #164 working.
- Recipes grid: use adaptive columns (`GridCells.Adaptive`) so it fills a tablet width.
- Do not set a fixed orientation, and do not change `android:screenOrientation` or any manifest entry.
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, or behavior on phones in portrait.
- Out of scope: a navigation rail, drag and drop between panes, and any new screen.

**Acceptance criteria.**
- At 840dp wide, detail shows two columns and Cook mode text does not exceed a readable line length. At 360dp wide, both screens look exactly as before.
- Rotating mid-Cook keeps the step, timers and checked ingredients (#146 still passes).
- Nothing clips at font scale 2.0 in either width.

**Tests.**
- Robolectric/Compose tests with `@Config(qualifiers = "w840dp-h900dp")` and `w360dp-h800dp` for detail and Cook mode: both columns present on wide, single column on narrow, buttons displayed.
- `LayoutRegressionTest` additions for the wide Cook mode at `fontScale = 2.0f`.
- The existing screen smoke test (#163) still passes.

**Files touched.** `ui/recipe/RecipeDetailScreen.kt`, `ui/recipe/CookModeScreen.kt`, `ui/recipes/RecipeListScreen.kt`, `gradle/libs.versions.toml` and `app/build.gradle.kts` only if the window-size-class artifact is needed and already allowed, `ui/LayoutRegressionTest.kt`, tests above.

---

## Considered and left out

- **Cook timer notification in the background.** Needs `POST_NOTIFICATIONS` and likely a foreground service, a permission and security-surface change. Still left out. Worth a separate, flagged issue if the team wants it.
- **Share an image or screenshot into Spoonfile (`SEND image/*`).** Adds an intent filter on the exported `MainActivity`. Left out as a security-surface change.
- **Home-screen widget or app shortcuts.** Good retention, but a widget adds a new exported receiver. Static app shortcuts need only a resource, but they are a manifest change, so this is for a separate flagged issue.
- **Tags, collections or a "notes" field on recipes beyond the existing rating and note.** Needs new columns, a Room migration and a backup-format change.
- **Cloud sync or accounts.** Breaks the "data stays on the device" rule.
- **Any change to backup contents, Room, billing, the limit or the price.** Not needed for the six above.
