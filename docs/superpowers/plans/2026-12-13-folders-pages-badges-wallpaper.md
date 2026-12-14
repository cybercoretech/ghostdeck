# Folders, Pages, Badges and Wallpaper Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Rename folders and move apps out of them, add/remove pages explicitly, numeric notification badges with Off/Dot/Numbers styles, and a wallpaper chooser that browses any folder.

**Architecture:** Model ops in `core:model` (`LayoutOps`, `Config`), UI in `app` (`home/edit`, `home`, `settings`). Each feature is a small model change with tests, then a thin Compose layer wired through the existing `onLayoutChange` / `onPrefs` transforms. The wallpaper flow is a SAF picker plus `WallpaperManager`.

**Tech Stack:** Kotlin, Jetpack Compose, kotlinx-serialization, JUnit4 + Robolectric, Gradle.

**Spec:** `docs/superpowers/specs/2026-12-13-folders-pages-badges-wallpaper-design.md`

## Global Constraints

- No `INTERNET` permission, no trackers, no network calls. The only new manifest permission is `android.permission.SET_WALLPAPER` (normal, no runtime prompt).
- Notification data stays a count: never text, title or extras.
- Config compatibility: M1/M2 configs must load unchanged; new fields need defaults, and migrations run once (the `iconStyleMigrated` pattern).
- Base the branch on `feat/m2-widgets` until M2 merges, then rebase onto `main`. Never stack a second PR on the M2 PR: this branch gets its own PR after M2 merges.
- Every edit is a transform of the current layout (`onLayoutChange { it.op() }`), never a snapshot.
- `./gradlew testDebugUnitTest` must stay green after every task; the full gate runs in Task 10.

## Review Focus

1. **Old config with badges**: an M1/M2 config with `badges: true` must show dots once and never override a later user choice; `badges: false` must stay off.
2. **Explicit pages**: an added empty page must survive unrelated edits, and removing a page must never lose an item.
3. **Moving out of a folder**: on a full folder page the child goes to the first free page instead of being lost, and spans never overlap.
4. **Numeric badges at the edges**: 100+ counts cap at "99+", multi-digit numbers fit the icon at 200% font scale, and folders sum their visible children.
5. **Wallpaper input**: cancelling, a non-image, a huge image or a dead URI must not crash; the stream is always closed.

---

### Task 1: Folder operations in the model

**Files:**
- Modify: `core/model/src/main/kotlin/net/cybercoretech/ghostdeck/model/LayoutOps.kt`
- Test: `core/model/src/test/kotlin/net/cybercoretech/ghostdeck/model/LayoutOpsTest.kt`

**Interfaces:**
- Produces:
  - `fun Layout.renameFolder(folderId: String, name: String): LayoutResult`
  - `fun Layout.takeOutOfFolder(itemId: String): LayoutResult`
  - `fun Layout.firstFreeCellOn(page: Int, spanX: Int = SUB, spanY: Int = SUB): Cell?`

- [ ] **Step 1: Write the failing tests** (reuse the file's existing layout builders)

```kotlin
@Test fun renameFolderChangesItsName()
@Test fun renameFolderTrimsAndFallsBackToFolderWhenBlank()
@Test fun renameFolderRejectsAMissingOrNonFolderItem()
@Test fun takeOutOfFolderPlacesTheChildOnTheFolderPage()
@Test fun takeOutOfFolderFallsBackToFirstFreePageWhenTheFolderPageIsFull()
@Test fun takeOutOfFolderRejectsAMissingItem()
```

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew :core:model:test --tests '*LayoutOpsTest*'`
Expected: FAIL - unresolved `renameFolder` / `takeOutOfFolder`.

- [ ] **Step 3: Implement**

`renameFolder`: find the item; `LayoutResult.Err(LayoutError.UnknownItem)` if absent, `InvalidTarget` unless it is a `FolderItem`; otherwise map top-level and nested items to `folder.copy(name = name.trim().take(40).ifBlank { "Folder" })`.

`firstFreeCellOn`: scan rows then columns on one page for a `spanX`×`spanY` area that is inside the grid and overlaps nothing.

`takeOutOfFolder`: `detach(itemId)`; find the index of the top-level folder that held it; take `firstFreeCellOn(folderPage)` and `place(item, folderPage, cell)`, else fall back to `firstFreeCell()`; `OutOfBounds` if nothing fits.

- [ ] **Step 4: Run to verify they pass**

Run: `./gradlew :core:model:test --tests '*LayoutOpsTest*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add core/model/src/main/kotlin/net/cybercoretech/ghostdeck/model/LayoutOps.kt core/model/src/test/kotlin/net/cybercoretech/ghostdeck/model/LayoutOpsTest.kt
git commit -m "feat(model): rename folders and take items out of them"
```

---

### Task 2: Explicit pages in the model

**Files:**
- Modify: `core/model/src/main/kotlin/net/cybercoretech/ghostdeck/model/Layout.kt` (`Page`), `LayoutOps.kt` (`addPage`, `removePage`, `dropEmptyTrailingPages`)
- Test: `core/model/src/test/kotlin/net/cybercoretech/ghostdeck/model/LayoutOpsTest.kt`, `ConfigSerializationTest.kt`

**Interfaces:**
- Produces:
  - `data class Page(val placed: List<Placed> = emptyList(), val addedByUser: Boolean = false)`
  - `fun Layout.addPage(): Layout`
  - `fun Layout.removePage(index: Int): LayoutResult`

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun addPageAppendsAnExplicitPage()
@Test fun removePageDropsAnEmptyPage()
@Test fun removePageRefusesANonEmptyPage()
@Test fun removePageRefusesTheLastPage()
@Test fun dropEmptyTrailingPagesKeepsAnExplicitPage()
@Test fun dropEmptyTrailingPagesStillDropsImplicitOnes()
@Test fun oldConfigPagesDecodeAsNotExplicit()   // in ConfigSerializationTest
```

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :core:model:test --tests '*LayoutOpsTest*' --tests '*ConfigSerializationTest*'`
Expected: FAIL - no `addedByUser`, no `addPage`.

- [ ] **Step 3: Implement**

`addPage` = `copy(pages = pages + Page(addedByUser = true))`. `removePage` returns `OutOfBounds` for a bad index or the last page, `InvalidTarget` if the page is not empty, else `Ok(copy(pages = pages.filterIndexed { i, _ -> i != index }))`. `dropEmptyTrailingPages` keeps a trailing empty page whose `addedByUser` is true.

- [ ] **Step 4: Run to verify they pass**

Run: `./gradlew :core:model:test`
Expected: PASS (existing tests unchanged).

- [ ] **Step 5: Commit**

```bash
git commit -am "feat(model): explicit pages that survive edits"
```

---

### Task 3: Badge style preference and its migration

**Files:**
- Modify: `core/model/src/main/kotlin/net/cybercoretech/ghostdeck/model/Config.kt`, `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/HomeViewModel.kt:80,134,140,149`
- Test: `core/model/src/test/kotlin/net/cybercoretech/ghostdeck/model/ConfigSerializationTest.kt`

**Interfaces:**
- Produces:
  - `@Serializable enum class BadgeStyle { OFF, DOT, NUMERIC }`
  - `Prefs.badgeStyle: BadgeStyle = BadgeStyle.OFF`, `Prefs.badges: Boolean? = null` (legacy, written as null after migration)
  - `fun Prefs.migrateBadgeStyle(): Prefs`
  - `val BadgeStyle.isOn: Boolean get() = this != BadgeStyle.OFF`

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun m1ConfigWithBadgesTrueMigratesToDot()
@Test fun m1ConfigWithBadgesFalseMigratesToOff()
@Test fun aChosenBadgeStyleIsNotOverwrittenByTheLegacyFlag()
@Test fun badgeStyleRoundTrips()
```

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :core:model:test --tests '*ConfigSerializationTest*'`
Expected: FAIL - `badgeStyle` unresolved.

- [ ] **Step 3: Implement**

`migrateBadgeStyle()`: if `badges == null`, return unchanged; if `badgeStyle == OFF && badges == true` use `DOT`, then `copy(badges = null)`. Apply it in `HomeViewModel` next to `migrateIconStyle()` on load, and use `prefs.badgeStyle.isOn` where `prefs.badges` was read (`BadgeCounts.wanted`, `gated`, `HomeUiState.badges`).

- [ ] **Step 4: Run to verify they pass**

Run: `./gradlew :core:model:test --tests '*ConfigSerializationTest*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git commit -am "feat(model): badge style pref with a one-time migration"
```

---

### Task 4: Rename a folder from its long-press menu

**Files:**
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/edit/ItemMenu.kt`, `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/HomeScreen.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/edit/EditModeTest.kt`

**Interfaces:**
- Consumes: `Layout.renameFolder` (Task 1).
- Produces: `ItemMenu(..., onRename: () -> Unit = {})`, `@Composable fun RenameFolderDialog(name: String, onSave: (String) -> Unit, onDismiss: () -> Unit)`.

- [ ] **Step 1: Write the failing test**

```kotlin
@Test fun folderMenuRenamesTheFolder() // long-press a folder, tap menu-rename, type in rename-folder-field, tap rename-folder-save, expect a transform whose FolderItem.name is the new name
```

- [ ] **Step 2: Run to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests '*EditModeTest*'`
Expected: FAIL - `menu-rename` not found.

- [ ] **Step 3: Implement**

In `ItemMenu`, for `item is FolderItem` add `MenuRow("Rename", "menu-rename", onRename)`. In `HomeScreen`, keep `var renaming by remember { mutableStateOf<FolderItem?>(null) }`, pass `onRename = { renaming = item as FolderItem }`, and show `RenameFolderDialog(renaming.name, onSave = { name -> onLayoutChange { it.renameFolder(renaming.id, name) }; renaming = null }, onDismiss = { renaming = null })`. The dialog is a glass panel with a `BasicTextField`/`OutlinedTextField` tagged `rename-folder-field`, and Save / Cancel rows tagged `rename-folder-save` / `rename-folder-cancel`, all at least 48 dp.

- [ ] **Step 4: Run to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests '*EditModeTest*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git commit -am "feat(home): rename a folder from its long-press menu"
```

---

### Task 5: Move an app out of a folder

**Files:**
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/FolderSheet.kt`, `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/AppIcon.kt` (`ItemTile`, `AppIcon`), `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/HomeScreen.kt:370-374`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/HomeScreenTest.kt`

**Interfaces:**
- Consumes: `Layout.takeOutOfFolder` (Task 1).
- Produces:
  - `AppIcon(..., onLongClick: (() -> Unit)? = null)` and `ItemTile(..., onLongClick: (() -> Unit)? = null)`
  - `FolderSheet(folder: FolderItem, env: TileEnv, onMoveOut: (String) -> Unit, onDismiss: () -> Unit)`

- [ ] **Step 1: Write the failing test**

```kotlin
@Test fun folderSheetMovesAChildOut() // open a folder with two children, long-press one, tap folder-move-out-<id>, expect one layout transform and that takeOutOfFolder places it
```

- [ ] **Step 2: Run to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests '*HomeScreenTest*'`
Expected: FAIL - `folder-move-out` not found.

- [ ] **Step 3: Implement**

In `AppIcon` replace the plain `clickable` with `combinedClickable(onClick = ..., onLongClick = onLongClick)` when `onLongClick != null` (the existing `clickable` otherwise). In `FolderSheet`, hold `var childMenu by remember { mutableStateOf<Item?>(null) }`; each child `ItemTile(..., onLongClick = { childMenu = child })`; when `childMenu != null` show a glass panel with "Move to home" (`folder-move-out-${child.id}`), "App info" for apps, and "Cancel" (`folder-menu-cancel`), all 48 dp. `onMoveOut` calls `onLayoutChange { it.takeOutOfFolder(id) }` and keeps the sheet open.

- [ ] **Step 4: Run to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests '*HomeScreenTest*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git commit -am "feat(home): move apps out of a folder from its sheet"
```

---

### Task 6: Add and remove pages from the edit bar

**Files:**
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/edit/EditOverlay.kt` (`EditBar`), `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/HomeScreen.kt:359`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/edit/EditModeTest.kt`

**Interfaces:**
- Consumes: `Layout.addPage`, `Layout.removePage` (Task 2).
- Produces: `EditBar(..., onAddPage: () -> Unit = {}, onRemovePage: (() -> Unit)? = null)`.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun editBarAddsAPageAndMovesToIt()
@Test fun removePageIsOfferedOnlyOnAnEmptyPage()
@Test fun removePageDropsTheEmptyPage()
```

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*EditModeTest*'`
Expected: FAIL - `edit-add-page` not found.

- [ ] **Step 3: Implement**

`EditBar` draws `BarText("Add page", "edit-add-page", ...)` and, when `onRemovePage != null`, `BarText("Remove page", "edit-remove-page", ...)`. `HomeScreen` passes `onAddPage = { onLayoutChange { it.addPage() }; scope.launch { pagerState.animateScrollToPage(layoutPageCount) } }` (the new page is at index `layoutPageCount`) and `onRemovePage = if (state.layout.pages.size > 1 && state.layout.pages[pagerState.currentPage].placed.isEmpty()) ({ onLayoutChange { it.removePage(pagerState.currentPage) } }) else null`.

- [ ] **Step 4: Run to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*EditModeTest*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git commit -am "feat(home): add and remove pages from the edit bar"
```

---

### Task 7: Numeric badges on icons

**Files:**
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/AppIcon.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/HomeScreenTest.kt`

**Interfaces:**
- Consumes: `BadgeStyle` (Task 3), `env.badges` counts.
- Produces: `AppIcon(..., badgeCount: Int, badgeStyle: BadgeStyle, ...)` (replacing `badge: Boolean`), `TileEnv.badgeStyle: BadgeStyle = BadgeStyle.OFF`, `const val MAX_BADGE = 99`.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun numericBadgeShowsTheCount()
@Test fun numericBadgeCapsAt99Plus()
@Test fun dotStyleDrawsNoNumber()
@Test fun noBadgeWhenStyleIsOff()
@Test fun folderBadgeSumsItsVisibleChildren()
@Test fun numericBadgeFitsAtDoubleFontScale()
```

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*HomeScreenTest*'`
Expected: FAIL - no `badge-count` node.

- [ ] **Step 3: Implement**

Replace the boolean with the style and count. `DOT` keeps today's dot. `NUMERIC` draws a pill (`RoundedCornerShape(50)`, `tokens.accent` background) at top-end with `Text(if (count > MAX_BADGE) "99+" else "$count")`, `fontSize` scaled down for 2+ digits and clamped by the icon size, `color` chosen for contrast against the accent (reuse `Contrast`). Tag the pill `badge-$id` and the text `badge-count-$id`. TalkBack: `"$label, $count notification(s)"` for numeric (or `has notifications` for dot), and folders sum `visibleChildren` counts. Off draws nothing.

- [ ] **Step 4: Run to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*HomeScreenTest*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git commit -am "feat(home): numeric notification badges"
```

---

### Task 8: Badge style in Settings

**Files:**
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/settings/SettingsScreen.kt:180-188`, `app/src/main/kotlin/net/cybercoretech/ghostdeck/MainActivity.kt` (Settings call), `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/HomeViewModel.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/settings/SettingsScreenTest.kt`

**Interfaces:**
- Consumes: `BadgeStyle` (Task 3), numeric rendering (Task 7).
- Produces: Settings rows `setting-badges-off`, `setting-badges-dot`, `setting-badges-numeric`.

- [ ] **Step 1: Write the failing test**

```kotlin
@Test fun badgeStyleChoiceWritesThePref() // tap setting-badges-numeric -> prefs.badgeStyle == NUMERIC
```

- [ ] **Step 2: Run to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests '*SettingsScreenTest*'`
Expected: FAIL - `setting-badges-numeric` not found.

- [ ] **Step 3: Implement**

Replace the `ToggleRow` with three `ChoiceRow`s (Off / Dot / Numbers) writing `it.copy(badgeStyle = ...)`; when a non-off choice is made and `!notificationAccessGranted`, call `onOpenNotificationAccess()`. `HomeViewModel` uses `style.isOn` for `BadgeCounts.wanted` and gating.

- [ ] **Step 4: Run to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests '*SettingsScreenTest*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git commit -am "feat(settings): badge style choice (off, dot, numbers)"
```

---

### Task 9: Wallpaper chooser

**Files:**
- Modify: `app/src/main/AndroidManifest.xml`, `app/src/main/kotlin/net/cybercoretech/ghostdeck/settings/SettingsScreen.kt`, `app/src/main/kotlin/net/cybercoretech/ghostdeck/MainActivity.kt`, `PRIVACY.md`
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/settings/WallpaperDialog.kt`, `app/src/main/kotlin/net/cybercoretech/ghostdeck/settings/Wallpaper.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/settings/WallpaperDialogTest.kt`, `app/src/test/kotlin/net/cybercoretech/ghostdeck/ManifestPrivacyTest.kt`, `SettingsScreenTest.kt`

**Interfaces:**
- Produces:
  - `SettingsScreen(..., onWallpaper: () -> Unit)`, row `setting-wallpaper`.
  - `@Composable fun WallpaperDialog(preview: ImageBitmap?, onSet: (flags: Int) -> Unit, onDismiss: () -> Unit)`, tags `wallpaper-home`, `wallpaper-lock`, `wallpaper-both`, `wallpaper-cancel`, `wallpaper-preview`.
  - `fun setWallpaper(context: Context, uri: Uri, flags: Int): Result<Unit>` in `Wallpaper.kt` (opens the stream, `WallpaperManager.setStream`, always closes).

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun wallpaperRowCallsBack()               // SettingsScreenTest
@Test fun setWallpaperPermissionIsDeclared()     // ManifestPrivacyTest
@Test fun wallpaperDialogOffersHomeLockAndBoth() // WallpaperDialogTest
@Test fun wallpaperCancelSetsNothing()
@Test fun badUriReturnsFailureInsteadOfThrowing() // WallpaperTest: an unreadable URI gives Result.failure, no exception
```

- [ ] **Step 2: Run to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests '*SettingsScreenTest*' --tests '*ManifestPrivacyTest*' --tests '*WallpaperDialogTest*'`
Expected: FAIL - `onWallpaper` unresolved, no permission, no dialog.

- [ ] **Step 3: Implement**

Manifest: `<uses-permission android:name="android.permission.SET_WALLPAPER" />`. Settings: a `NavRow("Wallpaper", "setting-wallpaper", onWallpaper)` under Appearance. `MainActivity`: `rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) preview = decodePreview(uri) }`, `onWallpaper = { launcher.launch(arrayOf("image/*")) }`, and show `WallpaperDialog(preview) { flags -> setWallpaper(this, uri, flags) }`; on success toast "Wallpaper set", on failure toast the error. Decode the preview off the main thread with a bounded sample size. `PRIVACY.md` gets one line: `SET_WALLPAPER` is a normal permission used only when the owner picks an image, and the picked file never leaves the device.

- [ ] **Step 4: Run to verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*SettingsScreenTest*' --tests '*ManifestPrivacyTest*' --tests '*WallpaperDialogTest*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git commit -am "feat(settings): wallpaper chooser from any folder"
```

---

### Task 10: Docs, device pass, full gate

**Files:**
- Modify: `AGENT_HANDOFF.md` (local), Wiki `~/Wiki/src/tools/ghostdeck.md`, vault `~/Vaults/blackbox-notes/Projects/Ghostdeck.md`, `README.md` (status, feature details and the new screenshots)
- Test: the full suite

- [ ] **Step 1: Run the full gate**

Run:
```bash
bash tools/tests/test-privacy-gate.sh && bash tools/tests/test-charter-sync.sh && ./gradlew assembleDebug testDebugUnitTest lint assembleRelease && tools/privacy-gate.sh apk app/build/outputs/apk/release/app-release-unsigned.apk && tools/privacy-gate.sh mapping < app/build/outputs/mapping/release/mapping.txt && tools/privacy-gate.sh gradle
```
Expected: exit 0.

- [ ] **Step 2: Device pass** on an Android 11+ device (the `9198S` tablet): rename a folder, move an app out, add and remove a page, see a numeric badge change, set a wallpaper from the picker. Save screenshots of each into `docs/screenshots/` (`folder-rename.png`, `add-page.png`, `numeric-badges.png`, `wallpaper-picker.png`) and reference them from the README. Note any limitation.

- [ ] **Step 3: Update the README** (status line, the folders/pages/badges/wallpaper details, the new screenshots), the Wiki, the vault and the handoff with the branch, what changed, the device result and any gotchas.

- [ ] **Step 4: Commit**

```bash
git commit -am "docs: folders, pages, badges and wallpaper"
```
