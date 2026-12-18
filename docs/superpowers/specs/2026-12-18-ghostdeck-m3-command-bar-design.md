# Ghostdeck M3: Intelligent Command Bar (design)

**Date:** 2026-12-18 · **Status:** draft for owner review · **Parent spec:** [2026-11-07-ghostdeck-mvp-design.md](2026-11-07-ghostdeck-mvp-design.md) (§8, §8.5, §8.5a, §8.7 Layer 0, §2b, §10a.3, §11a.3, §13, §16 M3)

This document refines the parent spec for M3 and records what the owner decided on 2026-12-18. Where it says nothing, the parent spec applies.

## 1. Intent

The Command Bar should be **the fastest way to reach anything on the phone** (parent Goal 3). You type a few letters and get the app, shortcut, contact, sum, conversion, timer, setting or handoff you meant, even with typos, ranked by your own habits, with "Why this?" on every result. All of it runs on the device. The core APK keeps **no INTERNET permission**.

## 2. Decisions

| Decision | Who | Detail |
|---|---|---|
| Swipe-up opens the Command Bar | **Owner, 2026-12-18** (option A) | The A-Z drawer from PR #4 becomes the bar's "apps" view. With nothing typed the bar shows Recent, then All apps A-Z. The drawer's own search field goes away, because the bar's input replaces it |
| Habit signal: launch log by default, Usage Access as opt-in | **Owner, 2026-12-18** | Ghostdeck logs the launches made through it, with no permission needed. An opt-in **Usage Access** toggle (`PACKAGE_USAGE_STATS`, special access) adds the apps you open from anywhere, for better ranking |
| Engine = pure-Kotlin in-memory index in a new `:engine:search` module | Claude (spec §4 hands the stack to Claude) | See §4 Approaches |
| Learned signals live in their own app-private file, not in the layout config | Claude | Keeps history out of exports, and makes Clear history / Learning off simple |
| M3 ships as three PRs: M3a, M3b, M3c | Claude | See §7 |
| Deck commands (`deck car`, `pin gym 1h`, `why`) move to **M4**; plugin verbs (`nw status`) move to **M5** | Claude | Decks and plugins don't exist yet. The grammar reserves the verbs (§5.4) |

## 3. Goals, non-goals, anti-goals

**Goals**
1. Swipe-up → bar → launch in the time it took to open the old drawer. Keystroke → results **< 16 ms** for apps, shortcuts and commands on the 9198S tablet (parent §13).
2. Typo-tolerant, initials-aware, accent-blind search over apps (all profiles), app shortcuts and, opt-in, contacts.
3. Commands that need no network: calculator, unit conversion, timers/alarms, settings, web-search handoff, phrases (`text mom I'm late`), AI Handoff (`@claude …`).
4. Ranking that learns locally (frecency, time of day, corrections), is explainable (**Why this?**), and can be seen, reset and switched off.
5. Smart Groups in the apps view and, optionally, Smart Folders on home.
6. The Terminal Ghost look (parent §2b.1) with the Terminal stream and textures.

**Non-goals (M3)**
- Deck verbs and `searchBoost` (M4); plugin verbs, aliases, macros, the automation API (M5); the Mind scorer (v0.2); full Privacy Ledger and What Ghostdeck knows (M6; M3 ships only the search section, §5.9)
- Bulk multi-select in the apps view, `apps --unused 60d` (later; they need the M3b usage data, so they fit M5 or M6)
- Drawer tabs, horizontal drawer pages, a separate drawer grid size (parent §6.3 extras)
- Voice input

**Anti-goals (from the parent, restated because M3 is where they bite)**
- Any keystroke or query leaving the phone, from the core or any plugin
- Asking for contacts or Usage Access before the feature is switched on
- A "smart" result the user can't explain: every score has a Why this? breakdown
- Settings sprawl: M3 adds one settings section (§5.9), no more

## 4. Approaches considered

| | Approach | Trade-off | Verdict |
|---|---|---|---|
| **A** | **Pure-Kotlin in-memory index + pluggable sources and scorers in `:engine:search`** | We write the matcher and parsers ourselves. In return: JVM unit tests with no Android, microsecond scoring, fully explainable scores, and the `ResultScorer` hook Mind needs | **Chosen** |
| B | Jetpack AppSearch | Persistent on-device index, but no Damerau typo tolerance, ranking that is hard to explain, and a new dependency to index a few hundred apps | Dropped: fails Why this? and typo tolerance |
| C | Room + SQLite FTS4/5 | Prefix match and persistence, but no fuzzy matching, and it brings back the KSP/Room setup the project dropped for one JSON config | Dropped: fails typo tolerance, conflicts with the config decision |

## 5. Design

### 5.1 Modules and layers (parent §2a)
- **`:engine:search`** (new, `org.jetbrains.kotlin.jvm`, depends on `:core:model`, **no Android imports**): index, matcher, sources that need no platform access (calculator, units, time phrases, the phrase parser, the lexicon resolver, handoff parsing), ranking, signals model, the Smart Groups `Grouper` and rule language.
- **`:core:model`**: gains the shared **`Action`** sealed type (§5.3) and the Smart Groups override and Smart Folder models (§5.10). The existing `ItemAction` stays as is, because it is serialised in the config, and gets an `ItemAction.toAction()` mapping.
- **`:core:data`**: gains `SignalsStore` (§5.7), next to `ConfigStore`.
- **`:app`**: the Compose bar under `commandbar/`, following how `home/drawer/` lives in `:app` today, plus the Android adapters that feed the engine (catalog, `LauncherApps` shortcuts, contacts, `UsageStatsManager`, intent-filter probing, action execution).

### 5.2 Engine shape
```
Query(text) ──► Parser ──► one of: Verb(…) │ Handoff(@target, text) │ FreeText
                                   │
              Sources (each returns Candidates for the query)
   AppsSource · ShortcutsSource · ContactsSource · CalculatorSource · UnitsSource
   TimerAlarmSource · SettingsSource · PhraseSource · LexiconSource · HandoffSource · WebFallback
                                   │
                         Ranker: match × Π ResultScorer
   FrecencyScorer · TimeOfDayScorer · CorrectionScorer · (M4 DeckBoostScorer) · (v0.2 MindScorer)
                                   │
                  List<Result(action, title, subtitle, kind, score, reasons: List<Reason>)>
```
- `interface Source { fun candidates(q: ParsedQuery, ctx: SearchContext): List<Candidate> }`
- `interface ResultScorer { fun factor(c: Candidate, ctx: SearchContext): Factor }`, where `Factor(value: Double, reason: Reason)`. A factor of 1.0 is neutral. **Learning off** removes every scorer except match quality (parent §11a.3).
- `Reason` is plain data (`label`, `detail`, `value`) that the Why this? sheet renders. Example: `match "sig" → Signal: prefix 0.92 · used 14× this week ×1.6 · usually opened 8–9 am ×1.2`.
- The index is rebuilt off the main thread when the catalog or shortcuts change, never per keystroke. Each keystroke runs on `Dispatchers.Default`, and a newer keystroke cancels the older run (latest wins).

### 5.3 The shared `Action` type (parent §2a L3)
`sealed interface Action` in `:core:model`, with M3's cases: `OpenApp(AppKey)`, `OpenShortcut(pkg, id, userSerial)`, `ShowAppShortcuts(AppKey)`, `Dial(number)`, `Sms(number, body)`, `SetTimer(seconds, label?)`, `SetAlarm(hour, minute, label?)`, `OpenSettings(SettingsTarget)`, `WebSearch(text)`, `Handoff(pkg, text, viaProcessText: Boolean)`, `CopyText(text)`, `OpenGhostdeckSettings(section?)`. M4 and M5 add deck and plugin cases. The bar executes actions through one `ActionRunner` in `:app`. Gestures and swipe actions use it too once M5 lands.

### 5.4 Grammar and parsing (parent §8.4)
- `<verb> <args>` with built-in verbs: `call`, `text`, `timer`, `alarm`, `remind me in`, `wake me at`, `?` (web), `=` (calc, optional), `@<target>` (handoff), `apps` (the apps view). `deck`, `pin`, `unpin`, `why` and plugin verbs are **reserved**: they parse but show "Comes with Context Decks (M4)" or "Comes with plugins (M5)" instead of fuzzy-searching.
- Anything that doesn't parse is free text: a fuzzy search, plus any calculator or unit result, plus the web fallback row.
- Verbs and their arguments get autocomplete hints (a muted ghost-text suffix, accepted with Tab or →).

### 5.5 Matching (parent §8.5)
- Normalise: lowercase, strip accents (NFD, as `sectionLetter` does today), collapse spaces.
- Match the label **and** aliases: package-name segments (`com.google.android.GoogleCamera` → `google`, `camera`), shortcut labels, `ApplicationInfo.category` words, and (M3b) lexicon synonyms.
- Score with fzf-style subsequence scoring (prefix and word-start bonuses, gap penalty) plus initials (`gm` → Google Maps). If nothing scores, fall back to Damerau-Levenshtein on tokens: distance ≤ 1 for tokens of 4 or fewer characters, ≤ 2 for longer ones, with adjacent QWERTY keys costing 0.5. Typo matches score below every exact or subsequence match.
- Apps in work or Private profiles are labelled as they are in the drawer today. A locked Private Space hides its apps from results.
- **Hidden apps stay hidden in the bar too** (Recent, A-Z, groups and search results). They're unhidden in Settings as today. *(Claude's call: hiding an app should mean you don't run into it by typing.)*

### 5.6 Sources by PR

| Source | PR | Notes |
|---|---|---|
| Apps (all profiles) | M3a | From the existing catalog |
| App shortcuts | M3a | `LauncherApps.getShortcuts` (already used by `AppLauncher`). Refreshed on catalog change and, at most every 5 minutes, when the bar opens |
| Calculator | M3a | Our own recursive-descent parser: `+ - * / ^ %`, parentheses, `x% of y`, `sqrt abs round ln log`, `pi e`. The result row's action is `CopyText` |
| Units | M3a | A fixed table: length, mass, temperature, volume, speed, area, time, data (SI **and** IEC, `MB` vs `MiB`). **No currency** |
| Timers / alarms (explicit) | M3a | `timer 10m`, `alarm 6:30` → `AlarmClock.ACTION_SET_TIMER/ACTION_SET_ALARM` (normal permission `com.android.alarm.permission.SET_ALARM`, no prompt) |
| Settings | M3a | Keywords → `Settings.Panel.*` (internet, volume, NFC, Wi-Fi) or the matching `Settings.ACTION_*` screen (Bluetooth, battery, DND, display…), plus Ghostdeck's own settings sections |
| Web fallback | M3a | `?text`, or the last row "Search web for …" → `Intent.ACTION_WEB_SEARCH`. If nothing on the phone handles it, the row is hidden. The launcher never touches the network |
| Phrases | M3b | Rules: `text <contact> <body>`, `call <contact>`, `wake me at <time>`, `remind me in <duration>`, `timer for <duration>` → the actions above. `Sms` uses `ACTION_SENDTO smsto:` with `sms_body` (no SMS permission); `Dial` uses `ACTION_DIAL` (no `CALL_PHONE`) |
| Contacts | M3b | **Opt-in** `READ_CONTACTS`. Requested the first time you type `call`/`text` (an "Allow contacts search" row) or from the settings toggle, never up front. A contact with several numbers shows one row per number |
| Intent lexicon | M3b | A bundled `assets/lexicon/en.json` (≈ 300 synonym → capability entries). Each capability resolves to installed apps by probing intent filters (`ACTION_IMAGE_CAPTURE`, `geo:`, `ACTION_SEND` mime types, media-browser services…). Probing runs on catalog change and is cached |
| AI Handoff (Layer 0) | M3c | `@claude <text>` etc. Targets: a known list (Claude, ChatGPT, Gemini, Copilot, Perplexity, Le Chat; package names **checked on a real device** before shipping) plus **any** installed app that accepts `ACTION_SEND text/plain` (`@<app label>`). Uses `ACTION_PROCESS_TEXT` where the app supports it, otherwise `ACTION_SEND` with `setPackage`. The row shows the exact text being handed off; nothing is sent until you tap it |

### 5.7 Signals (owner decision: launch log by default, Usage Access opt-in)
- **`SignalsStore`** keeps `search-signals.json` in app-private `filesDir`. It is never in the config export, never in backups (`allowBackup=false` already), and never on the clipboard. Per app: launch count, last launch, a **24-bucket hourly histogram** (local time), and the source (`launcher` or `usage-access`). It also holds corrections and, when **Keep history** is on, the last 100 queries.
- **Launch log (default, M3a):** every launch through Ghostdeck (home, dock, folders, bar, apps view) records an event. Frecency = Σ decay(event) with a **7-day half-life** (parent §8.3). M3a ships frecency and the Recent row; M3b adds the time-of-day and correction scorers.
- **Usage Access (opt-in, M3b):** a settings toggle, "Better suggestions (Usage Access)". It deep-links to the system Usage Access screen with a plain-words explanation. When granted, `UsageStatsManager` daily stats are merged in, read **when the bar opens, at most every 15 minutes**, on a background dispatcher (parent §13 battery: no work with the screen off). Revoking it, or switching it off in Ghostdeck, drops the `usage-access` data at once. `PACKAGE_USAGE_STATS` is declared in the manifest (it is an app-op, so declaring it grants nothing by itself).
- **Corrections (M3b):** when a query's picked result wasn't #1, `normalisedQuery → AppKey` gets a boost. Capped at 500 entries, with a 30-day half-life.
- **Learning off** stops recording and ignores stored signals. **Forget everything** deletes the file.

### 5.8 The bar (L3 + Terminal Ghost, parent §2b.1, §8.1)
```
┌──────────────────────────────┐
│ ❯ RECENT                     │   nothing typed: Recent (one row, home grid's column count)
│  [Signal] [Maps] [Term] [Cam]│   then ALL APPS: the PR #4 A-Z grid, letter strip,
│ ❯ ALL APPS   [A-Z|GROUPS] A  │   badges and long-press menu (GROUPS toggle lands in M3c)
│  [Alpha] [Apple] [Atlas]  …  │
├──────────────────────────────┤
│ ❯ sig▌                 [×]   │   input at the bottom, block caret, mono
└──────────────────────────────┘
typed: the grid gives way to a ranked list, best result nearest the input:
   Search web for "sig"                     WEB
   Signal · New message                     SHORTCUT
   Signal                                   APP      ← Enter runs this
```
- **Opening:** swipe up on home (replacing the drawer's open gesture, keeping its overlay guards), any letter on a hardware keyboard while home has focus (the letter carries over), and a search pill in the dock that is **off by default** and switched on in settings.
- **Closing:** Back, swipe down at the top of the list, or running an action, as the drawer does today. The drawer's open/close tests move over to the bar.
- **Keyboard:** Enter runs the top result; ↑/↓ move through results; Tab accepts the hint, or opens a row's secondary actions when no hint is showing; Esc closes.
- **Rows:** tap runs the action. Long-press opens the row menu: **Why this?** (M3b), App info, Uninstall, Add to home, Hide, the same rows the drawer menu offers today (`inLayout = false`). "Pin to deck" arrives with M4.
- **Look:** Terminal Ghost from M3a: JetBrains Mono, `❯` prompt, a near-opaque panel (~92%) with an accent hairline, small uppercase mono labels, kind tags. **M3c** adds the Terminal stream (Why this? text streams in line by line, shown at once with reduce-motion) and the textures (AGSL `RuntimeShader` scanlines and glow on API 33+, a static overlay or nothing below that, parent §2b.6).
- **Accessibility:** every row has one merged TalkBack description ("Signal, app"), a polite live region announces the result count after a pause in typing, 48 dp rows, and it holds up at 200% font scale.

### 5.9 Settings: one new section, "Search & suggestions" (M3b)
Learning on/off · Keep history on/off · Clear history · Search contacts (asks for the permission when switched on) · Better suggestions (Usage Access) · Search pill in the dock · **What Ghostdeck knows → Search**: readable top apps per time of day, the learned corrections (each removable) and the frecency list, with **Reset**. This is the search slice of parent §11a.3. The rest arrives in M6.

### 5.10 Smart Groups and Smart Folders (M3c, parent §8.5a)
- **`Grouper`** in `:engine:search`. Purpose groups come from the existing `AppPurposes` / `ApplicationInfo.category` plus lexicon capabilities. Usage groups (Daily / Weekly / Rarely / Never over 60 days) come from `SignalsStore`; without Usage Access they cover only launches through Ghostdeck, and the screen says so. Rule groups use the parent's filter language (`purpose=finance OR label~/bank|pay/i`, `package^=net.cybercoretech`). It re-runs only on package or signal changes.
- **Overrides** (pin into a group, exclude, rename, reorder) are user choices, so they live **in the config** (and are exported), unlike learned signals. An "auto" badge marks inferred membership.
- **Where groups appear:** the apps view's `A-Z | GROUPS` toggle (grouped, collapsible) and, optionally, a **Smart Folder** on home: a new layout item that references a group and updates live. It needs a `:core:model` item type plus a config migration test, like the badge-style migration did.
- **New installs:** a snackbar, "Signal installed → added to Social. [Undo] [Put on home]".

### 5.11 Manifest changes (the privacy gate stays as it is)
`READ_CONTACTS` (M3b, runtime, opt-in) · `PACKAGE_USAGE_STATS` (M3b, special access, opt-in) · `com.android.alarm.permission.SET_ALARM` (M3a, normal) · `<queries>` intents for `ACTION_SEND text/plain`, `ACTION_PROCESS_TEXT`, `ACTION_DIAL`, `SENDTO smsto:`, `ACTION_WEB_SEARCH`, `SET_TIMER`/`SET_ALARM`, plus the lexicon's probe intents. **Still no `INTERNET`.** CI's privacy gate must pass unchanged. PRIVACY.md and the charter-sync test are updated for the two opt-in permissions.

## 6. Testing
- **JVM (`:engine:search`):** matcher (prefix, initials, accents, typo bounds, adjacency), parser and grammar, calculator (precedence, `%`, errors), units (every category, round trips), phrase rules, ranking with fixed signals, decay maths, correction cap, the Grouper and the rule language. A **latency test**: 600 apps + 3,000 shortcuts, with p95 per keystroke reported and failing above 16 ms on the JVM (it runs in CI; the bound is generous because CI machines vary).
- **Robolectric Compose (`:app`):** swipe-up opens the bar; the empty state shows Recent and the A-Z grid; typing filters; Enter launches the top result and closes; Back and swipe-down close; a hardware letter key opens the bar pre-filled; the long-press menu rows; Why this? content; contacts permission row; the drawer tests migrated, not deleted. Animations off, as in the existing tests (`RobolectricMotion`).
- **Device pass** on the 9198S tablet (6169efb3, API 30) for each PR, with screenshots for the README. Instrumented tests on the owner's Android 17 phone stay blocked until androidx.test is upgraded (a separate fix, see §9).
- **Gate per PR:** the tool test scripts, `assembleDebug testDebugUnitTest lint assembleRelease`, and the APK/mapping/gradle privacy gates, all exiting 0.

## 7. Delivery: three PRs, merged in order (no stacking)

| PR | Done when |
|---|---|
| **M3a: engine + bar** | `:engine:search` with matcher, apps, shortcuts, calculator, units, explicit timers/alarms, settings, web fallback, and frecency from the launch log; the `Action` type and `ActionRunner`; the bar UI in Terminal Ghost style; swipe-up opens the bar and the drawer is its apps view; keyboard entry and navigation; the Recent row. Latency test green |
| **M3b: smarter search** | Phrases, opt-in contacts, the intent lexicon, time-of-day and correction scorers, opt-in Usage Access, Why this?, the "Search & suggestions" settings section with What Ghostdeck knows → Search |
| **M3c: groups, handoff, polish** | Smart Groups (apps view toggle, overrides, auto badge, install snackbar), Smart Folders on home, AI Handoff (Layer 0), the Terminal stream, textures |

Each PR updates the README, the Wiki page, the vault note and the local AGENT_HANDOFF.md (owner standard).

## 8. Left to the builder
- Class and file names inside the modules; exact fzf scoring constants; how many result rows show (enough to fill above the keyboard)
- The full settings keyword table and unit table contents, within §5.6
- The lexicon's 300 entries (English; editable later through the config)
- Visual details within Terminal Ghost and the theme rules (parent §9.2), including the kind tags and the hint styling
- Whether the bar's ViewModel is new or part of `HomeViewModel` (prefer new)

## 9. Risks and notes
- **androidx.test on Android 17:** instrumented tests fail before any assertion on the owner's S25 (runner 1.7.0). Worth fixing before or alongside M3a so the bar's smoke test can run on the phone; the version that fixes it must be checked in the androidx release notes.
- **Play Store later:** `PACKAGE_USAGE_STATS` and `READ_CONTACTS` need declared rationales. Both are opt-in and explained in the Privacy Ledger, which fits parent §14.4.
- **Handoff package names** change over time: they're verified on a device, and the generic "any app that accepts shared text" path covers drift.
- **No `/dev/kvm` on blackbox:** there's no emulator, so device checks rely on the tablet.
