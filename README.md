# 👻 Ghostdeck

**A privacy-first Android launcher that rearranges itself for where you are, works as a power tool, and never phones home.**

> 🚧 **Status: M2 (widgets) working, plus folders, pages, badges, wallpaper and the app drawer.** On `feat/app-visibility-and-drawer` (stacked on `feat/folders-pages-badges-wallpaper`, itself based on the unmerged `feat/m2-widgets`): M1's home core plus universal widgets - Ghostdeck tiles (Clock, Next alarm, Battery, Quick note, Next event, System) and Android AppWidgets in one grid, manual stacks you cycle with a swipe, Void surfacing with reasons, the Haunt animation, the left panel (off by default), Spectral Glass icons and tiles, and one widget picker with search. Earlier branches added folder rename and moving apps out of a folder, explicit add and remove page, notification badge styles (Off, Dot, Numbers with "99+" counts), and a wallpaper chooser that opens the system file picker so it can reach any folder. This branch adds the A-Z app drawer and makes every launcher app show up in the catalog. 359 app unit tests pass (514 across all modules), and the widget smoke test runs on a real device. Decks, search and the Command Bar come in later milestones, and there's no release APK yet.

What this branch adds:

- **App drawer** - swipe up from an empty part of home for an A-Z grid of every app: search, a fast-scroll letter strip on the right edge, notification badges on the tiles, and a long-press item menu. Back, or a tap on empty space, closes it.
- **Catalog visibility** - the launcher declares the app-visibility queries it needs, so apps that were missing from the catalog (and the drawer) now appear.

| Home | Edit mode |
|---|---|
| <img src="docs/screenshots/home.png" width="240" alt="Ghostdeck home screen with a few apps and the dock"> | <img src="docs/screenshots/edit-mode.png" width="240" alt="Ghostdeck edit mode with the edit bar"> |

| Widgets | Left panel | Spectral icons |
|---|---|---|
| <img src="docs/screenshots/home-with-widgets.png" width="240" alt="Ghostdeck home with a widget stack, a System tile and a quick note"> | <img src="docs/screenshots/left-panel.png" width="240" alt="Ghostdeck left panel open over home"> | <img src="docs/screenshots/spectral-icons.png" width="240" alt="Ghostdeck home with the Spectral Glass icon style"> |

| Folder rename | Add page | Numeric badges |
|---|---|---|
| <img src="docs/screenshots/folder-rename.png" width="240" alt="The rename folder dialog with a new name typed"> | <img src="docs/screenshots/add-page.png" width="240" alt="A new empty page with the edit bar showing Add page and Remove page"> | <img src="docs/screenshots/numeric-badges.png" width="240" alt="A home icon showing a numeric notification badge"> |

| Folder child menu |
|---|
| <img src="docs/screenshots/folder-move-out.png" width="240" alt="The folder child menu with Move to home, App info and Cancel"> |

| App drawer | Drawer search |
|---|---|
| <img src="docs/screenshots/app-drawer.png" width="240" alt="The app drawer open with letter headers and app tiles"> | <img src="docs/screenshots/app-drawer-search.png" width="240" alt="The app drawer filtered by a search for cam"> |

## 🔧 Build and install

Needs JDK 17 and the Android SDK (platform 36, build-tools 36.0.0).

```bash
export ANDROID_HOME=~/android        # your SDK path
./gradlew installDebug               # installs net.cybercoretech.ghostdeck.debug on the connected device
```

Then press Home and choose **Ghostdeck**, or accept "Set as home" in the first-run screen. The first run shows the Privacy Charter and asks for no permissions.

Checks: `./gradlew testDebugUnitTest lint assembleRelease`, then `tools/privacy-gate.sh` (see [PRIVACY.md](PRIVACY.md)). The instrumented smoke tests are `./gradlew connectedDebugAndroidTest` on a device with animations off (`adb shell settings put global animator_duration_scale 0`); `WidgetSmokeTest` adds a Clock tile, stacks a Battery tile onto it and swipes the stack.

---

## 🃏 What makes it different

| | Feature | In short |
|---|---|---|
| 🃏 | **Context Decks** | Separate workspaces (Work, Car, Night, Gaming…), each with its own layout, dock, widgets and look. They switch automatically by time, Wi‑Fi, Bluetooth, charging or headphones, and always tell you *why* |
| 🔮 | **Intelligent search** | On-device intent search: typos, synonyms (`pay` finds wallet apps), natural-language actions (`text mom I'm late`), context-aware ranking, and "Why this?" on every result |
| 🧩 | **Universal widgets** | Android widgets, Ghostdeck tiles and plugin tiles share one grid, with **smart stacks** that bring the right widget to the top |
| 🎯 | **Radial command menu** | Long-press anywhere and flick toward an action, without waiting for the menu to appear |
| 🗂️ | **Smart Groups** | Apps grouped automatically by purpose, usage and your own rules. Your overrides always win |
| ⚡ | **Power-user layer** | Remappable gestures, drawn glyphs, aliases and macros, hardware keyboard, Tasker/`adb` API, and a config file |
| 🌗 | **Adaptive interface** | Per-deck appearance profiles that follow accessibility settings, dusk and context |
| 🤖 | **Agents** | `@claude`, `@gpt`, `@gemini`, `@copilot` from the command bar. Handoff to installed apps needs no network. Optional on-device AI (Mind) and bring-your-own-key cloud AI (Link plugin). Consent chips show exactly what's sent, and agents only *propose* actions |
| 🔌 | **Plugins** | Commands and tiles from other apps (Nightwatch first). Any network access lives in the plugin, never in Ghostdeck |

## 🛡️ Privacy Charter

1. **No advertisements.** Ever, in any build.
2. **No behavioural tracking.** Ghostdeck learns from your use **only on your device**, for you, and shows you everything it has learned (11a.3).
3. **No selling or sharing of data.** There is no server to send it to.
4. **Local-first.** All settings, layouts and learned signals live on the device. Export them yourself if you want them anywhere else.
5. **Optional AI, on-device by default.** Cloud AI only through the separate Link plugin, with your own keys, and nothing is sent without you seeing exactly what.
6. **Transparent permissions.** Every permission is requested at the moment it's needed, with a plain-language reason, and listed in the Privacy Ledger.
7. **No account.** Nothing to sign up for, ever.

**Enforced, not just promised:** the core APK has **no `INTERNET` permission**, and CI fails the build if one ever appears, or if tracker code or tracker libraries show up. Builds will be reproducible and published on F-Droid. Details and how to check it yourself: [PRIVACY.md](PRIVACY.md).

## 🎨 Design

**Phantom Glass** home (frosted dark glass, soft glow), a **Terminal Ghost** command bar and agent panels (monospace, streaming), and **Void** widgets that only appear when relevant. Theme packs come from the Cybercore theme registry. Signature motion: phase shift, materialize, ghost trail, terminal stream, consent glow, haunt.

## 🧱 Architecture

```
L3  Interaction   gestures · radial · command bar · keyboard · automation · plugins
L2  Intelligence  context · deck resolver · search ranking · Smart Groups · adaptation
L1  Visual        decks · grid · icons · widgets/tiles · themes · animation
```
L1 draws, L2 decides (and records why), L3 turns input into one shared set of actions.

## 📐 Design docs

- 📄 [MVP design spec](docs/superpowers/specs/2026-11-07-ghostdeck-mvp-design.md)
- 🗺️ [M0 + M1 build plan](docs/superpowers/plans/2026-11-07-ghostdeck-m0-m1-foundation.md)
- 🧩 [M2 widgets build plan](docs/superpowers/plans/2026-11-08-ghostdeck-m2-widgets.md)
- 📄 [Folders, pages, badges and wallpaper design](docs/superpowers/specs/2026-12-13-folders-pages-badges-wallpaper-design.md)
- 🗂️ [Folders, pages, badges and wallpaper build plan](docs/superpowers/plans/2026-12-13-folders-pages-badges-wallpaper.md)
- 🛡️ [Privacy](PRIVACY.md)

## 🛠️ Stack

Kotlin · Jetpack Compose · Material 3 · kotlinx-serialization (one JSON config) · minSdk 30 / targetSdk 36 · no Google Play Services

## 📜 License

[GPL-3.0-or-later](LICENSE). Ghostdeck stays free and open, and so do its forks.

---

👻 Code & Design by Darkstardevx 🤖 Generated with Claude Code
