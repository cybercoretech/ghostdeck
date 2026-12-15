# App drawer - design

2026-12-14. Owner request: an app drawer that opens by swiping up from home, A-Z, like Nova Launcher and other popular launchers.

## Intent and why

Home should reach every installed app quickly, the way Nova does: one upward swipe, then an alphabetical list with search. The catalog fix in `44bebad` makes all 159 launcher apps visible, so the drawer can be complete.

## Goals

- Swipe up anywhere on home opens a full-screen drawer; swipe down, Back or launching an app closes it.
- A-Z presentation: alphabetical grid with letter section headers and a fast-scroll letter strip.
- Search field filtering by label.
- Each app shows icon + label, its Work/Private profile badge, and the notification count in the home badge style.
- Tap launches; long-press opens the item menu.
- Hidden apps and locked profiles stay out, exactly like the "Add apps" picker.

## Non-goals

- Drawer tabs, custom groups or folders inside the drawer.
- Dragging apps from the drawer to home.
- A separate drawer grid size (it follows the home grid).
- Background/indexing work while the drawer is closed.

## Constraints

- No `INTERNET`, no trackers, no new permissions; nothing leaves the device.
- The config format does not change: the drawer is a view over the catalog, not a layout.
- Compose only, minSdk 30.

## Approaches considered

1. **Full-screen overlay inside HomeScreen.** *Picked*: shares state, `env`, badges and the launcher with home, and the existing unconsumed-swipe hook already reports upward swipes.
2. A separate `AppDrawerActivity`. Rejected: duplicates catalog/badge wiring and complicates the Back stack for a launcher.
3. Reuse `AppPickerSheet`. Rejected: it is an "add apps" editor with Hide controls, not a launcher.

## Design

- `AppDrawer` composable in `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/drawer/AppDrawer.kt`, drawn above the pager while open.
- Entries come from `CatalogState(state.apps, state.unavailableUsers).visibleApps()`, minus `layout.hidden`, sorted with the existing collator; search filters on `label.contains(q, ignoreCase = true)`.
- `LazyVerticalGrid` with one header item per first letter (span = full width) and a right-edge letter strip that scrolls to that section's index.
- A drawer tile is a small composable around `AppImage` plus the badge helpers from `AppIcon` (shared, not duplicated).
- Open state lives in `HomeScreen` (`var drawerOpen`); the unconsumed swipe-up opens it, and `onSwipeUp` still reaches the host. Back closes it first (`BackHandler`).
- Long-press reuses `ItemMenu` by giving `ItemMenuHost` the item directly instead of resolving it from the layout.

## Verification

- Robolectric tests: A-Z headers, search filtering, fast-scroll jump, badge rendering, open/close gestures, hidden apps excluded, long-press menu.
- Device pass on the 9198S tablet with screenshots, then the full gate.
