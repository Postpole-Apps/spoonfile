# Next 6 build issues, batch 4 (planning for #191)

Each section is ready to paste as a GitHub issue. Same format as `next-6.md`, `next-6b.md` and `next-6c.md`. Goal: installs, retention, crash safety, policy and Pro conversion (USD 9.99 one-time, 75-recipe free limit) at no running cost.

**Duplicate check.** Written against `main` at 43826e9 (merge of #190). Sources checked:
- *Merged history:* the full `git log` of `main` (every commit subject from the initial commit to #190), plus a search of `app/src/main` for the code each idea would touch.
- *Earlier backlog docs:* `next-6.md` (#145 to #150), `next-6b.md` (#159 to #164) and `next-6c.md` (#179 to #184). #179, #180, #181, #182 and #184 have shipped (empty state, link import hardening, Crashlytics non-fatals, Free vs Pro comparison, wide layouts). #183 (shopping quick-add suggestions) is the last open build issue from batch 3 and is not repeated here.
- *Open and closed GitHub issues:* the issue list could not be queried from this job (`gh` was not permitted in the sandbox). The check against issue titles is therefore limited to the issue numbers referenced in commit subjects and in the three backlog docs. **A maintainer should skim the open and closed issue list once before filing; if a title below already exists, drop it.**

Already in the app and not repeated: Cook again row, Cook step restore, merged week ingredients, share as image, migration chain test, large-font layouts, metric/US units, shopping list sections, recipe filters, Pro meter tap, StrictMode and screen smoke test, Cook text size, edit shopping item, empty state, hardened link import, non-fatal reporting, Free vs Pro comparison, wide layouts, backup export and restore with reminders, Paprika/link/shared-text/photo imports, In-App Review, Pro prompts (`recipe_cap_near`, `imports_3`, `cooked_week`), the "Shared from Spoonfile" footer, and ingredient text in recipe search.

**Flagged changes.** None of the six needs a Room migration, a backup-format change, a billing change or a new permission. None adds an exported component, an intent filter or a manifest entry. Anything that did was left out (see "Considered and left out"). Each spec repeats its own "Do not touch" list.

Constraints for all six: no `versionCode` or `versionName` change, no workflow or secret change, no billing-price change, no new paid service or dependency. Run `./gradlew assembleDebug testDebugUnitTest lint` before the PR and paste the summary in the PR body. All new strings go in all 6 locales (`values`, `-de`, `-es`, `-fr`, `-it`, `-pt-rBR`). Analytics events carry no recipe titles, URLs, notes or other user data. The AD_ID permission and Ad ID collection stay on.

Order is by expected impact.

---

## 1. Installs: a "Tell a friend" row in Settings

**Problem.** The app has one organic growth path today: the footer on text shares and the Play link on the image card. Both only fire when a user shares a recipe. A happy user who just wants to recommend the app has no button for it, and word of mouth is the only install channel that costs nothing.

**Scope.**
- Audit `SettingsScreen.kt` and `ui/share/ShareLauncher.kt`. Add a "Tell a friend" row that opens the system share sheet with a short text and the Play Store link. Reuse the same link constant and the same safe-launch path as the existing shares (no crash when no app can handle it, see #129).
- The text is one fixed, localized sentence plus the link. No user data in it.
- Free for everyone. Place it near the Rate/Contact rows, not in the Pro card.
- Log `share_app` with no extra data.
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, the Pro prompts, the recipe share footer switch, or the manifest.
- Out of scope: referral codes, rewards, deep links, and any prompt or popup that asks users to share.

**Acceptance criteria.**
- Tapping the row opens the chooser with the text and link. With no handler the app shows the existing "no app to share with" message and does not crash.
- Row is at least 48dp, has a content description, and does not clip at font scale 2.0.
- All 6 locales and dark theme look right.

**Tests.**
- Unit test for the intent builder (action, type, text contains the Play link, no extra data).
- Settings Compose test: row present, callback fires once.
- `CopyRulesTest` still passes for the new strings (no "no ads" claims).

**Files touched.** `ui/settings/SettingsScreen.kt`, `ui/share/ShareLauncher.kt`, `analytics/Analytics.kt`, `res/values*/strings.xml`, tests above.

---

## 2. Retention: share or copy the Shopping list as text

**Problem.** Shopping is the weekly return-visit habit, but the list is stuck inside the app. People shop as a household: they want to send the list to a partner or paste it into a notes or chat app. Today the only way out is retyping it. Every send also shows the app to a new person.

**Scope.**
- Audit `ShoppingListScreen.kt`. Add an overflow action "Share list" that sends plain text through `ACTION_SEND`, grouped by the store sections already shown (#160), one item per line, unchecked items only by default. Checked items are left out.
- Reuse the safe share launcher. Respect the existing "Shared from Spoonfile" footer switch from #92: footer only when the user has it on.
- Disabled (or hidden) when the list is empty or all items are checked.
- Free for everyone. Log `shopping_list_share` with no extra data.
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, `position` values, the aisle classifier, or Undo behavior.
- Out of scope: live collaborative lists, accounts, and sync.

**Acceptance criteria.**
- A list with items in three sections produces text with three headed groups, in the on-screen order.
- Checked items are excluded; an empty result never opens the chooser.
- Footer appears only when the setting is on.

**Tests.**
- `ShoppingListTextFormatterTest` (pure function): grouping, order, checked excluded, empty, long names, footer on and off.
- `ShoppingListViewModelTest`: share enabled state follows the list.
- Compose test: menu item present and its callback fires once.

**Files touched.** new `exporter/ShoppingListTextFormatter.kt` (next to `RecipeTextFormatter.kt`), `ui/shopping/ShoppingListScreen.kt`, `ui/shopping/ShoppingListViewModel.kt`, `analytics/Analytics.kt`, `res/values*/strings.xml`, tests above.

---

## 3. Crash safety: low-storage and disk-full handling for photos, cache and backup

**Problem.** Recent crash work covered share intents, photo URIs, restore and imports. One class is still open: the device runs out of space. Saving a recipe photo, writing the scan cache, rendering the share image and exporting a backup all write files. On a nearly full phone, an `IOException` or `FileNotFoundException` from any of them must not take the app down or leave a half-written file that later fails to load.

**Scope.**
- Audit every file write in `ImageStore`, `ScanCache`, `RecipeCardRenderer`, `BackupRepository` and `RecipeBackupZip`. Make each one: write to a temp file, then rename; catch `IOException` (and `SecurityException` where a content URI is involved); delete the partial file; return a handled failure.
- Map each failure to an existing user-facing message where one fits (for example the backup "could not save" message). Add one short "Not enough free space" message only if no existing one fits.
- Report the caught exception through the existing `CrashReporter` with a fixed tag (#181). No path, file name or recipe text in the report.
- Do not touch: Room schema, backup format (file contents and version stay identical), billing, `versionCode`/`versionName`, workflows, secrets, or the restore validation rules from #89.
- Out of scope: storage permission changes, scoped storage migration, and a storage usage screen.

**Acceptance criteria.**
- With a writer that throws mid-write, saving a photo keeps the recipe without the photo (or keeps the old one) and shows a handled message. No partial file remains.
- A failed backup export leaves no corrupt `.zip` and the "last backup" time is not updated.
- A successful write behaves exactly as today.

**Tests.**
- Unit tests with a failing `OutputStream` or a read-only directory for each writer: no throw, partial file removed, correct result type.
- `BackupRepository` test: failed export does not touch `lastBackupAt`.
- ViewModel tests that the handled state surfaces and the reporter gets one call with the expected tag.

**Files touched.** `data/ImageStore.kt`, `data/BackupRepository.kt`, `data/RecipeBackupZip.kt`, `importer/ocr/ScanCache.kt`, `ui/share/RecipeCardRenderer.kt`, the ViewModels that show the result, `res/values*/strings.xml` only if a new message is needed, tests above.

---

## 4. Policy: a Data safety source-guard test

**Problem.** The Play Data safety form and `docs/play-listing.md` say what the app collects (GA4, Crashlytics, Ad ID, AdMob, on-device data only). Nothing stops code from drifting away from that: a new analytics parameter that carries user text, a new permission, or a new SDK would quietly make the disclosure wrong, and a wrong Data safety form is a policy strike. The repo already guards permissions in `ManifestPermissionsTest`. The rest of the disclosure has no guard.

**Scope.**
- Add source-guard unit tests, in the style of `ManifestPermissionsTest` and `CopyRulesTest`, that fail when:
  - the merged manifest declares any permission outside an explicit allow-list (INTERNET, ACCESS_NETWORK_STATE, AD_ID, and whatever the manifest has today), or any exported component other than `MainActivity` and the library ones already present;
  - an `AnalyticsParams` name or a logged event name is not in an allow-list that lives in the test (so adding one forces a conscious edit), and no param name looks like user content (`title`, `url`, `note`, `name`, `text`);
  - `docs/play-listing.md` does not mention each declared data type (analytics, crash logs, device or other IDs, ads) and the privacy policy URL string is non-empty and `https`.
- Keep the AD_ID permission check: it must stay present and no `tools:node="remove"` may appear anywhere in the manifests.
- Tests only, plus a short note in `docs/play-listing.md` listing what the guards cover. No app code change.
- Do not touch: app code, Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, or the Play listing copy rules.
- Out of scope: legal text changes, consent flow changes, and a new privacy screen.

**Acceptance criteria.**
- All new tests pass on `main` as it is.
- Adding a dummy permission, a dummy analytics param named `recipe_title`, or `tools:node="remove"` on AD_ID makes a test fail (checked once by hand and noted in the PR).

**Tests.** The three guards above, each with a clear failure message that says which file to update.

**Files touched.** new tests under `app/src/test/kotlin/com/postpole/spoonfile/` (next to `ManifestPermissionsTest.kt` and `copy/`), `docs/play-listing.md` (short note only).

---

## 5. Pro conversion: a useful Meal plan preview for free users

**Problem.** The meal plan is the strongest Pro feature, but a free user who opens it should understand why it is worth the price before paying. If the gate shows only a lock and a button, it asks for money for something unseen. A read-only preview turns the gate into a demo, and it adds no popup.

**Scope.**
- Audit how `MealPlanScreen.kt` and `ProGate` treat a non-Pro user today. If a bare lock or redirect is all they see, replace it with a read-only preview of a 7-day week built from static, localized sample text (not from the user's recipes and not written to the database), with one clear "Unlock with Pro" button to the Pro screen.
- The preview is clearly labelled "Example" and none of its controls change data. Pro users and their data are unaffected.
- Keep the existing `source` attribution on the Pro screen view so the funnel stays readable. Log nothing new unless an event for this entry point is missing, in which case reuse the existing Pro entry event with a new `source` value.
- State that existing recipes are never locked or hidden. Show the Play Billing price string, never a hard-coded price.
- Do not touch: Room schema, backup format, billing code, product ids, the price, the 75 limit, `versionCode`/`versionName`, workflows, secrets, `ProGate` rules, or other Pro prompts.
- Out of scope: free trials, discounts, countdowns, time-limited unlocks, and any dark pattern.

**Acceptance criteria.**
- A free user sees the preview with all 7 days and one CTA that opens the Pro screen. No row of the preview can be edited or saved.
- A Pro user sees the real meal plan exactly as before.
- Readable in dark theme and at font scale 2.0, and in all 6 locales.

**Tests.**
- Compose test: free state shows the example label and the CTA; Pro state shows the real screen; tapping the CTA calls the same callback as today.
- `MealPlanViewModelTest`: no database writes happen in the free state.
- `LayoutRegressionTest` addition at `fontScale = 2.0f`.

**Files touched.** `ui/mealplan/MealPlanScreen.kt`, `ui/mealplan/MealPlanViewModel.kt` (only if the state needs a flag), `ui/pro/ProGate.kt` (read only, no rule change), `res/values*/strings.xml`, tests above.

---

## 6. Retention: show "last time" notes where the cook starts

**Problem.** After Done in Cook mode the user can rate the recipe and write a note for next time (#79), and the list shows a last-cooked stamp (#63). But the note is only useful if the user sees it again at the moment they cook the dish a second time. If it is buried, writing it feels pointless and the habit loop is weaker. Seeing "less salt next time" on the next cook is the payoff that brings people back.

**Scope.**
- Audit `RecipeDetailScreen.kt`, `ui/recipe/LastCooked.kt` and `CookModeScreen.kt`. If the last rating and note are not already shown, show them on the detail screen above the ingredients as a compact card ("Last time: 4 stars, 'less salt'"), and as a one-line, dismissible hint on the first Cook mode step.
- Use the data already stored. No new field.
- Hidden when there is no note and no rating. Long notes are truncated with an expand control. Notes are plain text and never logged.
- Free for everyone. Log nothing new.
- Do not touch: Room schema, backup format, billing, `versionCode`/`versionName`, workflows, secrets, the rating sheet itself, Cook step restore (#146), or the text size control.
- Out of scope: a cook history list, charts, and editing past notes.

**Acceptance criteria.**
- A recipe cooked once with a note shows the card on detail and the hint on the first Cook step. A never-cooked recipe shows neither.
- Dismissing the hint does not delete the note, and rotating mid-Cook keeps the step and the dismissed state.
- No clipping at font scale 2.0, and the card works at the wide layouts from #184.

**Tests.**
- Compose tests: card with note, with rating only, with neither, and with a very long note.
- Cook mode test: hint shown on step 1 only, and dismiss is remembered across recreation.
- `LayoutRegressionTest` addition at `fontScale = 2.0f`.

**Files touched.** `ui/recipe/RecipeDetailScreen.kt`, `ui/recipe/RecipeDetailViewModel.kt`, `ui/recipe/LastCooked.kt`, `ui/recipe/CookModeScreen.kt`, `res/values*/strings.xml`, tests above.

---

## Considered and left out

- **Cook timer notification in the background.** Needs `POST_NOTIFICATIONS` and likely a foreground service. Permission and security-surface change. Still left out.
- **Share an image or screenshot into Spoonfile (`SEND image/*`).** Adds an intent filter on the exported `MainActivity`. Left out.
- **Per-app language picker.** Needs an `android:localeConfig` manifest entry. Left out as a manifest change.
- **Home-screen widget or app shortcuts.** A widget adds an exported receiver. Shortcuts are a manifest change. Left for a separate, flagged issue.
- **Favorites, tags or collections.** Needs new columns, a Room migration and a backup-format change.
- **Cook count or cook history.** Needs a new table or column and a backup change.
- **Free trial, discount or lifetime-price tests.** Billing and price changes.
- **Cloud sync or accounts.** Breaks the "data stays on the device" rule.
- **Any change to backup contents, Room, billing, the limit or the price.** Not needed for the six above.
