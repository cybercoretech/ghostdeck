# 👻 Ghostdeck

**A privacy-first Android launcher that rearranges itself for where you are, works as a power tool, and never phones home.**

> 🚧 **Status: M0, M1, M2 and all of M3 are merged on `main`: M3a (the Command Bar), M3b (smarter search) and M3c (Smart Groups, AI Handoff and polish), plus folders, pages, badges, wallpaper and the app drawer. M4a (Context Decks by hand) is in review.** What's on `main`: M1's home core plus universal widgets - Ghostdeck tiles (Clock, Next alarm, Battery, Quick note, Next event, System) and Android AppWidgets in one grid, manual stacks you cycle with a swipe, Void surfacing with reasons, the Haunt animation, the left panel (off by default), Spectral Glass icons and tiles, and one widget picker with search. The Command Bar finds apps, shortcuts and settings, does sums and conversions, and hands a timer, alarm or web search to the app that does it, all on the device; M3b made it smarter and M3c added groups and handoff (below). There's also folder rename and moving apps out of a folder, explicit add and remove page, notification badge styles (Off, Dot, Numbers with "99+" counts), a wallpaper chooser that opens the system file picker so it can reach any folder, the A-Z app drawer, and every launcher app showing up in the catalog. 562 app unit tests pass (922 across all modules), and the widget smoke test runs on a real device. Decks that switch themselves (M4b), their look (M4c) and plugins come in later milestones, and there's no release APK yet.

Most recent additions - **Context Decks, by hand** (M4a, in review):

- **A home per context** - a deck is a home of its own: its pages, its dimmed apps, its search boosts. **Home** is always there and always last. Start one from a template (Personal, Work, Car, Night, Gym, Gaming, Travel) or as a copy of any deck.
- **Switch three ways** - tap the deck chip above home's pages, pinch out on home for the switcher, or type `deck car` in the Command Bar. A switch you make sticks until the next change.
- **Pins** - `pin car 1h`, `pin work until 18:00` or `pin night forever` (or the deck sheet's Pin rows); `unpin` hands back to the default. An ended pin is noticed the next time home comes back.
- **Why this deck?** - tap the chip (or type `why`) for the reason ("Pinned until 17:49", "Picked by you"), Pin and Unpin, and the last 50 switches. TalkBack says each switch ("Car deck. Picked by you.").
- **Dim and boost** - long-press an app for **Dim in Car** (faint and grey in that deck, still one tap away) or **Boost in search** (ranked higher there; **Why this?** says "Boosted in Car deck").
- **Manage in one place** - long-press a deck in the switcher to rename it, pick an emoji and an accent, move it or delete it. Settings → Home → **Deck chip** hides the chip. Templates already carry rules (time, Wi-Fi, Bluetooth, headphones); they start switching decks by themselves in M4b. Still no INTERNET permission.

Earlier - **groups, handoff and polish** (M3c):

- **Smart Groups** - the apps view gets an `A-Z | GROUPS` toggle. Apps sort themselves by purpose (Social, Media, Games, Navigation, Work, Tools, Other) from what they can do, and a group marked `· auto` was filled by Ghostdeck. **BY USE** groups apps into Daily, Weekly, Rarely and Never from launches kept on the device (plus Usage Access if you turn it on).
- **Your groups, your rules** - long-press an app for **Move to group** or **Remove from group**, long-press a header to rename, reorder or delete. **+ NEW GROUP** takes a rule like `package^=com.google` or `purpose=social OR label~/bank/i`, shows the live match count as you type, and points a caret at any mistake.
- **Smart Folders** - **Put on home** turns a group into a home folder that keeps itself up to date. Delete the group and the folder says so instead of vanishing.
- **New install announced** - "SignalWarden installed → added to Other", with **Undo** and **Put on home**, for 6 seconds.
- **AI Handoff** - `@claude`, `@gpt` or `@gemini` followed by text opens that app with the text filled in (Android's PROCESS_TEXT, or plain share when an app has no PROCESS_TEXT). Ghostdeck never sends anything and still has no INTERNET permission.
- **Terminal touches** - **Why this?** lines stream in, and the bar gets faint scanlines (a GPU shader on Android 13+, plain lines below). Settings → Appearance → **Textures**: Off, Subtle or On. With reduce motion or battery saver on, Subtle shows nothing and On shows plain lines.
- **Fixes** - the menu over the bar is opaque, Ghostdeck ranks below **Ghostdeck settings** even after you use it, the Usage Access switch can always be turned off (with an **Open Usage Access** button while it isn't allowed), and browsers land in Tools rather than Social.

Earlier - **smarter search** (M3b):

- **Learns what you mean** - picks below the top result are remembered for that search, apps you open at this hour rank higher, and words like `selfie`, `directions` or `pdf` find the apps that can do it. Long-press any result for **Why this?**: what matched and every factor, in plain words.
- **People, only if you ask** - `call mom` and `text sam running late` find contacts and open your dialer or messaging app with the number (and message) filled in; nothing is placed or sent for you. Contacts are read only after you tap **Allow contacts search**, and only in memory.
- **Better suggestions, opt-in** - turn on Usage Access and Ghostdeck sees which days you used each app (read on the device, at most every 15 minutes); take it back and the data is dropped.
- **You can see and erase all of it** - Settings → Search & suggestions: Learning, Keep search history, Search contacts, Usage Access, an optional search pill above the dock, and **What Ghostdeck knows**, which lists what was learned with Remove and Reset. Still no INTERNET permission.
- **Quicker** - a keystroke over 600 apps, 3,000 shortcuts and 1,000 contacts takes about 8 ms at p95.

Earlier - the **Command Bar** (M3a):

- **One swipe, one box** - swipe up on home (or start typing on a keyboard) and the bar opens at the bottom, by your thumb. With nothing typed it shows **Recent** (from a launch log kept only on the device) above the A-Z apps view that replaced the drawer.
- **Forgiving search** - apps, app shortcuts and common settings, ranked fzf-style: `sig` finds Signal, `gm` finds Gmail, and typos like `spotfy` still find Spotify. The best result sits nearest the input; Enter runs it, ↑/↓ move, Tab finishes a verb.
- **Answers without a network** - `14*23` gives `= 322` and a tap copies it; `5 mi in km` converts length, mass, temperature, volume, speed, area, time and data.
- **Handoff to your apps** - `timer 10m` and `alarm 6:30` go to your clock app, `?ramen` to your browser's search, `bluetooth` straight to the setting. Ghostdeck itself still has no INTERNET permission; the only new permission is `SET_ALARM` (granted at install, no prompt).
- **Coming later, said plainly** - verbs for later milestones (`deck`, `pin`, `why`) answer with a notice instead of failing silently.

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

| Command Bar | Search | Calculator |
|---|---|---|
| <img src="docs/screenshots/command-bar-empty.png" width="240" alt="The Command Bar with Recent apps above the A-Z apps view and the input at the bottom"> | <img src="docs/screenshots/command-bar-results.png" width="240" alt="Results for sig with Signal selected nearest the input"> | <img src="docs/screenshots/command-bar-calc.png" width="240" alt="The Command Bar showing = 322 for 14*23"> |

| Why this? | Search & suggestions |
|---|---|
| <img src="docs/screenshots/command-bar-why.png" width="240" alt="The Why this? sheet for Signal: a prefix match on Signal, used once recently, score 1.59"> | <img src="docs/screenshots/settings-search.png" width="240" alt="The Search and suggestions settings: Learning, Keep search history, Search contacts, Usage Access and the dock search pill"> |

| Groups | Smart Folder |
|---|---|
| <img src="docs/screenshots/command-bar-groups.png" width="240" alt="The apps view in GROUPS mode with the Social · auto group: mail, messaging and chat apps"> | <img src="docs/screenshots/smart-folder.png" width="240" alt="The Media Smart Folder open over home, with its apps and an Edit group link"> |

| AI Handoff | New install |
|---|---|
| <img src="docs/screenshots/handoff.png" width="240" alt="The Command Bar with @gpt hello there and an Ask ChatGPT handoff row"> | <img src="docs/screenshots/install-snackbar.png" width="240" alt="Home with a snackbar: SignalWarden installed, added to Other, with Undo and Put on home"> |

| Deck chip | Why this deck? | Deck switcher |
|---|---|---|
| <img src="docs/screenshots/deck-chip.png" width="240" alt="The Car deck chip above home's first row of icons"> | <img src="docs/screenshots/deck-sheet.png" width="240" alt="The Car deck sheet: Pinned until 17:49, a note that rules switch decks from the next update, Pin and Unpin rows, and the switch history"> | <img src="docs/screenshots/deck-switcher.png" width="240" alt="The deck switcher: Car active, Home, and New deck"> |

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
