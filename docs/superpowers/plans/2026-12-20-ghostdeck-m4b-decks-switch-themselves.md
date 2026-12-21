# M4b: Decks Switch Themselves Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Decks switch by themselves on time, charging, headphones, Bluetooth and Wi-Fi. Each switch happens when you come back home, says why, and says what would end it. You write a deck's rules in a rule editor that asks for Bluetooth or location only when a rule needs them. Unpinned widget stacks show their most relevant member.

**Architecture:** `:engine:decks` gains `DeckSignals` (an immutable snapshot with the 30 s disconnect grace), `RuleEvaluator` (which decks match, and why) and `DeckNext` (what would end the current state). All three are pure JVM. `:app` gains `AndroidDeckSignals`, which listens only for the signals some rule needs, only while the process lives, and re-reads Wi-Fi and Bluetooth on resume. `HomeViewModel` feeds those signals to the M4a `DeckResolver`. It applies a switch on resume, and while home is visible only if "Switch while open" is on; otherwise it queues the switch and says so. Rules are edited in a new `DeckRulesSheet`. `StackRenderer` picks its shown member from Void relevance.

**Tech Stack:** Kotlin 2 / JVM 17, Jetpack Compose (BOM 2025.10.00), kotlinx-serialization, coroutines, JUnit4 + Robolectric 4.16.1. No new third-party dependencies.

**Spec:** `docs/superpowers/specs/2026-12-20-ghostdeck-m4-context-decks-design.md`: §2, §3 goals 2, 3 and 5, §4 A2, §5.2, §5.4, §5.5 (smart rotation), §6, §7 row M4b, §9. Parent: `docs/superpowers/specs/2026-11-07-ghostdeck-mvp-design.md` §7.2, §7.3, §7.4, §11a, §13.

## Global Constraints

- **No `android.permission.INTERNET`**; all privacy gates pass unchanged.
- M4b adds exactly these permissions:
  - `BLUETOOTH` with `maxSdkVersion="30"` (normal)
  - `BLUETOOTH_CONNECT` (runtime, API 31+)
  - `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION` (runtime, foreground only)
  - `ACCESS_WIFI_STATE` (normal; `WifiManager.getConnectionInfo` on API 30 needs it, plan call 5)

  Each gets a one-line rationale in a manifest comment, in `PRIVACY.md` and on What Ghostdeck knows → Decks.
- **Never** declared: `ACCESS_BACKGROUND_LOCATION`, `BLUETOOTH_SCAN`, `FOREGROUND_SERVICE*`, `RECEIVE_BOOT_COMPLETED`, `SCHEDULE_EXACT_ALARM`, `USE_EXACT_ALARM`, `WAKE_LOCK`. No `<receiver>` or `<service>` is added to the manifest. All listening uses runtime-registered callbacks that live only as long as the process (spec §4 A2).
- A permission is asked only when the condition that needs it is added in the rule editor (spec §3 anti-goals). Denial means the condition is not added; nothing else asks again.
- `:engine:decks` and `:engine:search` keep **no Android imports**.
- The config `schema` stays **1**; new `Prefs` fields are defaulted. Signals are **never persisted**: they live in memory only. Pins and history stay in `deck-state.json` (M4a).
- Resolution order is spec §5.2: a live pin, then the first deck **in priority order** with a matching rule, then Home. Within a deck, rules are ORed. Within a rule, conditions are ANDed.
- Hysteresis: a Bluetooth device or Wi-Fi SSID counts as connected for **30 s** (`HYSTERESIS_MS = 30_000`) after it disconnects. Connects count at once. Charging and headphones have no grace.
- A switch is applied on resume. While home is visible it is applied only if `Prefs.switchWhileOpen` (default **false**) is on. Otherwise it is queued, and the deck sheet says so. Edit mode always queues (M4a).
- A condition with a blank (`WifiSsid(null)`, `BluetoothDevice(null, _)`), or a rule with no conditions, **never matches**.
- Every switch says why: a reason, a Next line when knowable, a history entry and the TalkBack announcement (M4a).
- Settings sprawl: M4b adds two rows under Home: "Switch decks while open" (off) and "Smart stacks" (on). It also adds one What Ghostdeck knows page.
- Touch targets ≥ 48 dp; one merged TalkBack description per row; 200 % font scale holds.
- Robolectric UI tests disable animations with `RobolectricMotion.disableAnimations(ctx)`.
- Work on `feat/m4b-auto-decks`, cut from `main` after this plan's docs PR merges.
- Commits end with `Project contributor`, a blank line, then the Co-Authored-By line. Check that `git config user.email` is the noreply address before the first commit.
- Device checks:
  - Tablet: `adb -s 6169efb3`. It has a PIN, so ask the owner to unlock it. Install with `install -r` only; never uninstall.
  - S25: `adb -s RFGL93GWEPV install -r` only. Rewind stays its home app, and never drive Spotify.
  - Never use `gradlew installDebug` with more than one device attached, and never touch the Fire TV.
  - Never change a device's clock.
  - Afterwards, restore rotation, stay-awake, the animator scale and any permission granted for the pass.

**Plan-level calls (Claude's, within the spec):**
1. **"since HH:MM" is when Ghostdeck noticed.** A charger plugged in before the process started reads as "since" the process start. Android keeps no earlier timestamp we can read without new permissions.
2. **A time window whose start equals its end means the whole day** of its start days. "Never" would be a rule nobody means.
3. **Next for Home names the earliest window start in the next 24 h**, for example "Next: Night at 22:00". A window start is the only future event Ghostdeck can know.
4. **A queued switch while visible is shown, not hidden.** The deck sheet reads "Switches to Car when you next return home". This keeps "why" honest when "Switch while open" is off.
5. **Wi-Fi on API 30 uses `WifiManager.connectionInfo`,** which needs the normal `ACCESS_WIFI_STATE`. API 31+ uses a one-shot `NetworkCallback` with `FLAG_INCLUDE_LOCATION_INFO`. Both need fine location and location turned on; otherwise the SSID reads `<unknown ssid>`. SSIDs are compared without their surrounding quotes, case-sensitively.
6. **Time conditions are edited with 15-minute steppers and seven day toggles,** not a clock dial. The steppers are testable, large-target and font-scale safe.
7. **Smart-stack holds are not persisted.** A swipe holds until the set of relevant members changes or the process ends. The stored `shownIndex` stays the "last pick" fallback.
8. **The stack's Why this? reason reaches the item menu through `WidgetRegistry.stackReasons`,** a snapshot-state map the renderer writes. Threading it through `TileEnv` would touch every renderer.
9. **The M4a rules note ("Rules switch this deck automatically from the next update") is removed**, and the Next line replaces it.

## Review Focus

1. **Bluetooth flapping** (a car that drops and reconnects within seconds). Expect no switch, no history entry, and a "until next change" pin that survives. Pinned in Task 4 (`bluetoothFlapDoesNotSwitchOrEndPin`).
2. **A permission revoked in Android's settings after a rule was added.** Expect no crash. The condition never matches, and the deck sheet says "Bluetooth rules need the Nearby devices permission" or "Wi-Fi rules need location". Pinned in Task 3 (`securityExceptionMarksBluetoothUnreadable`) and Task 4 (`unreadableSignalsShowANote`).
3. **Time zone change or travel while a time-window deck is active.** Expect the window evaluated in the zone current at resume. Pinned in Task 1 (`windowFollowsTheZoneAtEvaluation`).
4. **A rule's Bluetooth device later unpaired.** Expect the condition never to match, and the editor to mark it "(not paired anymore)". Pinned in Task 5 (`unpairedDeviceIsFlagged`).
5. **The process starting while already in the car or on the charger** (no connect broadcast arrives). Expect the current state to be read at start. Pinned in Task 3 (`startReadsCurrentStateWithoutBroadcasts`).

---

### Task 1: `:engine:decks`: signals, hysteresis, rule evaluation

**Files:**
- Create: `engine/decks/src/main/kotlin/net/cybercoretech/ghostdeck/decks/DeckSignals.kt`, `RuleEvaluator.kt`
- Test: `engine/decks/src/test/kotlin/net/cybercoretech/ghostdeck/decks/DeckSignalsTest.kt`, `RuleEvaluatorTest.kt`

**Interfaces:**
- Consumes: `Deck`, `DeckRule`, `Condition`, `TimeWindow`, `WifiSsid`, `BluetoothDevice`, `Charging`, `Headphones` (M4a, `:core:model`).
- Produces:
  ```kotlin
  const val HYSTERESIS_MS = 30_000L
  data class Link(val name: String, val sinceMillis: Long, val lostAtMillis: Long? = null)
  enum class Readable { OK, NO_PERMISSION, LOCATION_OFF }
  data class DeckSignals(
      val charging: Boolean = false, val chargingSince: Long = 0,
      val headphones: Boolean = false, val headphonesSince: Long = 0,
      val bluetooth: Map<String, Link> = emptyMap(),   // key: device address
      val wifi: Map<String, Link> = emptyMap(),        // key: SSID without quotes
      val bluetoothReadable: Readable = Readable.OK,
      val wifiReadable: Readable = Readable.OK,
  )
  fun DeckSignals.withCharging(on: Boolean, now: Long): DeckSignals
  fun DeckSignals.withHeadphones(on: Boolean, now: Long): DeckSignals
  fun DeckSignals.withBluetooth(address: String, name: String, connected: Boolean, now: Long): DeckSignals
  fun DeckSignals.withWifi(ssid: String?, now: Long): DeckSignals   // null: not on Wi-Fi
  fun DeckSignals.connectedBluetooth(address: String, now: Long): Link?   // honours the grace
  fun DeckSignals.connectedWifi(ssid: String, now: Long): Link?
  enum class SignalKind { CHARGING, HEADPHONES, BLUETOOTH, WIFI }
  fun neededSignals(decks: List<Deck>): Set<SignalKind>
  object RuleEvaluator {
      fun holds(c: Condition, s: DeckSignals, nowMillis: Long, zone: ZoneId): Boolean
      fun matching(decks: List<Deck>, s: DeckSignals, nowMillis: Long, zone: ZoneId): Map<String, String>
  }
  ```

- [ ] **Step 1: Write the failing tests.**

  `DeckSignalsTest`:
  - `connectCountsAtOnce`: `withBluetooth("AA", "Mazda BT", true, 1000).connectedBluetooth("AA", 1000)?.sinceMillis == 1000`.
  - `disconnectHoldsFor30s`: connect at 0, disconnect at 10_000. Then `connectedBluetooth` at 39_000 (29 s after) is non-null, and at 41_000 (31 s after) is null.
  - `reconnectWithinGraceKeepsTheOriginalSince`: connect at 0, disconnect at 10_000, connect at 20_000. `sinceMillis == 0` and `lostAtMillis == null`.
  - `repeatedStateKeepsSince`: `withCharging(true, 0).withCharging(true, 5000).chargingSince == 0`.
  - `wifiChangeLosesThePreviousSsid`: `withWifi("Home", 0).withWifi("Office", 1000)`. At 2000 both are connected (Home is in grace); at 32_000 only Office is.
  - `neededSignalsSkipsTimeAndBlanks`: decks with a `TimeWindow`, a `BluetoothDevice(null, null)` and a `Charging` need exactly `{CHARGING}`.

  `RuleEvaluatorTest`, a scenario table (spec §5.2 rows 2, 4 and 5) with `zone = ZoneId.of("Europe/London")` and Monday 2026-12-21:
  - `windowInsideMatches`: 09:00–17:00 on weekdays at 10:00 Monday → true. At 17:00 → false (the end is exclusive).
  - `windowAcrossMidnightUsesTheStartDay`: 22:00–07:00 with `days = {1}` (Monday). Tuesday 02:00 → true. Monday 02:00 → false.
  - `startEqualsEndIsTheWholeDay`: 00:00–00:00 with `{1}`. Monday 13:00 → true; Tuesday 13:00 → false.
  - `windowFollowsTheZoneAtEvaluation`: the same instant, 2026-12-21T09:30Z, under the 09:00–17:00 weekday rule. `Europe/London` → true; `America/Los_Angeles` (01:30) → false.
  - `blankConditionsNeverMatch`: `WifiSsid(null)` and `BluetoothDevice(null, null)` → false, even with the signals connected.
  - `emptyRuleNeverMatches`: `DeckRule(emptyList())` → the deck is absent from `matching`.
  - `allConditionsMustHold`: a Work rule of window + `WifiSsid("Office")` inside the window but on `Home` Wi-Fi → absent.
  - `firstMatchingRuleGivesTheReason`: Car with `[BluetoothDevice("AA","Mazda BT")]`, connected since 08:12 → `matching["car"] == "Connected to Mazda BT (since 08:12)"`.
  - `reasonWords`: these reasons, exactly:
    - charging since 07:05 → `"Charging (since 07:05)"`
    - headphones → `"Headphones connected (since 07:05)"`
    - Wi-Fi Office → `"On Wi-Fi Office (since 07:05)"`
    - weekdays window → `"Weekdays 09:00–17:00"`
    - every-day window → `"Every day 22:00–07:00"`
    - Mon and Wed window → `"Mon, Wed 09:00–10:00"`
    - a two-condition rule → `"Weekdays 09:00–17:00 and on Wi-Fi Office (since 08:58)"` (only the first word capitalised)
  - `homeNeverMatches`: Home with rules smuggled in (a hand-edited config) is absent from `matching`.
- [ ] **Step 2: Run** `./gradlew :engine:decks:test`. Expected: FAIL, unresolved `DeckSignals` / `RuleEvaluator`.
- [ ] **Step 3: Implement** both files. Day numbers are `DayOfWeek.value` (1 = Monday). A window matches when the start instant of the current occurrence, on a day in `days`, is ≤ now < its end. Check both today's start and yesterday's start, which covers windows that cross midnight. Format with `HH:mm` and an en dash. `matching` skips `HOME_DECK_ID`.
- [ ] **Step 4: Run** `./gradlew :engine:decks:test`. Expected: PASS, with the 15 M4a tests still green.
- [ ] **Step 5: Commit** `feat(decks): signals with a 30 s grace, and rule evaluation`.

### Task 2: `:engine:decks`: Next

**Files:**
- Create: `engine/decks/src/main/kotlin/net/cybercoretech/ghostdeck/decks/DeckNext.kt`
- Test: `engine/decks/src/test/kotlin/net/cybercoretech/ghostdeck/decks/DeckNextTest.kt`

**Interfaces:**
- Consumes: Task 1 types; `Resolution`, `DeckPin`, `PinAt`, `PinNextChange`, `PinForever` (M4a).
- Produces: `object DeckNext { fun next(r: Resolution, decks: List<Deck>, pin: DeckPin?, s: DeckSignals, nowMillis: Long, zone: ZoneId): String? }`

- [ ] **Step 1: Write the failing tests** (`DeckNextTest`, Monday 2026-12-21, London). Each test checks one result:
  - pinned `PinAt(18:00)` → `"Pin ends at 18:00"`
  - `PinNextChange` → `"Until a rule starts or stops matching"`
  - `PinForever` → `"Until you unpin"`
  - Car active by Bluetooth → `"Ends when Mazda BT disconnects"`
  - Work active by window + Wi-Fi at 10:00 → `"Ends at 17:00 or when you leave Office"`
  - charging rule → `"Ends when you unplug"`
  - headphones rule → `"Ends when headphones disconnect"`
  - Home at 20:00, with Night's 22:00–07:00 every-day window → `"Next: Night at 22:00"`
  - Home with no time windows → `null`
  - Home at 23:00 Monday, when Night's window starts 22:00 on weekdays only (already passed today) → `"Next: Night at 22:00"` (Tuesday's start, within 24 h)
- [ ] **Step 2: Run** `./gradlew :engine:decks:test --tests '*DeckNextTest'`. Expected: FAIL, unresolved `DeckNext`.
- [ ] **Step 3: Implement** `DeckNext.next`. For a deck active by rule:
  - Take the first rule of that deck that holds now.
  - Describe each of its conditions in rule order, joined with `" or "`.
  - Prefix the result with `"Ends "`.
- [ ] **Step 4: Run** `./gradlew :engine:decks:test`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(decks): say what ends the current deck`.

### Task 3: `AndroidDeckSignals`

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/decks/AndroidDeckSignals.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/decks/AndroidDeckSignalsTest.kt`

**Interfaces:**
- Consumes: Task 1 `DeckSignals`, the `with*` updaters, `SignalKind`, `Readable`; `SignalInputs.charging` and `.headphones` (`void/Signals.kt`).
- Produces:
  ```kotlin
  class AndroidDeckSignals(
      context: Context, inputs: SignalInputs, scope: CoroutineScope,
      clock: () -> Long = System::currentTimeMillis,
      ssidReader: () -> SsidRead = AndroidSsidReader(context),   // tests inject
      bluetoothStart: () -> List<Pair<String, String>>? = { /* A2DP + HEADSET profile proxies */ },  // null: no permission
  ) : DeckSignalSource
  /** What the ViewModel sees; tests fake it. */
  interface DeckSignalSource {
      val state: StateFlow<DeckSignals>
      fun watch(needs: Set<SignalKind>)   // starts what's newly needed, stops what isn't
      fun refreshOnResume()               // re-reads the SSID and the profile proxies
  }
  data class SsidRead(val ssid: String?, val readable: Readable)
  ```

- [ ] **Step 1: Write the failing Robolectric tests:**
  - `startReadsCurrentStateWithoutBroadcasts`: with charging already `true` from a fake `SignalInputs` and `bluetoothStart = { listOf("AA" to "Mazda BT") }`, `watch({CHARGING, BLUETOOTH})` makes `state.value.charging` true and connects `AA`, with no broadcast sent.
  - `aclBroadcastsUpdateBluetooth`: after `watch({BLUETOOTH})`, sending `BluetoothDevice.ACTION_ACL_DISCONNECTED` for `AA` sets `lostAtMillis`, and `ACTION_ACL_CONNECTED` clears it. Build the device with `ShadowBluetoothDevice`, or read the address through an extracted `addressOf(intent)` seam.
  - `securityExceptionMarksBluetoothUnreadable`: `bluetoothStart = { null }` → `bluetoothReadable == NO_PERMISSION`, with no crash and no receiver registered.
  - `refreshReadsTheSsid`: `ssidReader` returns `SsidRead("Office", OK)`, then `SsidRead(null, LOCATION_OFF)` after `refreshOnResume()`. `wifi` holds Office in grace, and `wifiReadable == LOCATION_OFF`.
  - `unwatchedSignalsAreNotCollected`: `watch(emptySet())` → the fake `SignalInputs` has zero active collectors, and no ACL receiver is registered (`ShadowApplication.registeredReceivers`).
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*AndroidDeckSignalsTest'`. Expected: FAIL, unresolved `AndroidDeckSignals`.
- [ ] **Step 3: Implement.**
  - Charging and headphones collect the existing flows in `scope`.
  - Bluetooth registers `ACTION_ACL_CONNECTED` and `ACTION_ACL_DISCONNECTED` with `ContextCompat.registerReceiver(..., RECEIVER_NOT_EXPORTED)`. These are system broadcasts and still arrive.
  - `AndroidSsidReader`:
    - API 31+: register a `NetworkCallback(FLAG_INCLUDE_LOCATION_INFO)` for `TRANSPORT_WIFI`, take the first `onCapabilitiesChanged`, then unregister.
    - API 30: use `WifiManager.connectionInfo`.
    - Strip the quotes. `<unknown ssid>` means `LOCATION_OFF` when `LocationManager.isLocationEnabled` is false, and `NO_PERMISSION` otherwise.
  - Every platform call that can throw `SecurityException` is caught and mapped to `NO_PERMISSION`.
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Commit** `feat(decks): read charging, headphones, Bluetooth and Wi-Fi for deck rules`.

### Task 4: `HomeViewModel`: automatic switching, Next, the queue, the sheet

**Files:**
- Modify:
  - `app/.../home/HomeViewModel.kt` (`matching()`, `resolveDeck()`, `onResume()`, new functions)
  - `HomeUiState` (same package)
  - `home/DeckSheet.kt`
  - `core/model/.../Config.kt` (`Prefs`)
  - `settings/SettingsScreen.kt`
- Test:
  - `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/AutoDeckTest.kt` (new)
  - `DeckChipTest.kt`: replace the two `deck-rules-note` assertions
  - `SettingsScreenTest.kt`

**Interfaces:**
- Consumes: Tasks 1–2; `DeckSignalSource` (Task 3), faked in tests.
- Produces:
  ```kotlin
  // HomeViewModel gains the param  deckSignals: DeckSignalSource? = null, and:
  fun onPause()
  fun onMinuteTick()
  fun setRules(deckId: String, rules: List<DeckRule>)   // ignored for HOME_DECK_ID
  fun clearDeckHistory()
  // HomeUiState gains:
  val deckNext: String? = null, val deckQueued: String? = null, val deckNotes: List<String> = emptyList()
  // Prefs gains:
  val switchWhileOpen: Boolean = false, val smartStacks: Boolean = true
  ```

- [ ] **Step 1: Write the failing tests** (`AutoDeckTest`, with a fake `DeckSignalSource` backed by a `MutableStateFlow` and a settable clock). Each test checks one behaviour:
  - `chargingSwitchesOnResume`: a Charging deck; charging goes true while paused. `onResume()` switches, with reason `"Charging (since HH:mm)"` and a history entry.
  - `whileVisibleTheSwitchIsQueuedAndShown`: visible, `switchWhileOpen = false`, charging goes true. The active deck is unchanged. `deckQueued == "Switches to Charge when you next return home"`. After `onPause()` and `onResume()` it switches and `deckQueued == null`.
  - `switchWhileOpenAppliesAtOnce`: with the pref on, a signal change while visible switches at once.
  - `minuteTickEntersAWindow`: a 10:00 window; the clock moves to 10:00; `onMinuteTick()` while visible with the pref on switches.
  - `bluetoothFlapDoesNotSwitchOrEndPin`:
    - Car is active by Bluetooth, and Home is pinned "until next change".
    - The car disconnects, and reconnects 10 s later.
    - Then `onResume()`: still Home, the pin is kept, and no new history entry.
  - `disconnectSwitchesAfterTheGrace`: Car is active; the device is lost. `onResume()` at +29 s keeps Car; at +31 s it switches to Home.
  - `nextChangePinEndsWhenMatchingChanges`: pin Home until next change; charging starts; `onResume()` → the pin is dropped and the Charge deck is active.
  - `priorityOrderWins`: two decks match; the first in `decks` order wins. After `moveDeck`, the other wins on the next resume.
  - `deckNextIsPublished`: Car by Bluetooth → `deckNext == "Ends when Mazda BT disconnects"`.
  - `unreadableSignalsShowANote`: a deck with a Bluetooth rule and `bluetoothReadable = NO_PERMISSION` → `deckNotes` contains `"Bluetooth rules need the Nearby devices permission"`. A deck with a Wi-Fi rule and `LOCATION_OFF` → `"Wi-Fi rules need location on"`. `NO_PERMISSION` for Wi-Fi → `"Wi-Fi rules need location permission"`.
  - `watchFollowsTheRules`: `setRules("car", [Bluetooth("AA","Mazda BT")])` → the fake's last `watch` argument is `{BLUETOOTH}`.
  - `homeTakesNoRules`: `setRules("home", …)` leaves Home's rules empty.
  - `clearDeckHistoryEmptiesIt`.
  - `editModeStillQueues`: the M4a `switchDuringEditIsQueued` holds with a real signal change.

  `DeckChipTest`: the rules-note assertions become `deckNextShowsInTheSheet` (tag `deck-next`), `deckQueuedShowsInTheSheet` (tag `deck-queued`) and `deckNotesShowInTheSheet` (tags `deck-note-0`, …). `SettingsScreenTest`: `switchWhileOpenRowToggles` (tag `setting-switch-while-open`, label "Switch decks while open").
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*AutoDeckTest' --tests '*DeckChipTest' --tests '*SettingsScreenTest'`. Expected: FAIL (compile errors on the new members).
- [ ] **Step 3: Implement.**
  - `visible` is set by `onResume` and cleared by `onPause`.
  - `onResume` calls `deckSignals?.refreshOnResume()` before `resolveDeck(apply = true)`.
  - Signal changes (collected in `init`) and `onMinuteTick` call `resolveDeck(apply = visible && prefs.switchWhileOpen)`. When not applying and the deck differs, set `deckQueued` and `switchQueued`.
  - Every `publish` re-calls `watch(neededSignals(decks))`.
  - `matching()` = `RuleEvaluator.matching(...)`.
  - Remove the M4a rules note; `DeckSheet` renders `deckNext`, `deckQueued` and `deckNotes` under the reason.
- [ ] **Step 4: Run** the Step 2 command, then `./gradlew :app:testDebugUnitTest --tests '*DeckSwitchingTest' --tests '*DeckSwitcherTest'`. Expected: all PASS.
- [ ] **Step 5: Commit** `feat(home): decks switch themselves on resume and say what ends them`.

### Task 5: Rule editor

**Files:**
- Create: `app/.../home/DeckRulesSheet.kt`, `app/.../decks/RulePlatform.kt`
- Modify: `home/DeckChip.kt` (`DeckCallbacks`), `home/DeckSheet.kt`, `home/DeckEditorSheet.kt`, `home/HomeScreen.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/DeckRulesTest.kt`

**Interfaces:**
- Consumes: `setRules` (Task 4); `DeckRule` and `Condition` (M4a).
- Produces:
  ```kotlin
  data class BondedDevice(val address: String, val name: String)
  interface RulePlatform {
      fun bluetoothAllowed(): Boolean
      fun requestBluetooth(onResult: (Boolean) -> Unit)
      fun bondedDevices(): List<BondedDevice>        // empty without permission
      fun locationAllowed(): Boolean
      fun locationOn(): Boolean
      fun requestLocation(onResult: (Boolean) -> Unit)
      fun currentSsid(): String?
  }
  object NoRulePlatform : RulePlatform   // all false/empty; the default for previews and old tests
  // DeckCallbacks gains: val onSetRules: (String, List<DeckRule>) -> Unit = { _, _ -> }, val rules: RulePlatform = NoRulePlatform
  // DeckSummary gains: val rules: List<DeckRule> = emptyList()
  ```

- [ ] **Step 1: Write the failing tests** (`DeckRulesTest`, with a fake `RulePlatform` that records requests). Each test checks one behaviour:
  - `editRulesOpensFromTheSheetAndEditor`: tags `deck-edit-rules` and `deck-editor-rules` exist for Car and are absent for Home.
  - `addChargingNeedsNoPermission`: `rule-0-add` → `cond-charging` → the row `rule-0-cond-0` reads "Charging"; no request is recorded.
  - `bluetoothAsksOnlyWhenAdded`:
    - Opening the editor records no request.
    - `cond-bluetooth` with `bluetoothAllowed = false` records one `requestBluetooth`.
    - Granting it shows `bt-device-AA`; tapping that adds `BluetoothDevice("AA","Mazda BT")`.
  - `deniedBluetoothAddsNothing`: denying it → no condition, and `rules-permission-denied` is shown.
  - `wifiUsesTheCurrentNetwork`: `cond-wifi` → location request → granted → `wifi-current` fills `wifi-ssid` with "Office".
  - `wifiLocationOffIsExplained`: with `locationOn = false`, `wifi-location-off` reads "Turn on location to read the Wi-Fi name".
  - `timeSteppersMoveBy15Minutes`: `time-start-plus` changes 09:00 to 09:15. `day-6` toggles Saturday.
  - `templateBlanksAreMarked`: a Car deck from its template shows `rule-blank` "Pick your car".
  - `unpairedDeviceIsFlagged`: a rule naming `"BB"`, with `bondedDevices()` not containing it, reads "Old Car (not paired anymore)".
  - `anotherRuleIsOred`: `rule-add` adds a second card; the caption between the cards reads "or".
  - `saveSendsRules`: `rules-save` → `onSetRules("car", rules)` with exactly the edited list.
  - `rowsAre48dpAt200Percent`: every `rule-*` and `cond-*` row is ≥ 48 dp at font scale 2.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*DeckRulesTest'`. Expected: FAIL (unresolved).
- [ ] **Step 3: Implement** `DeckRulesSheet(deck, platform, onSave, onDismiss)` on `DeckSheetFrame` / `DeckSheetRow` (M4a style).
  - Each rule is a card of condition rows with remove buttons (`rule-i-cond-j-remove`), plus `rule-i-add` and `rule-i-delete`.
  - The condition picker lists Time, Charging, Headphones, Bluetooth device, Wi-Fi network.
  - The Bluetooth section notes: "Some devices are seen only after they reconnect" (spec §9).
  - `HomeScreen` holds a `rulesFor: String?` state and adds it to `overlayOpen`, so a long press in the editor never starts edit mode (the M4a fix).
- [ ] **Step 4: Run** the same command plus `--tests '*DeckSwitcherTest' --tests '*DeckChipTest'`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(home): a rule editor that asks for Bluetooth or location only when a rule needs it`.

### Task 6: Smart stack rotation

**Files:**
- Create: `app/.../widgets/StackPick.kt`
- Modify:
  - `widgets/StackRenderer.kt`
  - `widgets/WidgetRegistry.kt` (`stackReasons`)
  - `widgets/WidgetWiring.kt` (pass `smart`)
  - `home/edit/ItemMenu.kt` (the Why this? row for stacks)
  - `settings/SettingsScreen.kt` (Smart stacks row)
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/widgets/StackPickTest.kt`, `StackRendererTest.kt` (add), `SettingsScreenTest.kt` (add)

**Interfaces:**
- Consumes: `RelevanceSource`, `Relevance` (M2); `Prefs.smartStacks` (Task 4).
- Produces:
  ```kotlin
  data class StackHold(val index: Int, val relevantAt: Set<Int>)
  fun pickStackMember(relevant: List<Boolean>, stored: Int, hold: StackHold?, smart: Boolean, pinned: Boolean): Int
  fun stackReason(relevance: List<Relevance>, shown: Int, hold: StackHold?, smart: Boolean, pinned: Boolean): String
  // WidgetRegistry gains: val stackReasons: SnapshotStateMap<String, String>
  // StackRenderer gains the constructor param: smart: () -> Boolean
  ```

- [ ] **Step 1: Write the failing tests.**

  `StackPickTest`:
  - `firstRelevantWins`: `[false, true, true]`, stored 0 → 1.
  - `nothingRelevantShowsTheLastPick`: all false, stored 2 → 2.
  - `aSwipeHoldsUntilRelevanceChanges`: hold `(2, {1})` with relevant `{1}` → 2; with relevant `{0, 1}` → 0.
  - `pinnedNeverRotates`: pinned, stored 2 → 2.
  - `smartOffNeverRotates`: smart off, stored 2 → 2.
  - `reasons`: these, exactly:
    - relevant → the member's Void reason, e.g. `"surfaced because headphones are connected"`
    - held → `"Shown because you swiped to it"`
    - none relevant → `"Nothing is relevant right now, so it shows your last pick"`
    - pinned → `"Pinned: this stack doesn't rotate"`
    - smart off → `"Smart stacks are off"`

  `StackRendererTest`:
  - `relevantMemberIsShown`: a fake relevance marks member 1 → `shownMember:<id1>` exists.
  - `stackWhyThisShowsTheReason`: the long-press menu's `menu-stack-why` reveals `menu-stack-reason` with the reason.

  `SettingsScreenTest`: `smartStacksRowToggles` (tag `setting-smart-stacks`).
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*StackPickTest' --tests '*StackRendererTest' --tests '*SettingsScreenTest'`. Expected: FAIL.
- [ ] **Step 3: Implement.**
  - The renderer combines its members' relevance flows. Pinned stacks and smart-off stacks don't collect them.
  - A swipe sets `hold`, calls `onShownIndex` as before, and writes `registry.stackReasons[stack.id]`.
  - Collection stops when the page is hidden. This is the existing `pageVisible` rule (spec 9.0.2), so it adds no idle work.
- [ ] **Step 4: Run** the same command, then `./gradlew :app:testDebugUnitTest --tests '*Stack*' --tests '*Void*'`. Expected: PASS.
- [ ] **Step 5: Commit** `feat(widgets): stacks show their most relevant member, and say why`.

### Task 7: Wiring, manifest, privacy

**Files:**
- Modify:
  - `app/src/main/AndroidManifest.xml`
  - `GhostdeckApp.kt` (`val deckSignals = AndroidDeckSignals(app, AndroidSignalInputs(app), appScope)`)
  - `MainActivity.kt`:
    - VM param; `onPause` → `viewModel.onPause()`
    - a minute ticker under `repeatOnLifecycle(RESUMED)` that calls `onMinuteTick()` at each minute boundary
    - the `RulePlatform` impl using `registerForActivityResult(RequestMultiplePermissions)` for Bluetooth and location
    - `DeckCallbacks.onSetRules`
  - `PRIVACY.md`: Bluetooth and Location (Wi-Fi rules) rows
  - `settings/SettingsScreen.kt`: a nav row to the new page
- Create: `settings/DecksKnowsPage.kt`
- Test: `ManifestPrivacyTest.kt` (add), `DecksKnowsPageTest.kt` (new)

**Interfaces:**
- Consumes: everything above. `AndroidRulePlatform(activity, requestBluetooth, requestLocation)` lives in `decks/RulePlatform.kt`.
- Produces: no new API.

- [ ] **Step 1: Write the failing tests.**

  `ManifestPrivacyTest`:
  - `deckRulePermissionsAreDeclared`: `BLUETOOTH_CONNECT`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` and `ACCESS_WIFI_STATE` are requested.
  - `noBackgroundWork`: none of `ACCESS_BACKGROUND_LOCATION`, `BLUETOOTH_SCAN`, `FOREGROUND_SERVICE`, `RECEIVE_BOOT_COMPLETED`, `SCHEDULE_EXACT_ALARM`, `USE_EXACT_ALARM`, `WAKE_LOCK` is requested.
  - `legacyBluetoothIsCappedAt30`: parse `src/main/AndroidManifest.xml` and assert that the `BLUETOOTH` entry has `android:maxSdkVersion="30"`.

  `DecksKnowsPageTest` (each test checks one thing):
  - The page reads "Bluetooth: used only for Bluetooth rules" and "Location: used only to read the Wi-Fi name for Wi-Fi rules, only while Ghostdeck is open".
  - The page shows the history count.
  - `knows-decks-clear` calls `clearDeckHistory`.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*ManifestPrivacyTest' --tests '*DecksKnowsPageTest'`. Expected: FAIL.
- [ ] **Step 3: Implement.**
  - Each new manifest permission gets a one-line comment saying why.
  - The two `PRIVACY.md` rows follow the Contacts row's wording style: what, when it's asked, what it can't do.
- [ ] **Step 4: Run** the Step 2 command, then `bash tools/tests/test-charter-sync.sh && bash tools/tests/test-docs.sh`. Expected: PASS, exit 0.
- [ ] **Step 5: Commit** `feat: wire deck signals and the rule editor, and declare their permissions`.

### Task 8: Gate, device pass, docs

**Files:**
- Modify:
  - `README.md`: status "M4b (decks switch themselves) is in review", a "Most recent additions" block (the M4a block becomes "Earlier"), test totals, and a permissions note
  - `docs/screenshots/deck-rules.png` and `deck-next.png` (no personal data; crop like M4a)
  - `AGENT_HANDOFF.md` (local), `~/Wiki/src/tools/ghostdeck.md`, `~/Vaults/blackbox-notes/Projects/Ghostdeck.md`

- [ ] **Step 1: Gate:**
  - `for t in tools/tests/test-*.sh; do bash $t; done`
  - `./gradlew assembleDebug testDebugUnitTest lint assembleRelease`
  - the five `tools/privacy-gate.sh` runs
  - aapt2 INTERNET count is 0 in both APKs
  - `aapt2 dump permissions` lists exactly the M4b additions

  Expected: every exit code 0, 0 test failures, lint 0 errors.
- [ ] **Step 2: Device pass, tablet (API 30).** Ask the owner to unlock it.
  - Make a Charge deck (rule: Charging). Plug in and return home: it switches, and the sheet reads "Charging (since …)" with "Ends when you unplug". Unplug and return home: back to Home.
  - Headphones the same way, with whatever headphones are at hand.
  - Time: a window starting 2 minutes from now. Wait, then return home: it switches; the sheet shows the end time. Never change the clock.
  - Bluetooth: a rule with a paired device at hand. Connect, return home, switch. Disconnect: still on the deck at +20 s, then Home after 30 s.
  - With "Switch while open" off, plug in while home is visible: the sheet shows "Switches to Charge when you next return home".
  - Smart stack: a stack of a media widget and a clock; with headphones connected, the media member shows, and Why this? says so.
  - Restore the tablet settings, and revoke `BLUETOOTH` grants if any were made.
- [ ] **Step 3: Device pass, S25 (API 36),** for the Wi-Fi rule:
  - Location is requested only when the Wi-Fi condition is added.
  - "Use current network" fills the SSID.
  - With location off, the sheet note shows.
  - `BLUETOOTH_CONNECT` is requested only when a Bluetooth condition is added.

  Afterwards, revoke both permissions with `pm revoke` and leave Rewind as home.
- [ ] **Step 4: Screenshots and docs** as listed. Check `tools/tests/test-docs.sh`.
- [ ] **Step 5: Commit** `docs: M4b decks switch themselves in the README, with screenshots`. Push `feat/m4b-auto-decks` and open the PR with a What / Why / How verified body. Do not merge.
