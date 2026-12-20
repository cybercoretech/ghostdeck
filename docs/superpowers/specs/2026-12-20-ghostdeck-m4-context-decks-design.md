# Ghostdeck M4: Context Decks + Adaptive (design)

**Date:** 2026-12-20 · **Status:** draft for owner review · **Parent spec:** [2026-11-07-ghostdeck-mvp-design.md](2026-11-07-ghostdeck-mvp-design.md) (§7, §7.6, §2b.4, §9.0.1, §11a, §13, §16 M4)

This document refines the parent spec for M4. Where it says nothing, the parent spec applies. On 2026-12-20 the owner approved the scope and the three-PR split, and left the rest to Claude. Every "Claude" row in §2 is open to correction.

## 1. Intent

A **deck** is a complete home: its own pages, dock, widgets, hidden and dimmed apps, search boosts and look. Decks are the owner's "multiple independent workspaces". They work **fully by hand**: you switch from the chip, a pinch or `deck car`. They can also **switch themselves** on time, Wi-Fi, Bluetooth, charging or headphones. **Every switch says why**, because unexplained "magic" switches are a parent anti-goal. The look adapts to the deck, to Android's accessibility settings and, optionally, to dusk. Every adaptation can be seen and turned off.

## 2. Decisions

| Decision | Who | Detail |
|---|---|---|
| Scope = parent §16 M4, split into three PRs: M4a, M4b, M4c | **Owner, 2026-12-20** | §7 |
| All seven templates ship (Personal, Work, Car, Night, Gym, Gaming, Travel) | Claude (owner did not pick) | §5.6 |
| Device passes check time, charging, headphones and Bluetooth first; Wi-Fi rules ship, but location is asked for only when a Wi-Fi rule is added | Claude | §5.4, §6 |
| Each deck owns a full `Layout`, cloned from the active deck or a template when created | Claude | §4 A1; `Deck.layout` already exists |
| Decks are decided on resume by a pure `resolve()`, from signals that in-process callbacks collect. No alarms, no manifest receivers, no services | Claude | §4 A2. Switches only apply on resume by default (parent §7.3), so an alarm would buy nothing |
| Signals, pins and history live in an app-private `deck-state.json`, not in the exported config | Claude | Same reasoning as M3's signals file. Rules, decks and their layouts are user choices, so they do export |
| A manual switch is a pin "until next change" | Claude | Parent §7.3 lists manual as a trigger but does not say when it ends. "Until next change" means until the set of matching decks changes, so a manual pick holds until something real happens |
| Appearance profile is a curated subset: icon size, labels, motion, accent, typeface, dusk | Claude | Parent §7.6 also lists corner style and dock size. They are left out because of the "settings sprawl" anti-goal. Grid size is already per deck, because it lives in each deck's `Layout` |
| Ambient-light contrast boost is left for later | Claude | Parent §7.6 marks it optional and off by default. It needs a sensor listener, which goes against the zero-work-when-idle budget |
| Per-deck wallpaper is supported, home screen only (`FLAG_SYSTEM`) | Claude | The lock screen is never touched. The wallpaper is set once per switch, not per frame |
| Phase shift on API 30–32 uses layered colour-filtered copies instead of AGSL | Claude | §4 A3 |

## 3. Goals, non-goals, anti-goals

**Goals**
1. More than one deck, each with its own layout, switchable by hand in **one gesture or one bar command**.
2. Automatic switching from the parent §7.2 triggers, with priority, pins, a **30 s** delay on Bluetooth and Wi-Fi *disconnects*, and **no switch mid-drag, in edit mode, or while Ghostdeck is visible** (unless the user turns that on).
3. **Why** every time: the chip sheet ("Car is active because: connected to `Mazda BT` (since 08:12). Next: Home when it disconnects."), the last 50 switches in history, a TalkBack announcement on each switch, and `why` in the bar.
4. Per-deck **dimmed apps** (40 % opacity, grayscale) and **search boosts**: a `DeckBoostScorer` in the M3 scorer chain, with its own Why this? line.
5. **Smart stack rotation**: a stack shows its most relevant member, with "Why this?" on long-press. A pinned stack never rotates.
6. **Appearance profiles** combined by an `AppearanceAdapter` with system accessibility, power saver, the Car context and optional dusk. Each part is listed in the deck sheet and can be switched off.
7. **Phase shift** on deck switch and theme change: a 450–550 ms chromatic split. With animations removed it falls back to a 150 ms crossfade.

**Non-goals (M4)**
- The radial menu, gestures remapping and macros (M5). Pinch-out opens the deck switcher, as parent §6 already says
- An ambient-light sensor; location-based ("geofence") rules; NOT/OR inside one rule (a rule stays an AND; OR comes from several rules, as in parent §7.2)
- Corner style and dock size settings
- Syncing decks between devices; deck sharing

**Anti-goals (from the parent, restated because M4 is where they bite)**
- A switch with no reason the user can find in one tap
- Asking for location or Bluetooth before a rule that needs it is added
- Background location: Wi-Fi SSIDs are read on resume, while Ghostdeck is in the foreground, so `ACCESS_BACKGROUND_LOCATION` is never needed
- Any foreground service, wakelock, polling loop or exact alarm
- Network access of any kind: still no INTERNET permission

## 4. Approaches considered

**A1. How a deck's home is stored**
- *(chosen)* **Full layout per deck**, cloned when the deck is created. Editing a deck changes only that deck, which is easy to explain. The model already has `Deck.layout`, and edit mode already writes through `updateActiveLayout`. It costs some duplication in the config file, which is small (a few KB per deck).
- *Shared base layout plus per-deck overrides.* Less duplication, but every edit raises the question "did I change this deck or all of them?". Rejected.

**A2. When decks are decided**
- *(chosen)* **On resume and on signal change, by a pure function.** Callbacks (Bluetooth ACL, audio devices, battery, network) update a `DeckSignals` value while the process lives. On start, current state is read directly (battery sticky intent, Bluetooth profile proxies, audio devices). `resolve()` runs on resume. While Ghostdeck is visible it also runs on signal changes and on a minute tick, but those results are applied only if "Switch while open" is on. Otherwise they are queued until the next resume. This gives zero work while the screen is off.
- *AlarmManager at time-window edges plus manifest receivers.* The parent mentions them, but switches only apply on resume, so they would wake the device for nothing. Rejected; recorded as a change from the parent.
- *Foreground service.* Parent anti-goal. Rejected.

**A3. Phase shift below API 33 (no `RuntimeShader`)**
- *(chosen)* **Two colour-filtered copies** (red and cyan channel) of the outgoing frame, offset and skewed in a `graphicsLayer`, settling onto the new deck. It looks close to the AGSL version and costs two extra layers for about 500 ms.
- *Crossfade only.* Simpler, but the tablet (API 30) is the main test device and would never show the signature move. Rejected.

## 5. Design

### 5.1 Modules

- **`:core:model`**: `Deck` gains fields, all with defaults so existing configs load unchanged (schema stays `1`): `rules: List<DeckRule>`, `dimmed: Set<AppKey>`, `searchBoost: Set<AppKey>`, `appearance: AppearanceProfile`, `wallpaper: String?` (app-private file name). `Deck.layout.hidden` is already per deck. New `@Serializable` types: `DeckRule(conditions: List<Condition>)`, and `sealed interface Condition` with `TimeWindow(startMin, endMin, days)`, `WifiSsid(ssid)`, `BluetoothDevice(address, name)`, `Charging`, `Headphones`. `Action` gains `SwitchDeck(id)`, `PinDeck(id, until: PinUntil)`, `Unpin` and `ShowDeckWhy`.
- **New `:engine:decks`** (pure JVM, like `:engine:search`):
  - `resolve(decks, signals, pin, now) -> Resolution(deckId, reason, next?)`
  - the hysteresis rule
  - pin expiry
  - the history ring (50)
  - `Sunset.at(zone, date)`: NOAA formula, with coordinates from a bundled `zone1970.tab` subset (public domain, IANA tzdata). No location
  - `AppearanceAdapter.combine(profile, system, context, dusk) -> Appearance + parts`
- **`:app`**:
  - `DeckSignalsSource`, which extends the existing `void/Signals.kt` inputs with Bluetooth and Wi-Fi
  - `DeckController`, which owns the resume and queue logic
  - the chip, sheet, switcher, deck manager and rule editor
  - the Phase shift layer
- **`:engine:search`**: `DeckBoostScorer` (×1.5, reason "Boosted in Car"), plus `deck` / `pin` / `unpin` / `why` parsing. The reserved-verb notice goes away for these verbs.

### 5.2 Resolution (parent §7.3, made exact)

1. If a pin exists and has not expired, the pinned deck wins, with reason "Pinned until 18:00" / "for 1 h" / "until next change" / "indefinitely". A pin whose deck was deleted is dropped.
2. Otherwise, the first deck in **priority order** with a matching rule wins. A rule matches when all its conditions hold. A deck's rules are ORed. Reason: the matching conditions in words, plus "since HH:MM".
3. Otherwise **Home** (always last, no rules, cannot be deleted).
4. **Hysteresis:** a Bluetooth device or Wi-Fi SSID counts as still connected for 30 s after it disconnects. Connects count at once.
5. **Time windows** may cross midnight (`22:00–07:00`). Days apply to the window's start day.
6. **"Until next change" pins** end when the set of decks with a matching rule changes.
7. **Next:** the sheet names what would end the current state, when it can know it: the end of a time window, a disconnect, or a pin expiry.
8. **Never mid-drag or in edit mode:** the result is queued and applied when edit mode ends.

`resolve()` is the parent's scenario-table test target. Rows cover every trigger, priority, pin kinds and expiry, hysteresis edges (29 s / 31 s), windows across midnight, a deleted pinned deck, and a deck with no rules.

### 5.3 Switching and explaining

- **Applying a switch:**
  - publish the new active deck (config `activeDeckId`, saved)
  - run Phase shift
  - set the deck wallpaper if it has one
  - announce for TalkBack: "Car deck, connected to Mazda BT"
  - append to history (time, from, to, reason)
- **Deck chip:** top of page 1. It shows only when more than one deck exists, and Settings can hide it. Tapping it opens the **deck sheet**:
  - the reason and Next
  - **Pin** (1 h, until a time, until next change, indefinitely), **Switch**, **Edit rules**
  - the Appearance parts with switches (M4c)
  - **History**
- **Switcher:** pinch out on home, or Switch in the sheet. It shows the decks with icon, accent and name in priority order, plus **New deck**. Long-press a deck to edit, reorder or delete it.
- **Bar verbs:**
  - `deck <name>` switches (a pin "until next change")
  - `pin <name> [1h|30m|until 18:00|forever]`
  - `unpin`
  - `why` opens the deck sheet
  - Long-pressing an app row gets **Boost in this deck** and **Dim in this deck**

### 5.4 Triggers and permissions (parent §7.2)

| Condition | Read how | Permission, asked when the condition is added |
|---|---|---|
| Time window + days | The clock, on resume and on the minute tick while visible | none |
| Charging | `ACTION_BATTERY_CHANGED` sticky + registered receiver (already in `Signals.kt`) | none |
| Headphones | `AudioDeviceCallback` (already in `Signals.kt`) | none |
| Bluetooth device | Bonded-device picker. Connected state from `ACTION_ACL_CONNECTED/DISCONNECTED` while alive, plus A2DP/HEADSET profile proxies on start | API 31+: `BLUETOOTH_CONNECT` (runtime). API 30: `BLUETOOTH` (normal, `maxSdkVersion="30"`) |
| Wi-Fi SSID | On resume: `NetworkCallback` with `FLAG_INCLUDE_LOCATION_INFO` (API 31+), `WifiManager.connectionInfo` (API 30) | `ACCESS_FINE_LOCATION` + `ACCESS_COARSE_LOCATION`, foreground only. If location is off in Android, the rule editor says so and the condition never matches |

The manifest gains `BLUETOOTH` (≤30), `BLUETOOTH_CONNECT`, `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION`, each with a one-line rationale in the manifest comment and in What Ghostdeck knows. The privacy gate stays as it is.

### 5.5 Dimmed apps, boosts and smart rotation

- **Dimmed:** 40 % alpha plus a grayscale `ColorFilter` on home tiles, in the bar's apps view and in Smart Folders. They still launch normally.
- **Boost:** `DeckBoostScorer` multiplies an app row's score by 1.5 while its deck is active. Why this? reads "Boosted in Car deck". Ghostdeck's self row stays exempt, as in M3c.
- **Smart rotation** (on by default; switch: Settings → Home → Smart stacks): an unpinned stack shows its first relevant member, using `LocalRelevance`, the Void scorer that already decides which widgets surface. When nothing is relevant it shows the member the user last swiped to. A user swipe holds until relevance changes. Long-press → **Why this?** gives the reason line Void already produces.

### 5.6 Templates

Creating a deck offers **Blank (copy of the current deck)**, **Copy of …** or a template. A template sets the icon, accent, appearance and a rule with blanks to fill in. Its layout starts as a copy of the current deck.

| Template | Rule (blanks in *italics*) | Appearance |
|---|---|---|
| Personal | none (manual) | default |
| Work | weekdays 09:00–17:00 AND Wi-Fi = *your work SSID* (optional) | mono typeface |
| Car | Bluetooth = *your car* | Car context: XL icons, labels on, widgets limited to media and navigation |
| Night | every day 22:00–07:00 | dusk on, reduced motion |
| Gym | headphones AND *time window* (optional) | large icons |
| Gaming | none (manual) | full motion |
| Travel | none (manual) | default |

### 5.7 Adaptive appearance (M4c, parent §7.6)

`AppearanceAdapter.combine()` returns the final `Appearance` and the list of parts that shaped it. The deck sheet shows the parts, for example "Work profile + Large text (system) + Dusk". Each part has a switch except the system ones, which link to Android's settings.

| Input | Effect |
|---|---|
| Deck profile | Icon size S/M/L/XL, labels on/off, motion full/reduced/off, accent, typeface default/mono, dusk on/off |
| `fontScale` ≥ 1.3 | Labels forced on, targets +8 dp |
| Remove animations | Motion → fades; Phase shift → 150 ms crossfade |
| High-contrast text | High-contrast palette (pack roles at maximum surface opacity, 0.95) |
| TalkBack running | A one-time suggestion card: "Use a single page?" Never applied automatically |
| Power saver | Animations off, live tiles update every 5 min |
| Car context | XL icons, labels on, non-media/nav widgets hidden on that deck |
| Dusk (sunset → sunrise, on-device) | Surfaces −15 % brightness, accent shifted warmer, a 20 % wallpaper scrim |

The contrast rule (parent §2b.3) is checked **after** combining: no combination may drop text below 4.5:1. A unit test runs every bundled pack × dusk × high contrast.

### 5.8 Phase shift (parent §2b.4)

- **API 33+:** an AGSL `RuntimeShader` on the home root. It splits red and cyan by up to 12 dp, adds a slight skew (≤ 2°) and a short glitch band, and settles over 500 ms. It reuses the M3c texture shader plumbing in `Textures.kt`.
- **API 30–32:** the colour-filter layers from §4 A3.
- **Reduced motion:** a 150 ms crossfade.
- **Also:** it runs on theme pack change.
- **Budget:** no dropped frames on the tablet (`gfxinfo` check in the device pass).

## 6. Testing

- **JVM** (`:engine:decks`): the `resolve()` scenario table (§5.2), hysteresis, pins, history ring, sunset against NOAA reference values (3 zones × 2 dates), `AppearanceAdapter` combinations, the contrast sweep.
- **JVM** (`:engine:search`): deck verbs parse; `DeckBoostScorer` factor and reason.
- **Robolectric/Compose:** chip visibility, sheet reason and Next, pin flows, switcher, deck manager (create from template, clone, reorder, delete; Home is undeletable), rule editor (asks for a permission only when its condition is added), dimmed rendering, queued switch during edit mode, smart rotation and its Why this?, the TalkBack announcement text.
- **Config:** an old single-deck config loads unchanged, and the import/export round-trip keeps rules and appearance.
- **Device pass** (owner's tablet API 30, S25 API 36):
  - charging and headphones switch decks on resume
  - time window
  - Bluetooth with whatever device is at hand
  - Wi-Fi SSID on the S25 (runtime location prompt only when the rule is added)
  - Phase shift on both devices: colour-filter layers on the tablet, AGSL on the S25
  - dusk
  - reduced motion
- **Gate unchanged:** tool tests, `assembleDebug testDebugUnitTest lint assembleRelease`, privacy gates 5/5, no INTERNET.

## 7. Delivery: three PRs, merged in order (no stacking)

| PR | Contents | Done when |
|---|---|---|
| **M4a: Decks by hand** | Model fields; `:engine:decks` with `resolve()` (manual and pins only); deck-state file; history; chip, sheet, switcher, deck manager, templates (rules stored, not evaluated yet); `deck`/`pin`/`unpin`/`why`; dimmed and boosts; queued switch in edit mode; TalkBack announcement | You can make a Car deck from the template, switch to it from the chip, the pinch or `deck car`, and see why |
| **M4b: Decks switch themselves** | Signals (time, charging, headphones, Bluetooth, Wi-Fi), the rule editor and its permission prompts, hysteresis, Next, "Switch while open", smart stack rotation | Plugging in a charger or headphones switches decks on the next return home, and the sheet says why |
| **M4c: Adaptive look + Phase shift** | Appearance profiles, `AppearanceAdapter`, accessibility, power saver, Car context, dusk, the contrast sweep, per-deck wallpaper, Phase shift (AGSL + fallback) | Each deck looks its own, every adaptation is listed and can be switched off, and switching plays Phase shift |

Each PR updates the README, the Wiki page, the vault note and `AGENT_HANDOFF.md`, and adds screenshots without personal data.

## 8. Left to the builder

- Chip and sheet layout details within the Phantom Glass / Terminal Ghost styles
- Exact template icons (bundled vector glyphs) and accents
- Where in Settings the deck manager lives (a new "Decks" section is expected)
- The `deck-state.json` format, including how pins and history are stored

## 9. Risks and notes

- **Bluetooth state on start:** profile proxies report A2DP and HEADSET devices only. A connected device without those profiles (some cars use only HFP, which HEADSET covers; some watches use only GATT) may be missed until its next connect broadcast. The rule editor notes this.
- **SSID redaction:** if location is off, Android returns `<unknown ssid>`. The rule then never matches, and the deck sheet says "Wi-Fi rules need location on".
- **Config size:** seven decks at about 5 KB each are well within the existing config budget.
- **Change from the parent:** no AlarmManager or boot receiver (§4 A2). If the owner wants switching while Ghostdeck is hidden, which nothing in the parent asks for, that would need them, and it is out of M4.
