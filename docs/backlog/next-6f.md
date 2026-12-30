# Next 6 build issues, batch 6 (planning for #225)

Each section is ready to paste as a GitHub issue. Same format as `next-6e.md`. Goal: installs, retention, crash safety, policy and Pro conversion (USD 9.99 one-time, 75-recipe free limit) at no running cost.

**Duplicate check.** Written against `main` at 39d7aa0 (merge of #224). Searches actually run:
- *Merged history:* the 80 most recent `git log` subjects of `main` (back to #146). Every build issue of batch 5 has shipped: #209 share on the cook feedback sheet, #210 Surprise me, #211 process-death restoration, #212 release-config guard tests, #213 Add to meal plan demo sheet, #214 week image card. None is repeated here.
- *Earlier backlog docs:* `next-6.md` through `next-6e.md`. Their headings were compared with the six below.
- *Code and strings:* `app/src/main` was searched for the symbols and strings each item would touch (delete, undo, duplicate, sort, checked, timer, privacy). Findings are in the "Audit first" step of each item. Undo exists today for shopping items and meal plan slots only; recipe delete says "This can't be undone" (`detail_delete_message`). Duplicate recipe, sorting (recent, A-Z, rating, last cooked), cook timers, serving scaling and the privacy policy link already exist and are not repeated.
- *Open and closed GitHub issue titles:* **not checked.** `gh issue list` needs approval that this job did not have, so no issue title was compared. **A maintainer should skim the open and closed issue list once before filing; if a title below already exists, drop it.** Each spec has an "Audit first" step: if the audit finds the behavior already present, the issue shrinks to the missing test or is dropped.
- *Paths:* file names in "Files touched" come from the `app/src/main/kotlin` listing and earlier docs. New files are marked "new". Confirm each against `git ls-files` when filing.

**Flagged changes.** None of the six needs a Room migration, a backup-format change, a billing change or a new permission. None adds an exported component, an intent filter or a manifest entry. Anything that did was left out (see "Considered and left out"). Each spec repeats its own "Do not touch" list.

Constraints for all six: no `versionCode` or `versionName` change, no workflow or secret change, no billing-price change, no new paid service or dependency. Run `./gradlew assembleDebug testDebugUnitTest lint` before the PR and paste the summary in the PR body. All new strings go in all 6 locales (`values`, `-de`, `-es`, `-fr`, `-it`, `-pt-rBR`). Analytics events carry no recipe titles, URLs, notes or other user data, and a new event name or param must be added to the allow-lists in `DataSafetyGuardTest` on purpose. The AD_ID permission and Ad ID collection stay on.

Order is by expected impact.

---

## 1. Crash safety and retention: undo after deleting a recipe

**Problem.** Deleting a recipe removes it and its photo for good ("This can't be undone"). One mis-tap loses a user's own recipe, the worst outcome for a data-on-device app and a reason to uninstall. Shopping items and meal plan slots already offer Undo; recipes do not.

**Scope.**
- Audit the delete flow in `RecipeDetailViewModel.kt` and `RecipeDetailScreen.kt`, `RecipeRepository.kt`, `ImageStore.kt` and the existing undo in `ShoppingListViewModel.kt`.
- Keep the confirm dialog. After confirming, leave the detail screen and show a snackbar "Recipe deleted" with Undo. The row and photo are only removed when the snackbar times out or is dismissed. Undo cancels the pending delete, so nothing is re-inserted and no schema is touched.
- If the process dies during the window, the recipe simply still exists (safe direction). Never leave a half-deleted recipe (row gone, photo present, or the reverse).
- Report an unexpected failure through the existing `CrashReporter` with a fixed tag and no user data.
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, the manifest, the 75 limit, or the confirm dialog text beyond removing "can't be undone".
- Out of scope: a trash bin screen, delete of many recipes at once, and undo of edits.

**Acceptance criteria.**
- Delete then Undo leaves the recipe, steps, ingredients and photo exactly as before.
- Delete with no Undo removes row and photo once the snackbar goes away; a second delete during the window commits the first.
- The Pro meter counts the recipe as deleted only after the commit (never lets a free user exceed 75 through undo).

**Tests.**
- ViewModel test with a fake repository: pending, undo, commit on timeout, commit on a second delete.
- Repository test: photo file removed only on commit.
- Compose test: snackbar and Undo shown, callback fires once; `LayoutRegressionTest` addition at `fontScale = 2.0f`.

**Files touched.** `ui/recipe/RecipeDetailViewModel.kt`, `ui/recipe/RecipeDetailScreen.kt`, `ui/AppNavHost.kt` (hand the pending delete to the list), `ui/recipes/RecipeListScreen.kt` and `RecipeListViewModel.kt` if the snackbar lives there, `res/values*/strings.xml`, tests above.

---

## 2. Crash safety: survive a corrupt settings store and a bad first launch

**Problem.** A corrupt DataStore file, a failed read or a full disk at start-up can crash the app on every launch, which no user recovers from except by clearing data, losing recipes. Crash-free users is the main Play ranking signal for a small app.

**Scope.**
- Audit `SettingsRepository.kt`, `ProPromptRepository.kt`, `di/AppModule.kt` and `SpoonfileApp.kt` for DataStore creation without a `ReplaceFileCorruptionHandler`, reads without `catch`, and work on the main thread at start-up.
- Add a corruption handler that resets only the settings file to defaults, never the recipe database or photos. Wrap reads so an `IOException` yields defaults. Report once through `CrashReporter` with a fixed tag.
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, the manifest, or what the settings mean.
- Out of scope: repairing the Room database, and a "safe mode" screen.

**Acceptance criteria.**
- A garbage settings file yields default settings, the app opens, recipes are untouched, and one non-fatal is reported with no user data.
- A read `IOException` does not crash.

**Tests.**
- Unit tests writing garbage bytes to a temp DataStore file for each repository, and a throwing data source.
- Assert the crash tag is fixed and no user text is in the message (style of #189).

**Files touched.** `data/SettingsRepository.kt`, `pro/ProPromptRepository.kt`, `di/AppModule.kt`, `analytics/CrashReporter.kt` (a tag constant only), tests under `data/` and `pro/`.

---

## 3. Crash safety: size and shape limits when restoring a backup

**Problem.** Restore reads a user-picked zip. A damaged, huge or hostile file (many entries, one giant entry, odd paths) can exhaust memory or disk, or write outside the app folder. Link import was hardened in #180 and the disk-full path in #197, but the restore reader needs the same pass.

**Scope.**
- Audit `RecipeBackupZip.kt`, `BackupRepository.kt` and `data/Limits.kt` for a cap on entry count, per-entry and total uncompressed size, path traversal (`..`, absolute paths) and unreadable images.
- Where a cap is missing, reject with the existing handled "can't read this file" message before any data is replaced. Restore stays all-or-nothing: on any failure the current data is kept.
- No change to the file format, only to what is accepted when reading.
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, the manifest, or export.
- Out of scope: encryption and new file types.

**Acceptance criteria.**
- A zip bomb, a zip with a `../` entry, and a zip with too many entries are refused with no crash, no out-of-memory and no files outside the app folder.
- A valid backup made by the current app still restores exactly.

**Tests.**
- Generated zips in a temp directory (no large fixtures checked in) for each case; the current data is unchanged after each refusal.
- A round-trip test that the existing format still restores.

**Files touched.** `data/RecipeBackupZip.kt`, `data/BackupRepository.kt`, `data/Limits.kt`, tests under `app/src/test/kotlin/com/postpole/spoonfile/backup/`.

---

## 4. Pro conversion: a clear stop when a Paprika import passes the free limit

**Problem.** Importing a large Paprika export is the moment a new user has the most recipes and the most reason to pay. Today `PaprikaImportViewModel.kt` already handles the free limit: the preview stops ticking at the limit ("untick another first"), and the saved result carries `skipped` and `duplicatesSkipped` counts, so the import does not silently stop at 75. The missing piece is a "See Pro" button on that result, so a user who hit the limit gets a clear next step.

**Scope.**
- Audit first: confirm what `PaprikaImportViewModel.kt` and `PaprikaImportScreen.kt` already show on the result (imported, `skipped`, `duplicatesSkipped`) and reuse it. Do not rebuild the limit handling; the work should shrink to the button, the analytics value and tests.
- For a free user whose result has recipes skipped because of the free limit, show the existing result counts (e.g. "Imported 75 of 212 recipes") plus one "See Pro" button that opens the existing Pro screen. The Pro entry event is the existing `pro_screen_view`, which carries `AnalyticsParams.TRIGGER`. This item adds one new TRIGGER value, `import_limit`; no new event, and `SOURCE` is not used. Nothing already imported is removed and nothing is hidden. Pro users are unaffected.
- Show the Play Billing price string on the Pro screen as today, never a hard-coded price.
- Do not touch: Room schema, backup format, billing code, product ids, the price, the 75 limit, `versionCode`/`versionName`, workflows, secrets, `ProGate` rules, or other Pro prompts.
- Out of scope: trials, discounts, countdowns and any dark pattern.

**Acceptance criteria.**
- A 212-recipe archive for a free user imports 75 (minus existing), shows the count line and the button, and the button opens the Pro screen, and `pro_screen_view` carries `trigger = import_limit`.
- The skipped count is shown, and the user can import the rest after buying Pro by choosing the file again, without duplicates (existing dedupe).
- Readable at font scale 2.0, dark theme and in all 6 locales.

**Tests.**
- ViewModel test: counts, no writes beyond the limit, the analytics trigger carries no recipe text.
- Compose test: line and button visible only when some were skipped.
- `DataSafetyGuardTest` allow-list update for the new `trigger` value `import_limit`; `LayoutRegressionTest` at `fontScale = 2.0f`.

**Files touched.** `ui/importer/PaprikaImportViewModel.kt`, `ui/importer/PaprikaImportScreen.kt`, `analytics/Analytics.kt` (the `import_limit` TRIGGER value and its KDoc), `res/values*/strings.xml`, tests above.

---

## 5. Retention: tick off ingredients while cooking

**Problem.** In the kitchen people lose their place in a long ingredient list. A simple tick on each ingredient on the first Cook step is a small reason to prefer the app over a browser tab.

**Scope.**
- Audit `CookModeScreen.kt`, `RecipeUiParts.kt` and the Cook step restore (#146) for how ingredients show and what is already saved across rotation.
- Tapping an ingredient row toggles a strike-through and a checked state with a checkbox semantic. State lives in `rememberSaveable` or the existing Cook saved state only (a set of indices), and resets when Cook mode is left. It is never written to the database or the backup.
- Free for everyone. No analytics event.
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, the manifest, the Cook step flow, timers or the text size control.
- Out of scope: persisting ticks between cooks, and adding ticks to the shopping list.

**Acceptance criteria.**
- Tapping toggles; rotation and process death keep the ticks within the same Cook session; leaving Cook mode clears them.
- Rows are at least 48dp, announce checked state to TalkBack, and work at font scale 2.0.

**Tests.**
- Compose test: toggle, state kept through `StateRestorationTester`, no database write.
- `LayoutRegressionTest` addition at `fontScale = 2.0f`.

**Files touched.** `ui/recipe/CookModeScreen.kt`, `ui/recipe/RecipeUiParts.kt`, `res/values*/strings.xml` (content description only), tests above.

---

## 6. Policy and installs: accessibility guard for icon-only controls

**Problem.** Play pre-launch reports and reviews flag unlabeled buttons, and TalkBack users are a real share of installs for a kitchen app. Several features added since the last audit use icon-only buttons. No test fails when a new one has no content description.

**Scope.**
- Audit `ui/` for `IconButton`, `Icon(` with `contentDescription = null` on a clickable, and `clickable` or `toggleable` rows without a role or label.
- Add a source-guard test in the style of `DataSafetyGuardTest` that fails on an `IconButton` whose icon has a null description (decorative icons inside labeled rows allowed through a short, reviewed allow-list that names the file). Fix any case the audit finds in the same PR, adding strings in all 6 locales.
- Optionally extend `ScreenSmokeTest` to assert that every clickable node on the main screens has a label or text.
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, the manifest, layout or visuals.
- Out of scope: a full accessibility redesign and contrast changes.

**Acceptance criteria.**
- The guard passes on `main` after the fixes; adding an unlabeled `IconButton` makes it fail with a message naming the file and line.
- No visual change.

**Tests.** The guard test, and the smoke-test assertion if cheap.

**Files touched.** new test under `app/src/test/kotlin/com/postpole/spoonfile/policy/`, small fixes in `ui/**` screens as found, `res/values*/strings.xml`.

---

## Considered and left out

- **Cook timer notification in the background.** Needs `POST_NOTIFICATIONS` and likely a foreground service. Left out.
- **Share text or an image into Spoonfile (`SEND` intent filters).** Adds an intent filter on the exported `MainActivity`. Left out.
- **Per-app language picker.** Needs an `android:localeConfig` manifest entry. Left out.
- **Home-screen widget or app shortcuts.** A widget adds an exported receiver; shortcuts are a manifest change.
- **A trash bin, favorites, tags, collections or cook history.** Need new columns or tables, a Room migration and a backup-format change. Item 1 is the in-memory version of the trash idea.
- **Free trial, discount, lifetime-price tests, or a new Pro product.** Billing and price changes.
- **Reminder notifications.** Need `POST_NOTIFICATIONS`.
- **Cloud sync or accounts.** Breaks the "data stays on the device" rule.
- **Any change to backup contents, Room, billing, the limit or the price.** Not needed for the six above.
