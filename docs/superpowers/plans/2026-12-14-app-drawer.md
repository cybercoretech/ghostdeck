# App Drawer Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An A-Z app drawer that opens by swiping up on home, with search, letter headers, a fast-scroll strip, profile and notification badges, and a long-press item menu.

**Architecture:** One new `AppDrawer` composable in the app module, drawn as an overlay while open, fed by the existing catalog/`TileEnv`. The badge drawing is extracted from `AppIcon` into a shared composable so the drawer and home cannot drift. Open state and gestures live in `HomeScreen`; `BackHandler` closes the drawer before anything else.

**Tech Stack:** Kotlin, Jetpack Compose, LazyVerticalGrid, JUnit4 + Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-14-app-drawer-design.md`

## Global Constraints

- No `INTERNET`, no trackers, no new permissions, no network calls.
- The config format does not change: the drawer is a view over the catalog, not a layout.
- Hidden apps and locked profiles stay out, exactly like the "Add apps" picker.
- Touch targets at least 48 dp.
- All work on `feat/app-visibility-and-drawer` (already holds the catalog visibility fix at 44bebad).

## Review Focus

1. **A-Z with odd labels**: an app whose label starts with a digit, an accent or is blank still lands in a section (a "…" bucket), and sorting matches the picker's collator.
2. **Search while scrolling**: filtering after scrolling to a letter must not leave the grid at an out-of-range index.
3. **Fast-scroll edge letters**: tapping a letter with no apps is a no-op, not a crash.
4. **Badges**: Off draws nothing, 100+ shows "99+", and a Work app shows both its profile and count.
5. **Gesture priority**: swiping up while a sheet, menu or edit mode is open does not open the drawer; Back closes the drawer before leaving home.
6. **Long-press**: the menu targets the drawer's app, not a same-package item on home.

## Tasks

### Task 1: Shared notification badge

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/NotificationBadge.kt`
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/AppIcon.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/NotificationBadgeTest.kt`

**Interfaces:**
- Produces: `@Composable fun NotificationBadge(style: BadgeStyle, count: Int, iconSize: Dp, tag: String, modifier: Modifier = Modifier)`, `internal fun badgeText(count: Int): String`, `internal fun badgeTalkBack(label: String, style: BadgeStyle, count: Int): String?`, `const val MAX_BADGE = 99`.

- [ ] **Step 1: Write failing tests** in `NotificationBadgeTest.kt`: `badgeTextCapsAt99Plus` (`badgeText(100) == "99+"`, `badgeText(99) == "99"`), `badgeTalkBackSingularAndPlural` (`"Gmail, 1 notification"`, `"Gmail, 2 notifications"`), `dotTalkBackHasNoNumber`, `offTalkBackIsNull`.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*NotificationBadgeTest*'` → FAIL (unresolved).
- [ ] **Step 3: Implement** the composable by moving the existing dot/pill drawing out of `AppIcon.kt` (the tags `badge-$id` / `badge-count-$id` become the `tag` and `"$tag-count"`), and make `AppIcon` call it with `tag = "badge-$id"` so every existing badge test stays green.
- [ ] **Step 4: Run** the new test and `--tests '*HomeScreenTest*'` → PASS.
- [ ] **Step 5: Commit** `refactor(home): share the notification badge between home and the drawer`.

### Task 2: A-Z drawer grid with search and fast scroll

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/drawer/AppDrawer.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/drawer/AppDrawerTest.kt`

**Interfaces:**
- Consumes: `NotificationBadge` (Task 1); `CatalogState.visibleApps()`, `AppImage`, `TileEnv`.
- Produces: `@Composable fun AppDrawer(apps: List<AppEntry>, hidden: Set<AppKey>, env: TileEnv, onLaunch: (AppEntry) -> Unit, onLongPress: (AppEntry) -> Unit, onClose: () -> Unit)`, `internal sealed interface DrawerRow { data class Header(val letter: String); data class App(val entry: AppEntry) }`, `internal fun drawerRows(apps: List<AppEntry>, query: String): List<DrawerRow>`, `internal fun sectionLetter(label: String): String`.

- [ ] **Step 1: Write failing tests** in `AppDrawerTest.kt`: `rowsAreAlphabeticalWithOneHeaderPerLetter`, `blankOrDigitLabelsGoToTheOtherBucket` (`sectionLetter("") == "…"`, `sectionLetter("8 Ball") == "…"`, `sectionLetter("Émile") == "E"`), `searchFiltersAndDropsHeaders`, `hiddenAppsAreExcluded`, `tappingALetterScrollsToItsSection`, `tappingAnEmptyLetterDoesNothing`, `aWorkAppShowsItsProfileBadgeAndCount`.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*AppDrawerTest*'` → FAIL (unresolved).
- [ ] **Step 3: Implement** `AppDrawer`: a full-screen `Box` tagged `app-drawer` with the glass background, a search `BasicTextField` tagged `drawer-search`, a `LazyVerticalGrid` (`GridCells.Adaptive(minSize = 72.dp)`) tagged `drawer-grid` with header rows spanning full width (tag `drawer-header-$letter`), app tiles tagged `drawer-app-${packageName}-${userSerial}` using `AppImage` + label + profile badge + `NotificationBadge`, and a right-edge `Column` of A-Z letters tagged `drawer-letter-$letter` that calls `gridState.animateScrollToItem(indexOfSection(letter))` (a no-op when absent). A scrim tap or `BackHandler` calls `onClose`. Keep the search query in `rememberSaveable`, and reset the scroll position when the filtered list shrinks under the current index.
- [ ] **Step 4: Run** the new test → PASS.
- [ ] **Step 5: Commit** `feat(home): A-Z app drawer with search and fast scroll`.

### Task 3: Open and close the drawer from home

**Files:**
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/HomeScreen.kt` (swipe hook ~line 295-350, BackHandler ~line 280, overlay stacking ~line 370)
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/edit/EditModeTest.kt`

**Interfaces:**
- Consumes: `AppDrawer` (Task 2).
- Produces: nothing public; `HomeScreen` keeps `var drawerOpen by rememberSaveable { mutableStateOf(false) }`.

- [ ] **Step 1: Write failing tests**: `swipeUpOnHomeOpensTheDrawer` (page-grid swipe up, `app-drawer` displayed), `backClosesTheDrawerBeforeLeavingHome` (open, Back, drawer gone, `onDoneEditing` not called), `swipeUpDoesNotOpenTheDrawerInEditModeOrWithASheet`.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*EditModeTest*'` → FAIL.
- [ ] **Step 3: Implement**: on the unconsumed upward page swipe (where `onSwipeUp` is called) set `drawerOpen = true` only when `!state.editing && menu == null && !showPicker && !showWidgetPicker && openFolderId == null`; extend the existing `BackHandler` chain so the drawer is the first layer; draw `AppDrawer` above the pager with `onLaunch = { launcher.launch(it.key) }`, `onLongPress = { menu = ... }` (Task 4 wires the menu), `onClose = { drawerOpen = false }`.
- [ ] **Step 4: Run** the tests → PASS.
- [ ] **Step 5: Commit** `feat(home): open the app drawer with a swipe up`.

### Task 4: Long-press menu from the drawer

**Files:**
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/HomeScreen.kt` (`MenuTarget` / `ItemMenuHost`), `home/drawer/AppDrawer.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/drawer/AppDrawerTest.kt`, `EditModeTest.kt`

**Interfaces:**
- Produces: `ItemMenuHost(item: Item, ...)` accepts an item directly (the layout lookup stays for the home path).

- [ ] **Step 1: Write failing tests**: `drawerLongPressOpensTheItemMenuForThatApp` (a drawer app and a same-package home tile: the menu title is the drawer app's label), `menuCloseKeepsTheDrawerOpen`.
- [ ] **Step 2: Run** the two test classes → FAIL.
- [ ] **Step 3: Implement**: give `ItemMenuHost` an `item` parameter instead of resolving by id inside it (the caller resolves home items from the layout), use `combinedClickable(onLongClick = ...)` on drawer tiles, and pass `menu` state out of `HomeScreen`.
- [ ] **Step 4: Run** the tests → PASS.
- [ ] **Step 5: Commit** `feat(drawer): long-press an app for its item menu`.

### Task 5: Device pass, screenshots, docs and gate

**Files:**
- Modify: `README.md`, `AGENT_HANDOFF.md` (local), Wiki `~/Wiki/src/tools/ghostdeck.md`, vault `~/Vaults/blackbox-notes/Projects/Ghostdeck.md`
- Test: full suite

- [ ] **Step 1: Full gate** (same command chain as previous milestones: privacy-gate and charter tests, `assembleDebug testDebugUnitTest lint assembleRelease`, APK/mapping/gradle privacy gates) → exit 0.
- [ ] **Step 2: Device pass** on the 9198S tablet (`adb -s 6169efb3`): open the drawer by swiping up, search, fast-scroll, see a numeric badge, long-press an app. Save `docs/screenshots/app-drawer.png` (and `app-drawer-search.png` if it helps) and reference them in the README. Restore the tablet afterwards.
- [ ] **Step 3: Docs**: README feature line and screenshots, Wiki, vault, handoff.
- [ ] **Step 4: Commit** `docs: app drawer`.
