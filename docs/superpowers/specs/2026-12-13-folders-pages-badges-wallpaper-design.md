# Folders, pages, badges and wallpaper - design

2026-12-13. Owner request: rename folders and move apps in and out; an explicit add-page option;
numeric notification counts with Nova-style style options; a wallpaper chooser that can browse any folder.

## Intent and why

Ghostdeck should keep what the owner relied on in Nova Launcher while staying privacy-first:
manageable folders, room to grow the grid, readable notification counts, and a wallpaper picker
that is not limited to the system's built-in wallpapers. Everything stays local: no network, no new
sensitive permission, and notification data stays a count.

## Goals

- Rename a folder from its long-press menu on home.
- Move an app out of a folder from the folder sheet (moving in already works by dragging onto a folder in edit mode).
- Add a page explicitly, and remove an empty one.
- Show notification counts as numbers that grow with notifications; a setting picks Off / Dot / Numbers, with a 99+ cap.
- A wallpaper chooser that opens the system file picker (any folder), previews the image, and sets home, lock screen or both.

## Non-goals

- No custom badge colours, fonts or per-app overrides (Nova has them; not now).
- No dragging items out of a folder sheet, and no nested folders.
- No in-app wallpaper gallery, cropping UI or live wallpapers; the system handles scaling.
- No badge count for widgets or the left panel.

## Constraints

- No `INTERNET`, no trackers. `SET_WALLPAPER` is a normal permission (granted at install, no prompt); the file picker needs no storage permission.
- Config compatibility: existing M1/M2 configs must load unchanged (`schema = 1`, defaults for new fields).
- minSdk 30, Jetpack Compose, one JSON config.
- The work is based on `feat/m2-widgets` (M2 is unmerged and this touches the same home/edit code); rebase onto main after M2 merges.

## Approaches considered

**Folders**
1. Edit in the folder sheet: editable title, long-press a child for actions. *Picked for move-out.*
2. Edit mode that enters a folder and drags items in and out. Rejected: a second editing surface inside home edit mode, much more state.
3. Minimal: rename from the folder's long-press menu, one "Move out" row per child. *Picked for rename* (the owner asked for it on long-press).

So: rename lives in the folder's home menu; moving out lives in the folder sheet.

**Pages**
1. Edit-bar button. *Picked*: no new gesture, works with the existing pager.
2. A trailing "+" page in the pager. Rejected: it collides with the draft page shown while dragging.
3. Keep pages implicit (status quo). Rejected: the owner asked for an explicit option.

**Badges**
1. A style setting: Off / Dot / Numbers. *Picked*: matches Nova's choice of badge styles and keeps the old dot.
2. Numbers only. Rejected: the owner asked for styles.
3. Keep the boolean dot. Rejected.

**Wallpaper**
1. `ACTION_OPEN_DOCUMENT` (SAF) + `WallpaperManager.setStream`. *Picked*: browses any folder, no storage permission.
2. `ACTION_SET_WALLPAPER` intent. Rejected: only the system picker's own sources.
3. Build a file browser in the app. Rejected: reinvents SAF and needs storage access.

## Design

### Folders (`core:model`, `app`)

- `Layout.renameFolder(folderId: String, name: String): LayoutResult`: `UnknownItem` if absent, `InvalidTarget` if it is not a `FolderItem`; the name is trimmed and kept 1..40 characters (blank falls back to "Folder").
- `Layout.takeOutOfFolder(itemId: String): LayoutResult`: finds the child inside a folder, uses the existing `detach`, and places it at `firstFreeCell()` on the page that holds the folder (`Target.Grid`). Fails with `UnknownItem` or `OutOfBounds` (no room).
- Home long-press on a folder opens `ItemMenu`, which gains a "Rename" row (`menu-rename`) for `FolderItem`s. It opens a dialog with a prefilled text field, Cancel and Save; Save applies the transform through `onLayoutChange`.
- `FolderSheet`: a child's long-press opens a small menu with "Move to home" (`folder-move-out-<id>`), plus "App info" for apps. The sheet stays open after a move, so several items can be moved.

### Pages (`core:model`, `app`)

- `Page` gains `addedByUser: Boolean = false` (serialized with a default, so old configs decode unchanged).
- `Layout.addPage(): Layout` appends `Page(addedByUser = true)`; the view model scrolls to it.
- `Layout.removePage(index: Int): LayoutResult` only removes a page that is empty when more than one page exists, so no item can be lost by a stray tap.
- `dropEmptyTrailingPages()` keeps trailing pages with `addedByUser = true` (an explicitly added page does not vanish on the next unrelated drag) but still drops implicit empty ones.
- `EditBar` gains "Add page" (`edit-add-page`) and, only while the current page is empty, "Remove page" (`edit-remove-page`). Both go through the same layout transform as the other edits.

### Badges (`core:model`, `app`)

- `Prefs.badges: Boolean` is replaced by `badgeStyle: String = "off"` (`off|dot|numeric`) plus `badgeStyleMigrated: Boolean = false`, following the `iconStyle` migration pattern: an old config with `badges = true` becomes `dot` once, and `false` becomes `off`.
- `BadgeCounts.wanted` is on whenever the style is not `off`; the listener's gating is unchanged.
- `AppIcon` gets the style and the count instead of a boolean: `dot` keeps today's dot, `numeric` draws a pill with the count, capped as "99+", theme accent background and a high-contrast text colour, sized to the icon (minimum touch-independent visual size, text scaled down for two digits). A folder shows the sum of its visible children in `numeric`, and any child in `dot`.
- Settings > Notifications replaces the toggle with a three-way choice Off / Dot / Numbers (`setting-badges-off|dot|numeric`), keeping the "needs notification access" explanation and the access request when a badge style is turned on.

### Wallpaper (`app`)

- Settings gains a "Wallpaper" row (`setting-wallpaper`) that launches `OpenDocument` with `arrayOf("image/*")`, so any folder the document picker can reach is searchable.
- The picked URI is decoded into a preview bitmap (sampled, bounded, on IO); a dialog shows it with Home / Lock screen / Both / Cancel (`wallpaper-home|lock|both`, `wallpaper-cancel`).
- Setting goes through `WallpaperManager.setStream` on IO with `FLAG_SYSTEM`, `FLAG_LOCK` or both, closing the stream and reporting an error with a toast instead of crashing.
- `android.permission.SET_WALLPAPER` is added to the manifest (normal, no runtime prompt). `PRIVACY.md` and the manifest privacy test are updated with a line saying why.

## Verification

- Model tests for each op: rename (trim, blank, wrong item), take-out (no room, child in folder, folder page), add/remove page (keeps explicit empty page, refuses a non-empty page), badge style migration.
- Robolectric UI tests: folder menu rename dialog, folder sheet move-out, edit-bar add/remove page, Settings badge radio and wallpaper row (picker launch can be faked).
- Manifest privacy test for `SET_WALLPAPER`; the full gate (privacy, charter, lint, release) as in previous milestones.
- Device smoke: add a page, rename a folder, move an app out, see a numeric badge, set a wallpaper.

## What is left to the builder

Exact pixel sizes of the badge pill and text, dialog styling, string resources, and the sampling bounds for the wallpaper preview.
