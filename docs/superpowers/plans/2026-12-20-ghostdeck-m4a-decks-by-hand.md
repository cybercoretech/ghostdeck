# M4a: Decks by Hand Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ghostdeck gets more than one deck. You make a deck from a template or a copy, switch to it from the chip, a pinch or `deck car`, pin it for a while, and see why it's active. Each deck has its own home, hidden and dimmed apps, and search boosts. Rules are stored but not evaluated yet (M4b).

**Architecture:** `:core:model` gains the deck fields, rule types (stored only), pin and history types, deck actions and config ops. A new pure-JVM `:engine:decks` module holds `DeckResolver` (pins and the fallback in M4a; M4b feeds it matching rules), the history ring and the templates. `:core:data` gains `DeckStateStore` (`deck-state.json`, app-private, never exported). `:engine:search` parses `deck` / `pin` / `unpin` / `why` and adds `DeckBoostScorer`. `:app` gains the chip, deck sheet, switcher, deck editor, pinch, dimmed rendering and the menu rows.

**Tech Stack:** Kotlin 2 / JVM 17, Jetpack Compose (BOM 2025.10.00), kotlinx-serialization, coroutines, JUnit4 + Robolectric 4.16.1. No new third-party dependencies.

**Spec:** `docs/superpowers/specs/2026-12-20-ghostdeck-m4-context-decks-design.md` §2, §5.1–§5.3, §5.5 (dimmed, boost), §5.6, §7 row M4a. Parent: `docs/superpowers/specs/2026-11-07-ghostdeck-mvp-design.md` §7.1, §7.3, §7.4, §13.

## Global Constraints

- **No `android.permission.INTERNET`**; all privacy gates pass unchanged. M4a adds **no permission** (Bluetooth and location are M4b).
- `:engine:decks` and `:engine:search` keep **no Android imports**.
- The config `schema` stays **1**. Every new field is additive with a default, and a config written by today's `main` loads unchanged (migration test).
- Pins and history live in `deck-state.json` in app-private files. They never go in the config, the export or logs. Decks, their rules, dimmed and boost sets **are** in the config (user choices).
- "Home" (`id = "home"`) is always last in priority, has no rules, and can't be deleted (spec §5.2).
- A manual switch is a pin "until next change" (spec §2).
- No switch is applied while edit mode is on: it is queued and applied when edit mode ends (parent §7.3).
- Every switch says why: a reason line in the sheet, a history entry, and a TalkBack live-region announcement (parent §13 "deck switches announced").
- Dimmed = 40 % alpha plus grayscale. Dimmed apps still launch. Boost = ×1.5 on app rows, with the reason "Boosted in <deck> deck". Ghostdeck's own row stays exempt from scorers (M3c).
- Settings sprawl: M4a adds **one** settings row, Home → "Deck chip" (on by default). Deck management lives in the switcher, not in Settings.
- Touch targets ≥ 48 dp; one merged TalkBack description per row or chip; 200 % font scale holds.
- Robolectric UI tests disable animations with `RobolectricMotion.disableAnimations(ctx)`.
- Work on `feat/m4a-decks`, cut from `main` after the docs PR (spec + this plan) merges. Commits end with `Project contributor`, then a blank line, then the Co-Authored-By line. Check that `git config user.email` is the noreply address before the first commit.
- Device checks:
  - Tablet: `adb -s 6169efb3`. It has a PIN, so ask the owner to unlock it. Install with `install -r` only, and never uninstall without asking.
  - S25: `adb -s RFGL93GWEPV install -r` only. Rewind stays its home app, and never drive Spotify.
  - Never run `gradlew installDebug` while more than one device is attached.
  - Afterwards, restore rotation, stay-awake and the animator scale.

**Plan-level calls (Claude's, within the spec):**
1. **Deck icons are emoji** (`🏠 💼 🚗 🌙 🏋️ 🎮 ✈️ 👤` plus 8 more to pick from). This needs no assets and no icon font, and matches the parent's "Car 🚗". The legacy value `"home"` reads as 🏠.
2. **The chip row sits above the pager on every page**, not only page 1. A row on one page only would give page 1 a different grid height than the others. The row is 40 dp high and is absent when the chip is hidden or only one deck exists.
3. **The switcher is the deck manager.** Tap a deck to switch. Long-press it to edit (name, icon, accent, Move up/down, Delete). **New deck** opens the template picker. There is no Settings section for decks.
4. **`pin <deck>` with no duration lists three rows:** "for 1 h", "until next change" and "until you unpin". `pin <deck> 30m|2h|until 18:00|forever` gives one row. A time already past today means tomorrow.
5. **Cloned decks share widget ids** with their source. A widget shows the same live content in both decks. A widget id is released only when no deck uses it; `allAppWidgetIds` already spans every deck. Review Focus 2 pins this.
6. **Catalog changes reconcile every deck, not just the active one**, so an uninstalled app doesn't linger on an inactive deck's home.
7. **Templates store their rules with blanks.** In M4a nothing evaluates rules, and the deck sheet says "Rules switch this deck automatically from the next update" when a deck has rules.

## Review Focus

1. **A pin whose deck was deleted, or a config whose `activeDeckId` names a missing deck.** Expect Home, with the reason "Pinned deck was deleted" or a fallback, and no crash. Pinned in Task 2 (`pinToDeletedDeckFallsBackToHome`) and Task 5 (`deletingThePinnedDeckSwitchesHome`).
2. **Deleting a cloned deck whose widgets the source still shows.** Expect the source's widgets to stay bound, because their ids are not released. Pinned in Task 5 (`deletingACloneKeepsSharedWidgets`).
3. **Switching while edit mode is on**, from a pin expiring on resume or from `deck car` typed during edit. Expect the switch to be queued and applied when Done is tapped, never mid-drag. Pinned in Task 5 (`switchDuringEditIsQueued`).
4. **An uninstall while another deck is active.** Expect the app gone from every deck's home, hidden, dimmed and boost sets. Pinned in Task 5 (`uninstallCleansEveryDeck`).
5. **Corrupt or missing `deck-state.json`.** Expect no pin and empty history; the file is moved aside like the signals file; home still opens. Pinned in Task 3 (`corruptStateIsMovedAsideAndEmpty`).

---

### Task 1: Model: deck fields, rules (stored), pins, history, deck actions, config ops

**Files:**
- Modify: `core/model/src/main/kotlin/net/cybercoretech/ghostdeck/model/Config.kt` (`Deck`, `Prefs`), `Action.kt`
- Create: `core/model/src/main/kotlin/net/cybercoretech/ghostdeck/model/Decks.kt`
- Test: `core/model/src/test/kotlin/net/cybercoretech/ghostdeck/model/DecksTest.kt`, `ConfigSerializationTest.kt` (add cases)

**Interfaces:**
- Produces:
  ```kotlin
  // Deck gains (all defaulted):
  val rules: List<DeckRule> = emptyList(), val dimmed: Set<AppKey> = emptySet(), val searchBoost: Set<AppKey> = emptySet()
  // Prefs gains: val deckChip: Boolean = true
  @Serializable data class DeckRule(val conditions: List<Condition>)
  @Serializable sealed interface Condition   // stored only in M4a
  @Serializable @SerialName("time") data class TimeWindow(val startMin: Int, val endMin: Int, val days: Set<Int> /*1=Mon..7*/) : Condition
  @Serializable @SerialName("wifi") data class WifiSsid(val ssid: String?) : Condition           // null = blank to fill
  @Serializable @SerialName("bluetooth") data class BluetoothDevice(val address: String?, val name: String?) : Condition
  @Serializable @SerialName("charging") data object Charging : Condition
  @Serializable @SerialName("headphones") data object Headphones : Condition
  @Serializable sealed interface PinUntil
  @Serializable @SerialName("at") data class PinAt(val millis: Long) : PinUntil
  @Serializable @SerialName("nextChange") data class PinNextChange(val matchingAtPin: Set<String>) : PinUntil
  @Serializable @SerialName("forever") data object PinForever : PinUntil
  @Serializable data class DeckPin(val deckId: String, val until: PinUntil, val sinceMillis: Long)
  @Serializable data class DeckSwitch(val atMillis: Long, val fromId: String, val toId: String, val reason: String)
  @Serializable data class DeckState(val pin: DeckPin? = null, val history: List<DeckSwitch> = emptyList())
  const val HOME_DECK_ID = "home"
  fun Deck.iconGlyph(): String                                  // "home" -> "🏠", else icon
  fun GhostdeckConfig.addDeck(deck: Deck): GhostdeckConfig      // inserted before Home
  fun GhostdeckConfig.editDeck(id: String, name: String, icon: String, accentArgb: Long?): GhostdeckConfig
  fun GhostdeckConfig.moveDeck(id: String, by: Int): GhostdeckConfig   // clamps; Home never moves and stays last
  fun GhostdeckConfig.deleteDeck(id: String): GhostdeckConfig   // Home → unchanged; deleting the active deck makes Home active
  fun GhostdeckConfig.updateDeck(id: String, f: (Deck) -> Deck): GhostdeckConfig
  fun Deck.toggleDimmed(app: AppKey): Deck; fun Deck.toggleBoost(app: AppKey): Deck
  // Action.kt:
  data class SwitchDeck(val deckId: String) : Action
  data class PinDeck(val deckId: String, val until: PinUntil) : Action
  data object Unpin : Action
  data object ShowDeckWhy : Action
  ```

- [ ] **Step 1: Write failing tests** in `DecksTest`:
  - `addDeckGoesBeforeHome`
  - `homeCannotMoveOrBeDeleted`
  - `moveDeckClampsAboveHome`: moving the deck just above Home down by 1 leaves the order unchanged.
  - `deletingActiveDeckActivatesHome`
  - `editDeckKeepsLayout`
  - `toggleDimmedAndBoostFlip`
  - `legacyHomeIconReadsAsHouse`

  And in `ConfigSerializationTest`:
  - `configWithoutDeckFieldsLoads`: a literal JSON of today's `main` config (one deck, no `rules` / `dimmed` / `searchBoost` / `deckChip`) decodes with empty sets and `deckChip == true`.
  - `rulesAndStateRoundTrip`: every `Condition` and `PinUntil` case survives encode→decode.
- [ ] **Step 2: Run** `./gradlew :core:model:test` → the new tests FAIL (unresolved references).
- [ ] **Step 3: Implement** the types and ops above in `Decks.kt`, plus the field additions.
- [ ] **Step 4: Run** `./gradlew :core:model:test` → all PASS.
- [ ] **Step 5: Commit** `feat(model): decks with rules, dimmed and boost sets, pins, history and deck actions`.

### Task 2: `:engine:decks`: resolver, history ring, templates

**Files:**
- Create: `engine/decks/build.gradle.kts` (copy of `engine/search/build.gradle.kts`), `engine/decks/src/main/kotlin/net/cybercoretech/ghostdeck/decks/DeckResolver.kt`, `DeckHistory.kt`, `DeckTemplates.kt`
- Modify: `settings.gradle.kts` (include `:engine:decks`), `app/build.gradle.kts` (`implementation(project(":engine:decks"))`)
- Test: `engine/decks/src/test/kotlin/net/cybercoretech/ghostdeck/decks/DeckResolverTest.kt`, `DeckHistoryTest.kt`, `DeckTemplatesTest.kt`

**Interfaces:**
- Consumes: Task 1 types.
- Produces:
  ```kotlin
  data class Resolution(val deckId: String, val reason: String, val pinEnded: Boolean)
  object DeckResolver {
      /** [matching]: deck id → reason words for decks whose rules hold now (always empty in M4a; M4b fills it). */
      fun resolve(decks: List<Deck>, matching: Map<String, String>, pin: DeckPin?, nowMillis: Long, zone: ZoneId): Resolution
  }
  object DeckHistory { const val MAX = 50; fun append(state: DeckState, s: DeckSwitch): DeckState }  // newest first, capped
  enum class DeckTemplate(val label: String, val icon: String, val accentArgb: Long) { PERSONAL, WORK, CAR, NIGHT, GYM, GAMING, TRAVEL }
  object DeckTemplates { fun create(t: DeckTemplate, id: String, layoutFrom: Layout): Deck; fun clone(source: Deck, id: String, name: String): Deck }
  ```
- Reason text (exact):
  - `PinAt`: "Pinned until HH:mm", in [zone]
  - `PinNextChange`: "Picked by you"
  - `PinForever`: "Pinned until you unpin"
  - Home fallback: "Home is the default"
  - Deleted pin target: "Pinned deck was deleted"
  - A matching deck: its `matching` reason
- Order:
  1. A live pin wins.
  2. An expired pin (`PinAt` in the past, or `PinNextChange` whose `matchingAtPin != matching.keys`) ends, with `pinEnded = true`.
  3. Then the first deck in list order whose id is in `matching`.
  4. Then Home.
- Template rules from spec §5.6:
  - **Work:** `TimeWindow(540, 1020, {1..5})` plus `WifiSsid(null)`
  - **Car:** `BluetoothDevice(null, null)`
  - **Night:** `TimeWindow(1320, 420, {1..7})`
  - **Gym:** `Headphones`
  - **Personal, Gaming, Travel:** no rules
- The layout is copied from `layoutFrom`.

- [ ] **Step 1: Write failing tests**. `DeckResolverTest` is a scenario table, one `@Test` per row:
  - `noPinNoMatchIsHome`
  - `pinAtFutureWins`
  - `pinAtPastEndsAndFallsBack`, with `pinEnded`
  - `nextChangeHoldsWhileMatchingSame`
  - `nextChangeEndsWhenMatchingChanges`
  - `foreverHolds`
  - `pinToDeletedDeckFallsBackToHome`
  - `firstMatchingDeckInPriorityWins`
  - `pinBeatsMatching`
  - `reasonTextsAreExact`, which checks the six strings above with zone `Europe/London`

  `DeckHistoryTest`:
  - `newestFirstCappedAt50`

  `DeckTemplatesTest`:
  - `everyTemplateHasIconAccentAndLabel`
  - `templateRulesMatchSpec`
  - `createCopiesTheLayout`
  - `cloneKeepsWidgetIdsAndNewId`
- [ ] **Step 2: Run** `./gradlew :engine:decks:test` → FAIL.
- [ ] **Step 3: Implement** the module and the three files.
- [ ] **Step 4: Run** `./gradlew :engine:decks:test` → PASS.
- [ ] **Step 5: Commit** `feat(decks): engine module with the deck resolver, history ring and templates`.

### Task 3: `DeckStateStore`

**Files:**
- Create: `core/data/src/main/kotlin/net/cybercoretech/ghostdeck/data/DeckStateStore.kt`
- Test: `core/data/src/test/kotlin/net/cybercoretech/ghostdeck/data/DeckStateStoreTest.kt`

**Interfaces:**
- Produces: `class DeckStateStore(dir: File, clock: () -> Long = System::currentTimeMillis) { val file: File /* deck-state.json */; fun load(): DeckState; fun save(state: DeckState); fun clear() }`. It mirrors `SignalsStore`: atomic write through `.tmp`, and a corrupt file is moved to `deck-state.corrupt-<stamp>.json`.

- [ ] **Step 1: Write failing tests:**
  - `missingFileIsEmptyState`
  - `saveThenLoadRoundTrips`
  - `corruptStateIsMovedAsideAndEmpty`
  - `writesAreAtomic`: no `.tmp` is left behind.
- [ ] **Step 2: Run** `./gradlew :core:data:test` → FAIL.
- [ ] **Step 3: Implement**, following `SignalsStore.kt`.
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `feat(data): app-private deck state for pins and history`.

### Task 4: Search: deck verbs and `DeckBoostScorer`

**Files:**
- Modify: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/QueryParser.kt` (drop `RESERVED` for these four verbs), `CommandResults.kt`, `Results.kt` (`SearchContext`, `ResultKind.DECK`)
- Create: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/DeckBoostScorer.kt`
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/GhostdeckApp.kt:79` (add `DeckBoostScorer()` to the scorer list)
- Test: `engine/search/src/test/kotlin/net/cybercoretech/ghostdeck/search/DeckCommandsTest.kt`, `DeckBoostScorerTest.kt`; update `QueryParserTest` (the reserved-verb case for these verbs moves to the new tests)

**Interfaces:**
- Consumes: Task 1 actions and `PinUntil`.
- Produces:
  ```kotlin
  data class DeckRef(val id: String, val name: String, val icon: String)
  // SearchContext gains: val decks: List<DeckRef> = emptyList(), val activeDeckName: String = "Home", val boosted: Set<AppKey> = emptySet()
  // ParsedQuery gains: Deck(val name: String), Pin(val name: String, val until: String?), Unpin, Why
  class DeckBoostScorer : ResultScorer   // APP rows whose app is in ctx.boosted → Reason("deck", "Boosted in ${ctx.activeDeckName} deck", 1.5)
  ```
- Rows (kind `DECK`, `COMMAND_SCORE`):
  - `deck <name>` gives "Switch to <icon> <Name>" (`SwitchDeck`) for each deck whose name matches by prefix, case- and accent-blind. With no match it gives "No deck called <name>" (`NOTICE`).
  - `pin <name> [dur]` follows plan call 4. Durations accepted: `30m`, `2h`, `1h30m`, `until 18:00`, `until 6pm`, `forever`. `PinAt` is computed from `ctx.nowMillis` / `ctx.zone`.
  - `unpin` gives "Unpin deck" (`Unpin`).
  - `why` gives "Why <Name>?" (`ShowDeckWhy`).
  - The `deck`, `pin`, `unpin` and `why` notices are removed.

- [ ] **Step 1: Write failing tests:**
  - `deckVerbSwitchesByPrefix`
  - `deckVerbIsAccentBlind`
  - `unknownDeckSaysSo`
  - `pinWithoutDurationListsThree`
  - `pinDurationsParse`, a table: `30m`, `2h`, `1h30m`, `until 18:00`, `until 6pm` past now → tomorrow, `forever`
  - `unpinAndWhyRows`
  - `noReservedNoticeForDeckVerbs`
  - `DeckBoostScorerTest.boostsOnlyBoostedApps`
  - `DeckBoostScorerTest.reasonNamesTheDeck`
  - `DeckBoostScorerTest.selfRowStaysExempt`, through `SearchEngine.rank`, as in M3c's `selfAppStaysBelowSettingsWhenUsed`
- [ ] **Step 2: Run** `./gradlew :engine:search:test` → FAIL.
- [ ] **Step 3: Implement.** `LatencyTest` must stay under its budget.
- [ ] **Step 4: Run** `./gradlew :engine:search:test` → PASS, including `LatencyTest`.
- [ ] **Step 5: Commit** `feat(search): deck, pin, unpin and why verbs, and per-deck search boosts`.

### Task 5: `HomeViewModel`: switching, pins, history, edit queue, every-deck reconcile

**Files:**
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/HomeViewModel.kt`, `HomeUiState.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/DeckSwitchingTest.kt`

**Interfaces:**
- Consumes: Tasks 1–3.
- Produces:
  ```kotlin
  data class DeckSummary(val id: String, val name: String, val icon: String, val accentArgb: Long?, val hasRules: Boolean)
  // HomeUiState gains:
  val decks: List<DeckSummary> = emptyList(), val activeDeckId: String = HOME_DECK_ID, val deckReason: String = "Home is the default",
  val deckHistory: List<DeckSwitch> = emptyList(), val pinned: DeckPin? = null, val dimmed: Set<AppKey> = emptySet(),
  val boosted: Set<AppKey> = emptySet(), val announcement: String? = null
  // HomeViewModel constructor gains: deckState: DeckStateStore? = null, clock: () -> Long = System::currentTimeMillis, zone: () -> ZoneId = ZoneId::systemDefault
  fun switchDeck(id: String)                 // = pin(id, PinNextChange(currentMatching))
  fun pinDeck(id: String, until: PinUntil)
  fun unpin()
  fun onResume()                             // resolve(); apply or queue
  fun createDeck(template: DeckTemplate?, cloneOf: String?)   // null/null = copy of the active deck; switches to it
  fun editDeck(id: String, name: String, icon: String, accentArgb: Long?)
  fun moveDeck(id: String, by: Int); fun deleteDeck(id: String)
  fun toggleDimmed(app: AppKey); fun toggleBoost(app: AppKey)   // on the active deck
  fun announced()                            // clears announcement
  ```
- Apply a switch: `publish(config.copy(activeDeckId = to), save = true)`, append history `DeckSwitch(now, from, to, reason)`, save state, set `announcement = "<Name> deck. <reason>."` A switch to the deck that's already active only updates the reason, with no history entry.
- `setEditing(false)` applies a queued switch. `onCatalogEvent` reconciles every deck's layout (plan call 6) and drops the app from every deck's `dimmed` / `searchBoost` on removal.

- [ ] **Step 1: Write failing tests**, using the existing `HomeViewModelTest` fakes:
  - `switchDeckChangesLayoutAndSaves`
  - `switchWritesHistoryAndAnnounces`
  - `pinForAnHourEndsOnResumeAfterExpiry`, with a fake clock
  - `unpinReturnsToFallbackOnResume`
  - `switchDuringEditIsQueued`, applied after `setEditing(false)`
  - `deletingThePinnedDeckSwitchesHome`
  - `deletingACloneKeepsSharedWidgets`: the fake `WidgetHostOps` sees no release for the shared id.
  - `uninstallCleansEveryDeck`
  - `createFromTemplateSwitchesToIt`
  - `stateSurvivesRestart`: a new VM over the same stores has the same pin and history.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*DeckSwitchingTest*'` → FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** the same command, plus `--tests '*HomeViewModelTest*' --tests '*InstallSnackbarTest*'` → PASS.
- [ ] **Step 5: Commit** `feat(home): switch, pin and unpin decks, with history and a queue during edit mode`.

### Task 6: Chip, deck sheet, announcement

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/DeckChip.kt`, `DeckSheet.kt`
- Modify: `HomeScreen.kt` (the chip row above the `HorizontalPager` at about line 516; the sheet; a live-region node)
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/DeckChipTest.kt`

**Interfaces:**
- Consumes: Task 5 state.
- Produces:
  - `data class DeckCallbacks(val onSwitch: (String) -> Unit = {}, val onPin: (String, PinUntil) -> Unit = { _, _ -> }, val onUnpin: () -> Unit = {}, val onCreate: (DeckTemplate?, String?) -> Unit = { _, _ -> }, val onEdit: (String, String, String, Long?) -> Unit = { _, _, _, _ -> }, val onMove: (String, Int) -> Unit = { _, _ -> }, val onDelete: (String) -> Unit = {}, val onToggleDim: (AppKey) -> Unit = {}, val onToggleBoost: (AppKey) -> Unit = {}, val onAnnounced: () -> Unit = {})`
  - The new `HomeScreen` parameter `decks: DeckCallbacks = DeckCallbacks()`.
- Tags:
  - `deck-chip`
  - `deck-sheet`
  - `deck-reason`
  - `deck-pin-1h`, `deck-pin-next`, `deck-pin-forever`
  - `deck-unpin`
  - `deck-switch`
  - `deck-history`, `deck-history-<i>`
  - `deck-rules-note`
  - `deck-announce`
- Chip text: "<icon> <Name>", with one TalkBack description: "<Name> deck. <reason>. Opens deck details".
- Sheet:
  - the reason
  - Pin rows (a "until a time" row comes with M4b's time picker; M4a offers the three plan-call-4 options)
  - Unpin (only while pinned)
  - Switch, which opens the Task 7 switcher
  - History: the last 50, as "18:02 Home → Car · Picked by you"
  - `deck-rules-note` when `hasRules`

- [ ] **Step 1: Write failing tests:**
  - `chipHiddenWithOneDeck`
  - `chipHiddenWhenPrefOff`
  - `chipShowsActiveDeck`
  - `chipOpensSheetWithReason`
  - `pinRowsCallBack`
  - `unpinOnlyWhilePinned`
  - `historyListsNewestFirst`
  - `rulesNoteWhenDeckHasRules`
  - `announcementIsALiveRegionAndClears`
  - `chipHasOneTalkBackDescription`
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*DeckChipTest*'` → FAIL.
- [ ] **Step 3: Implement** in Phantom Glass (`GlassSurface`) with the deck accent on the chip border.
- [ ] **Step 4: Run** the same command plus `--tests '*HomeScreenTest*'` → PASS. The grid layout tests still pass with the chip row absent.
- [ ] **Step 5: Commit** `feat(home): deck chip and sheet that say why a deck is active`.

### Task 7: Switcher, deck editor, template picker, pinch

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/DeckSwitcherSheet.kt`, `DeckEditorSheet.kt`
- Modify: `HomeScreen.kt` (pinch-out detector on the pager area; open switcher)
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/DeckSwitcherTest.kt`

**Interfaces:**
- Consumes: `DeckCallbacks` (Task 6), `DeckTemplate` (Task 2).
- Tags:
  - `deck-switcher`
  - `deck-row-<id>`
  - `deck-new`
  - `deck-template-<name>`, e.g. `deck-template-car`
  - `deck-template-copy-<id>`
  - `deck-editor`, `deck-editor-name`
  - `deck-editor-icon-<i>`, `deck-editor-accent-<i>`
  - `deck-editor-up`, `deck-editor-down`
  - `deck-editor-delete`, `deck-editor-delete-confirm`
  - `deck-editor-save`
- Pinch: two pointers whose distance grows to ≥ 1.4× the start opens the switcher. It is ignored in edit mode and while a sheet is open.
- Delete asks once ("Delete Car? Its home layout goes with it."). Home's editor has no Delete and no Move.

- [ ] **Step 1: Write failing tests:**
  - `switcherListsDecksInPriorityOrderHomeLast`
  - `tapSwitches`
  - `newDeckOffersTemplatesAndCopies`
  - `editorRenamesAndPicksIconAndAccent`
  - `editorMovesUpAndDown`
  - `deleteAsksThenDeletes`
  - `homeHasNoDeleteOrMove`
  - `pinchOutOpensSwitcher`, using `performTouchInput { pinch(...) }`
  - `pinchIgnoredInEditMode`
  - `blankNameCannotSave`
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*DeckSwitcherTest*'` → FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** the same command plus `--tests '*HomeScreenTest*' --tests '*EditModeTest*'` (or the existing edit-mode test class) → PASS.
- [ ] **Step 5: Commit** `feat(home): deck switcher, editor and templates, opened by a pinch`.

### Task 8: Dimmed apps and the Dim / Boost menu rows

**Files:**
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/AppIcon.kt` (`TileEnv.dimmed`, `AppIcon(dimmed)`), `commandbar/AppsView.kt` and `commandbar/GroupsView.kt` (dimmed tiles), `home/SmartFolderSheet.kt`, `home/edit/ItemMenu.kt` (two rows), `HomeScreen.kt` (pass the callbacks)
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/DimBoostTest.kt`

**Interfaces:**
- `ItemMenu` gains `onToggleDim: (() -> Unit)? = null, dimmed: Boolean = false, onToggleBoost: (() -> Unit)? = null, boosted: Boolean = false`.
- Row labels:
  - Dim row: "Dim in <deck>", or "Undim" when the app is dimmed. Tag `menu-dim`.
  - Boost row: "Boost in search", or "Remove boost" when boosted. Tag `menu-boost`.
- Shown for app items on home and in the bar.
- Dimmed render: `Modifier.alpha(0.4f)` plus `ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })` on the icon, with semantics `stateDescription = "Dimmed"`.

- [ ] **Step 1: Write failing tests:**
  - `dimRowDimsTheHomeTile`: the semantics state is "Dimmed".
  - `dimmedAppStillLaunches`
  - `dimmedShowsInAppsViewAndGroups`
  - `undimRestores`
  - `boostRowTogglesAndLabelFollows`
  - `rowsAbsentForFoldersAndWidgets`
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*DimBoostTest*'` → FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** the same command plus `--tests '*SmartFolderTest*' --tests '*GroupsViewTest*' --tests '*HomeCommandBarTest*'` → PASS.
- [ ] **Step 5: Commit** `feat(home): dim apps and boost them in search, per deck`.

### Task 9: Wiring: activity, bar actions, search context, the settings row

**Files:**
- Modify:
  - `app/src/main/kotlin/net/cybercoretech/ghostdeck/GhostdeckApp.kt`: construct `DeckStateStore(filesDir/"decks")` and pass it to the VM factory.
  - `MainActivity.kt`:
    - `onResume` → `viewModel.onResume()`
    - the `run =` lambda at about line 451 sends `SwitchDeck` / `PinDeck` / `Unpin` / `ShowDeckWhy` to the VM, and `ShowDeckWhy` opens the sheet; other actions go to `actionRunner`
    - the `SearchContext(` at about line 443 gains `decks`, `activeDeckName` and `boosted`
    - `HomeScreen(decks = DeckCallbacks(...))`
  - `settings/SettingsScreen.kt`: a Home → "Deck chip" toggle, tag `setting-deck-chip`.
- Test:
  - `app/src/test/kotlin/net/cybercoretech/ghostdeck/commandbar/HomeCommandBarTest.kt`: add `deckVerbSwitchesFromTheBar` and `whyOpensTheDeckSheet`
  - `SettingsScreenTest` (existing): add `deckChipRowToggles`

- [ ] **Step 1: Write the failing tests above.**
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*HomeCommandBarTest*' --tests '*SettingsScreenTest*'` → FAIL.
- [ ] **Step 3: Implement** the wiring.
- [ ] **Step 4: Run** the full `./gradlew :app:testDebugUnitTest` → PASS.
- [ ] **Step 5: Commit** `feat: wire decks into the activity, the Command Bar and Settings`.

### Task 10: Gate, device pass, docs

**Files:**
- Modify:
  - `README.md`: status ("M4a (decks by hand) is in review"), a "Most recent additions" section, test totals
  - `docs/screenshots/deck-chip.png`, `deck-sheet.png`, `deck-switcher.png` (no personal data)
  - `AGENT_HANDOFF.md` (local)
  - `~/Wiki/src/tools/ghostdeck.md`
  - `~/Vaults/blackbox-notes/Projects/Ghostdeck.md`

- [ ] **Step 1: Gate:**
  - `for t in tools/tests/test-*.sh; do bash $t; done`
  - `./gradlew assembleDebug testDebugUnitTest lint assembleRelease`
  - the five `tools/privacy-gate.sh` runs from M3c
  - aapt2 INTERNET count is 0 in both APKs

  Expected: every exit code 0, 0 test failures, lint 0 errors.
- [ ] **Step 2: Device pass, tablet:**
  - Create a Car deck from its template, add an app on its home, then switch by chip, pinch and `deck car`; the reason and history are right.
  - `pin car 1h`: the sheet says "Pinned until HH:mm". Expiry is covered by `pinForAnHourEndsOnResumeAfterExpiry`, and the device clock is not changed.
  - `unpin`.
  - Dim and boost an app: it's dimmed on home and in the bar, and boosted first in search with Why this?.
  - Switching during edit mode is queued.
  - TalkBack: turn it on only if the owner agrees, and confirm the announcement.
  - Delete the Car deck.
  - Restore the tablet settings.
- [ ] **Step 3: Screenshots** for the README, from the tablet.
- [ ] **Step 4: Docs** as listed. Check `tools/tests/test-docs.sh`.
- [ ] **Step 5: Commit** `docs: M4a decks by hand in the README, with screenshots`. Push `feat/m4a-decks` and open the PR with a What / Why / How verified body. Do not merge.
