# M3c: Groups, Handoff and Polish Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The apps view gets an `A-Z | GROUPS` toggle with Smart Groups (by purpose, by use, and your own rules) that you can override. A group can sit on home as a live **Smart Folder**. New installs announce the group they joined. `@claude <text>` hands text to an installed AI app (or any app that accepts shared text) without Ghostdeck touching the network. The bar gets the Terminal stream and its textures. The three M3b deferred minors are fixed.

**Architecture:** The pure-Kotlin `:engine:search` module gains the rule language, the `Grouper` and handoff parsing and matching. `:core:model` gains the user's group choices (in the config, so they are exported), the `SmartFolderItem` layout item, `Action.Handoff` and a textures pref. `:app` gains the handoff adapter, the GROUPS view and its editing UI, the Smart Folder tile and sheet, the install snackbar, and the stream and texture effects.

**Tech Stack:** Kotlin 2 / JVM 17, Jetpack Compose (BOM 2025.10.00), kotlinx-serialization, coroutines, AGSL `RuntimeShader` (API 33+), JUnit4 + Robolectric 4.16.1. No new third-party dependencies.

**Spec:** `docs/superpowers/specs/2026-12-18-ghostdeck-m3-command-bar-design.md` §5.6 (AI Handoff row), §5.8 (GROUPS toggle, Terminal stream, textures), §5.10, §5.11, §7 row M3c (parent: `docs/superpowers/specs/2026-11-07-ghostdeck-mvp-design.md` §2b.1, §2b.6, §8.5a, §8.7 Layer 0)

## Global Constraints

- The core APK has **no `android.permission.INTERNET`**; the APK, mapping and gradle privacy gates must pass unchanged. M3c adds **no permission**: only `<queries>` entries for `ACTION_SEND` `text/plain` and `ACTION_PROCESS_TEXT` `text/plain` (design §5.11).
- `:engine:search` keeps **no Android imports**.
- Handoff: "The row shows the exact text being handed off; nothing is sent until you tap it" (design §5.6). The handed-off text is **never written to disk** by Ghostdeck: not in signals, not in kept queries, not in logs.
- Grouping "costs nothing at render time, and re-runs only on package or usage changes" (parent §8.5a). It never runs per keystroke. Keystroke → results stays **< 16 ms** p95 (`LatencyTest`).
- "An override always beats inference" (parent §8.5a). Overrides, rule groups, group order and names are user choices and live **in the config** (exported). Learned signals stay out of it (design §5.7, §5.10).
- Usage groups: Daily / Weekly / Rarely / Never over **60 days**. Without Usage Access they cover only launches through Ghostdeck, "and the screen says so" (design §5.10).
- Textures: "Never continuous on home. A texture is either static or plays once (≤ 600 ms)… Off on battery saver and reduced motion." AGSL on API 33+, "a static drawn overlay (or nothing) below that. No downloaded assets" (parent §2b.6).
- Terminal stream: Why this? text "streams in line by line, shown at once with reduce-motion" (design §5.8). Total stream ≤ 600 ms (parent motion rule).
- Hidden apps and apps of locked or paused profiles appear in no group, no Smart Folder and no handoff target.
- Settings sprawl: M3c adds **no settings section**. It adds one row to the existing Appearance page (Textures).
- The config `schema` stays **1**: every new field is additive with a default, and an M3b config must load unchanged (a migration test proves it, like the badge-style migration).
- Touch targets ≥ 48 dp; one merged TalkBack description per row or tile; 200% font scale holds (parent §13).
- Robolectric UI tests disable animations with `RobolectricMotion.disableAnimations(ctx)`, except the stream test, which drives the clock itself.
- Work on `feat/m3c-groups-handoff`, cut from `main` at the PR #8 merge (`bd26271`). Commits end with the line `Project contributor` (AGENTS.md). Check that `git config user.email` is the noreply address before the first commit.
- Device checks use only the 9198S tablet: `adb -s 6169efb3` (`adb -s` on every call). Never the owner's phone. The tablet has a PIN: ask the owner to unlock it. Never pick "Always" in a chooser. **Never send a handoff:** open the target app with the text, check it arrived, then leave with Back without submitting. Restore the animator scale, stay-awake and auto-rotate afterwards. Ghostdeck debug stays installed (it is the tablet's home).

**Plan-level calls (Claude's, within the spec):**
1. **Purpose groups are exclusive, rule groups are not.** Each visible app sits in exactly one purpose group (Social, Media, Games, Navigation, Work, Tools, or Other). Pinning it into another purpose group moves it, and excluding it from its purpose group sends it to Other. A rule group simply adds the apps it matches. This keeps the GROUPS view from listing every app three times.
2. **Purpose comes from the M3b capabilities** (category plus intent probing), checked in a fixed order, most specific first: games → `games`; Navigation → `maps`; Social → `social messaging email phone contacts`; Media → `music video gallery camera video_capture news`; Work → `calendar productivity pdf`; Tools → `calculator clock settings browser store`. An app with none of these goes to Other.
3. **Usage groups sit at the end of the GROUPS view, in a "BY USE" block that starts collapsed.** Thresholds: **Daily** = used on ≥ 14 of the last 28 days; **Weekly** = ≥ 4 of the last 28 days; **Rarely** = used at least once in the last 60 days; **Never** = not used in 60 days. A day counts as used if it has a Ghostdeck launch or, with Usage Access on, a Usage Access day. Usage groups take no overrides: they describe behaviour, not choices.
4. **The "auto" marker goes on the group header** (`SOCIAL · auto` while the group has inferred members). In GROUPS view an app's long-press menu says either "In Social (auto)" or "In Social (yours)", and the TalkBack description says the same. A badge on every tile would bury the icons.
5. **Handoff aliases ship only for packages verified on the tablet:** `com.anthropic.claude` (claude), `com.openai.chatgpt` (chatgpt, gpt) and `com.google.android.apps.bard` (gemini). Copilot, Perplexity and Le Chat are still reachable as `@copilot`, `@perplexity` or `@le chat` through the generic label match (design §9: "the generic … path covers drift"). Handoff targets are personal-profile apps only, because PackageManager answers for the calling user.
6. **Textures are one pref, `Prefs.textures`, set to `on`, `subtle` or `off` (default `subtle`).** It is one row on the Appearance page. It is not stored per theme pack: packs carry only colour roles today, and per-pack values can come in later as a pack default.
7. **The three M3b deferred minors are fixed here**, because M3c is the polish PR.

## Review Focus

1. **A rule that won't parse, or a regex that never finishes** (`label~/(a+)+$/`, a rule saved by an older build). Expect an inline error in the editor, a group that matches nothing, and a GROUPS view that still opens. Pinned in Task 2 (`badRegexIsAnErrorNotACrash`, `regexIsCappedAt200Chars`) and Task 7 (`aBrokenRuleShowsItsErrorAndAnEmptyGroup`).
2. **A Smart Folder whose group was deleted, or whose apps are all hidden or uninstalled.** Expect a folder that says "Group removed" or "No apps", stays removable, and never crashes home. Pinned in Task 8 (`deletedGroupFolderSaysSoAndCanBeRemoved`).
3. **Handoff text with newlines, emoji, 5,000 characters, or nothing after `@`.** Expect the text handed over exactly as typed; a long text shown in the row on two lines with an ellipsis but sent whole; a bare `@` listing the targets. Pinned in Task 4 (`handoffKeepsTextExactly`, `bareAtListsTargets`) and Task 5 (`handoffIntentCarriesTheWholeText`).
4. **An app update or a profile unlock that looks like a new install.** Expect no snackbar for updates, re-enabled packages or a work profile coming back. Pinned in Task 9 (`updatesAndProfileReturnsAreNotNewInstalls`).
5. **An AGSL shader that fails to compile on some API 33+ device.** Expect the static overlay, never a crash. This can't be checked on the API 30 tablet. Pinned in Task 10 (`aShaderThatThrowsFallsBackToStatic`). The owner is asked at the device pass whether an API 33+ device may be used.

---

### Task 1: Model: group choices, Smart Folder item, Handoff action, textures pref

**Files:**
- Create: `core/model/src/main/kotlin/net/cybercoretech/ghostdeck/model/SmartGroups.kt`
- Modify: `core/model/src/main/kotlin/net/cybercoretech/ghostdeck/model/Items.kt`, `Config.kt` (`GhostdeckConfig`, `Prefs`, `validationError`), `Action.kt`, `LayoutOps.kt`
- Test: `core/model/src/test/kotlin/net/cybercoretech/ghostdeck/model/SmartGroupsTest.kt`, `ConfigMigrationTest.kt` (existing file if present, else create)

**Interfaces:**
- Produces:
  ```kotlin
  @Serializable data class SmartGroups(
      val rules: List<RuleGroup> = emptyList(),
      val overrides: Map<String, GroupOverride> = emptyMap(),   // keyed by group id (purpose ids or RuleGroup.id)
      val order: List<String> = emptyList(),                     // user order of group ids; ids not listed follow in default order
  )
  @Serializable data class RuleGroup(val id: String, val name: String, val rule: String)
  @Serializable data class GroupOverride(val name: String? = null, val pinned: Set<AppKey> = emptySet(), val excluded: Set<AppKey> = emptySet())
  object PurposeGroups { val IDS = listOf("social", "media", "games", "maps", "work", "tools", "other") }
  fun SmartGroups.pin(groupId: String, app: AppKey): SmartGroups     // a purpose-group pin also removes app from every other purpose group's pinned and from this group's excluded
  fun SmartGroups.exclude(groupId: String, app: AppKey): SmartGroups // also drops it from this group's pinned
  fun SmartGroups.rename(groupId: String, name: String?): SmartGroups // blank → null (back to the default name)
  fun SmartGroups.move(groupId: String, by: Int, allIds: List<String>): SmartGroups // writes the full order
  fun SmartGroups.addRule(name: String, rule: String, id: String): SmartGroups
  fun SmartGroups.updateRule(id: String, name: String, rule: String): SmartGroups
  fun SmartGroups.removeRule(id: String): SmartGroups               // drops its override and order entry too
  // GhostdeckConfig gains: val groups: SmartGroups = SmartGroups()
  // Items.kt:
  @Serializable @SerialName("smartFolder") data class SmartFolderItem(override val id: String, val groupId: String) : Item
  // Action.kt:
  data class Handoff(val packageName: String, val text: String, val processText: Boolean) : Action
  // Prefs gains: val textures: String = "subtle"   // "on" | "subtle" | "off"
  ```

- [ ] **Step 1: Write failing tests**:
  - `SmartGroupsTest.pinIntoPurposeGroupLeavesOtherPurposeGroups`: pin into `media`, then into `social` → only `social` has it pinned.
  - `pinIntoRuleGroupKeepsPurposePin`.
  - `excludeDropsAPin` and `pinClearsAnExclude`.
  - `renameBlankRestoresDefault`.
  - `moveWritesTheFullOrderAndClampsAtTheEnds`.
  - `removeRuleDropsItsOverrideAndOrder`.
  - `ConfigMigrationTest.m3bConfigLoadsWithEmptyGroups`: decode a literal M3b config JSON with no `groups` and no `textures` → `groups == SmartGroups()` and `prefs.textures == "subtle"`.
  - `smartFolderRoundTrips`.
  - `smartFolderInsideAFolderIsInvalid`: `validationError()` contains "smart folder inside folder".
  - `smartFolderInAStackIsInvalid`.
- [ ] **Step 2: Run** `./gradlew :core:model:test` → the new tests FAIL (unresolved references).
- [ ] **Step 3: Implement** the types and functions above. Treat `SmartFolderItem` like `FolderItem` everywhere the layout ops walk items (`findItem`, `remove`, `move`). Allow it on pages and in the dock.
- [ ] **Step 4: Run** `./gradlew :core:model:test` → all PASS.
- [ ] **Step 5: Commit** `feat(model): smart group choices in the config, smart folder item, handoff action, textures pref`.

### Task 2: The rule language

**Files:**
- Create: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/GroupRule.kt`
- Test: `engine/search/src/test/kotlin/net/cybercoretech/ghostdeck/search/GroupRuleTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  data class RuleApp(val label: String, val packageName: String, val purposeGroup: String, val capabilities: Set<String>)
  sealed interface GroupRule { fun matches(app: RuleApp): Boolean }
  data class RuleError(val position: Int, val message: String)
  object GroupRules { fun parse(text: String): Result<GroupRule> }  // failure carries RuleParseException(val error: RuleError)
  ```
- Grammar (case-blind keywords): `expr := and (OR and)*`, `and := unary (AND unary)*`, `unary := NOT unary | '(' expr ')' | atom`, `atom := field op value`.
  - Fields: `purpose` (purpose group id **or** capability name), `label`, `package`, `capability`.
  - Ops: `=` (whole value, case-blind), `^=` (prefix, case-blind), `~/regex/` with an optional `i` flag (`label` and `package` only).
  - Values: bare words, or `"double quoted"` strings that may contain spaces.

- [ ] **Step 1: Write failing tests**:
  - `specExamplesParse`: `purpose=finance OR label~/bank|pay|wallet/i` and `package^=net.cybercoretech` both parse. The first matches the label "MyBank" and fails "Maps"; the second matches `net.cybercoretech.nightwatch`.
  - `andBindsTighterThanOr`.
  - `notAndParens`.
  - `purposeMatchesGroupOrCapability`: `purpose=social` matches purposeGroup "social"; `purpose=music` matches capabilities {music}.
  - `quotedValues`: `label="Le Chat"`.
  - `errorsCarryPosition`: `label=` → position 6, "value expected"; `label ~ /x/` → error, because `~` without `/…/` is invalid; `purpose~/x/` → "regex only on label or package".
  - `badRegexIsAnErrorNotACrash`: `label~/(/`.
  - `regexIsCappedAt200Chars`: a 201-char pattern → error "pattern longer than 200".
  - `emptyRuleIsAnError`.
- [ ] **Step 2: Run** `./gradlew :engine:search:test --tests '*GroupRuleTest'` → FAIL.
- [ ] **Step 3: Implement** a small tokenizer plus a recursive-descent parser in `GroupRule.kt`. Compile each regex once at parse time.
- [ ] **Step 4: Run** the same command → PASS.
- [ ] **Step 5: Commit** `feat(search): the smart group rule language`.

### Task 3: The Grouper

**Files:**
- Create: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/Grouper.kt`
- Test: `engine/search/src/test/kotlin/net/cybercoretech/ghostdeck/search/GrouperTest.kt`

**Interfaces:**
- Consumes: Task 1 `SmartGroups`, `PurposeGroups`; Task 2 `GroupRules`, `RuleApp`; M3b `SearchSignals` (`apps[*].launches`, `usage[*].days`); `AppEntry`.
- Produces:
  ```kotlin
  enum class GroupKind { RULE, PURPOSE, USAGE }
  data class GroupMember(val entry: AppEntry, val auto: Boolean)   // auto = inferred, false = pinned by the user
  data class AppGroup(val id: String, val name: String, val kind: GroupKind, val members: List<GroupMember>, val error: RuleError? = null)
  object Grouper {
      const val USAGE_WINDOW_DAYS = 60
      fun group(apps: List<AppEntry>, capabilities: Map<AppKey, Set<String>>, choices: SmartGroups,
                signals: SearchSignals, usageAccess: Boolean, now: Long, zone: java.time.ZoneId): List<AppGroup>
      fun purposeOf(capabilities: Set<String>): String   // plan call 2, used by the install snackbar
  }
  ```
  - Output order: rule and purpose groups in `choices.order`, then the rest in default order (rule groups in creation order, then `PurposeGroups.IDS`), then usage groups `daily`, `weekly`, `rarely`, `never`.
  - Members are sorted by label with `sectionLetter` collation, case-blind.
  - Empty purpose and usage groups are dropped. An empty rule group is kept, so its editor stays reachable.
  - Default names: Social, Media, Games, Navigation, Work, Tools, Other, Daily, Weekly, Rarely, Never.

- [ ] **Step 1: Write failing tests**:
  - `purposeFollowsCapabilityOrder`: {games, social} → games; {maps, browser} → maps; {} → other.
  - `everyAppIsInExactlyOnePurposeGroup`: 50 random apps.
  - `pinBeatsInference`: an app inferred social and pinned to work appears only in work, with `auto=false`.
  - `excludeSendsToOther`.
  - `ruleGroupsAddWithoutRemoving`.
  - `brokenRuleIsAnEmptyGroupWithItsError`.
  - `renamedGroupUsesTheNewName`.
  - `userOrderComesFirst`.
  - `usageThresholds`: 14 used days in the last 28 → daily; 13 → weekly; 4 → weekly; 3 → rarely; one launch 59 days ago → rarely; 61 days ago → never.
  - `usageAccessDaysCountOnlyWhenOn`.
  - `onlyAppsPassedInAppear`: the caller filters hidden and locked apps; a pinned key that isn't in `apps` is not shown.
  - `emptyPurposeGroupsAreDropped`.
  - `groupingIsFastEnough`: 600 apps, 5 rule groups → under 50 ms on average over 20 runs. It runs on package or signal changes, not per keystroke, so this is a sanity bound.
- [ ] **Step 2: Run** `./gradlew :engine:search:test --tests '*GrouperTest'` → FAIL.
- [ ] **Step 3: Implement** `Grouper`. Parse each rule once per `group()` call.
- [ ] **Step 4: Run** the same command → PASS.
- [ ] **Step 5: Commit** `feat(search): Grouper: purpose, usage and rule groups with sticky overrides`.

### Task 4: Handoff in the engine

**Files:**
- Modify: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/QueryParser.kt`, `SearchEngine.kt`, `Results.kt`, `Explain.kt`
- Modify: `core/model/src/main/kotlin/net/cybercoretech/ghostdeck/model/SearchSignals.kt` (`recordQuery`)
- Test: `engine/search/src/test/kotlin/net/cybercoretech/ghostdeck/search/HandoffTest.kt`, `core/model/src/test/kotlin/net/cybercoretech/ghostdeck/model/SearchSignalsTest.kt`

**Interfaces:**
- Consumes: Task 1 `Action.Handoff`.
- Produces:
  ```kotlin
  // ParsedQuery gains:
  data class Handoff(val target: String, val text: String) : ParsedQuery   // "@" + target words + text; target may be ""
  // ResultKind gains HANDOFF
  data class HandoffTarget(val app: AppEntry, val processText: Boolean, val aliases: List<String> = emptyList())
  // SearchEngine.index gains: handoffTargets: List<HandoffTarget> = emptyList()
  object HandoffAliases { val KNOWN: Map<String, List<String>> }  // packageName -> aliases, plan call 5
  ```
  - Target resolution: drop the `@`. Try the longest run of 1–3 following words that, joined with or without spaces, equals an alias or the target's label (case-blind and accent-blind, via `Prepared`). If none equals one, prefix-match the first word against aliases and labels. The rest after one space is `text`, kept **exactly** (inner whitespace, newlines and emoji untouched).
  - Rows:
    - Title `Ask <label>`, subtitle the text, kind `HANDOFF`.
    - Action `Handoff(packageName, text, processText)`; with empty text the action is `OpenApp` and the subtitle is "type your message".
    - Handoff rows rank above every other row for an `@` query.
    - The web row is not added for `@` queries.
  - Why this? line for a handoff row: "Handoff: sends this text to <label>; nothing leaves until you tap".
  - `recordQuery` also ignores text whose first character is `@`.

- [ ] **Step 1: Write failing tests**:
  - `atClaudeMakesOneRow`: targets Claude, ChatGPT; `@claude what's up` → first row `Ask Claude`, action `Handoff("com.anthropic.claude", "what's up", …)`.
  - `aliasGptFindsChatGpt`.
  - `multiWordLabel`: target labelled "Le Chat"; `@le chat hi` and `@lechat hi` both → text "hi".
  - `prefixTarget`: `@cla hi` → Claude.
  - `handoffKeepsTextExactly`: text `"line1\n  line2 🚀"` and a 5,000-char string come back unchanged.
  - `bareAtListsTargets`: `@` → one row per target with `OpenApp`.
  - `emptyTextOpensTheApp`.
  - `unknownTargetFallsBackToNoRows`: `@zzz hi` → no HANDOFF rows and no web row.
  - `targetsOnlyFromIndex`: a hidden app isn't passed in, so it isn't found.
  - `SearchSignalsTest.handoffQueriesAreNeverKept`: `"@claude secret plan"` leaves `queries` unchanged.
  - `LatencyTest` stays green with 20 handoff targets added to its fixture.
- [ ] **Step 2: Run** `./gradlew :engine:search:test :core:model:test` → the new tests FAIL.
- [ ] **Step 3: Implement** the parser case, the indexing of targets (prepare labels and aliases once at index time) and the rows.
- [ ] **Step 4: Run** the same command → all PASS, `LatencyTest` included.
- [ ] **Step 5: Commit** `feat(search): AI Handoff: @target text hands text to an installed app`.

### Task 5: Handoff on Android

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/commandbar/HandoffProbe.kt`
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/commandbar/ActionRunner.kt`, `app/src/main/AndroidManifest.xml` (`<queries>`), `MainActivity.kt` (pass targets to `engine.index`), `GhostdeckApp.kt` (`handoffProbe`)
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/commandbar/HandoffProbeTest.kt`, `ActionRunnerTest.kt`

**Interfaces:**
- Consumes: Task 4 `HandoffTarget`, `HandoffAliases`; Task 1 `Action.Handoff`.
- Produces:
  ```kotlin
  class HandoffProbe(context: Context) {
      fun targets(apps: List<AppEntry>): List<HandoffTarget>  // personal profile only; minus Ghostdeck; cached per package, forget(pkg) on catalog change
      fun forget(packageName: String? = null)
  }
  ```
  - A target is any personal-profile catalog app with an activity for `ACTION_SEND` with type `text/plain`. `processText` is true when the app also resolves `ACTION_PROCESS_TEXT` with `text/plain`.
  - `ActionRunner` on `Handoff`:
    - With `processText`: `Intent(ACTION_PROCESS_TEXT).setType("text/plain").putExtra(EXTRA_PROCESS_TEXT, text).putExtra(EXTRA_PROCESS_TEXT_READONLY, true).setPackage(pkg)`.
    - Otherwise: `Intent(ACTION_SEND).setType("text/plain").putExtra(EXTRA_TEXT, text).setPackage(pkg)`.
    - Both use `FLAG_ACTIVITY_NEW_TASK`. `ActivityNotFoundException` returns `false`, as the other actions do.
  - Manifest `<queries>` gains `<intent><action android:name="android.intent.action.SEND"/><data android:mimeType="text/plain"/></intent>` and the same for `android.intent.action.PROCESS_TEXT`.

- [ ] **Step 1: Write failing tests**:
  - `HandoffProbeTest.sendTextAppsAreTargets`: Robolectric `ShadowPackageManager` adds a SEND text/plain activity for `com.anthropic.claude` → one target with aliases from `HandoffAliases`.
  - `processTextIsDetected`.
  - `workProfileAndSelfAreSkipped`.
  - `ActionRunnerTest.handoffUsesProcessTextWhenSupported`: the started intent has action PROCESS_TEXT, package, readonly extra.
  - `handoffFallsBackToSend`.
  - `handoffIntentCarriesTheWholeText`: 5,000 chars plus a newline.
  - `missingTargetReturnsFalse`.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*Handoff*' --tests '*ActionRunnerTest'` → FAIL.
- [ ] **Step 3: Implement** the probe, the runner case, the manifest queries and the wiring: `MainActivity` passes `container.handoffProbe.targets(searchable)` wherever it calls `engine.index`, and the catalog-change handler calls `forget(pkg)`.
- [ ] **Step 4: Run** the same command, then `./gradlew :app:testDebugUnitTest` → all PASS.
- [ ] **Step 5: Commit** `feat(commandbar): hand text to installed apps by package, no network`.

### Task 6: GROUPS view in the apps view

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/commandbar/GroupsView.kt`
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/commandbar/AppsView.kt` (the toggle), `CommandBar.kt`, `CommandBarDeps.kt`, `home/HomeScreen.kt`, `MainActivity.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/commandbar/GroupsViewTest.kt`

**Interfaces:**
- Consumes: Task 3 `AppGroup`, `GroupMember`, `GroupKind`.
- Produces:
  - `CommandBarDeps` gains `groups: StateFlow<List<AppGroup>> = MutableStateFlow(emptyList())` and `usageAccessOn: () -> Boolean = { false }`.
  - In `MainActivity`, `groups` is a flow that re-runs `Grouper.group` on `Dispatchers.Default`. It runs when the visible apps, the capabilities, `config.groups`, the signals flow or the Usage Access pref change, and never per keystroke.
  - `AppsView` header gains a segmented toggle `A-Z | GROUPS` (tags `apps-toggle-az`, `apps-toggle-groups`). The choice is remembered for the session (`rememberSaveable`). The letter strip shows only in A-Z.
  - `GroupsView(groups, env, grid, onLaunch, onLongPress: (AppEntry, AppGroup) -> Unit, onHeaderLongPress: (AppGroup) -> Unit, onNewGroup: () -> Unit)`:
    - A header per group (tag `group-header-<id>`, text uppercase name plus ` · auto` when any member is `auto`), tap to collapse, grid of members.
    - BY USE starts collapsed, with the subtitle "Only launches from Ghostdeck. Turn on Usage Access for more." while Usage Access is off.
    - A last row `+ NEW GROUP` (tag `group-new`).
    - TalkBack per tile: "<label>, app, in <group> (auto|yours)".

- [ ] **Step 1: Write failing tests**:
  - `GroupsViewTest.toggleSwitchesToGroups`.
  - `headersShowAutoOnlyWhenInferred`.
  - `tapHeaderCollapses`.
  - `byUseStartsCollapsedAndSaysWhatItCovers`: the text above appears when `usageAccessOn` is false and is gone when true.
  - `tileDescriptionSaysAutoOrYours`.
  - `launchFromGroupRunsTheApp`: reuses the drawer launch path, so the launch is recorded.
  - `letterStripHiddenInGroups`.
  - `fontScale200HoldsHeaders`: header text not clipped, at least 48 dp tall.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*GroupsViewTest'` → FAIL.
- [ ] **Step 3: Implement** the view and the wiring.
- [ ] **Step 4: Run** the same command, then the whole `:app:testDebugUnitTest` → all PASS.
- [ ] **Step 5: Commit** `feat(commandbar): A-Z | GROUPS toggle with purpose, rule and usage groups`.

### Task 7: Editing groups

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/commandbar/GroupEditorSheet.kt`
- Modify: `commandbar/GroupsView.kt`, `home/HomeScreen.kt` (`ItemMenu` rows, group header menu), `home/HomeViewModel.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/commandbar/GroupEditingTest.kt`

**Interfaces:**
- Consumes: Task 1 `SmartGroups` ops; Task 2 `GroupRules.parse`; Task 6 callbacks.
- Produces:
  - `HomeViewModel.updateGroups(f: (SmartGroups) -> SmartGroups)`: same shape as `updatePrefs`, persists the config.
  - App long-press in GROUPS view: the normal drawer menu plus:
    - A first line "In <group> (auto|yours)", not tappable.
    - `Move to group…` (tag `menu-move-group`): a picker of every purpose and rule group → `pin`.
    - `Remove from group` (tag `menu-remove-group`): for a purpose or rule group → `exclude`; not offered in usage groups.
  - Header long-press (purpose and rule groups): `Rename`, `Move up`, `Move down`, `Put on home` (Task 8). Rule groups also get `Edit rule` and `Delete`. Usage groups get only `Put on home`.
  - `GroupEditorSheet(initialName, initialRule, preview: (String) -> Int?, onSave, onDismiss)`:
    - Name field and rule field (mono).
    - A live line under the rule: "matches N apps", or the `RuleError` message with a caret at its position.
    - Save is disabled while the rule doesn't parse or the name is blank.
    - Tags `group-editor`, `group-editor-save`.
  - "Delete" asks once inside the sheet (no system dialog).

- [ ] **Step 1: Write failing tests**:
  - `GroupEditingTest.moveToGroupPinsAndTheAppMoves`.
  - `removeFromGroupSendsToOther`.
  - `renameShowsTheNewName`.
  - `moveUpReorders`.
  - `newGroupFromRuleAppearsWithItsApps`: rule `package^=org.` → the group lists the matching fixture apps.
  - `aBrokenRuleShowsItsErrorAndAnEmptyGroup`: Save disabled while broken. A broken rule already in the config (written by an older build) shows an empty group whose header menu offers Edit rule.
  - `deleteRuleGroupAsksThenRemoves`.
  - `usageGroupsOfferNoRemove`.
  - `overridesSurviveAReload`: the config is saved and reloaded through `ConfigStore`, and the same groups come back.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*GroupEditingTest'` → FAIL.
- [ ] **Step 3: Implement** the menu rows, the header menu, the sheet and `updateGroups`.
- [ ] **Step 4: Run** the same command, then the whole `:app:testDebugUnitTest` → all PASS.
- [ ] **Step 5: Commit** `feat(commandbar): pin, exclude, rename, reorder and rule groups, saved in the config`.

### Task 8: Smart Folders on home

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/SmartFolderSheet.kt`
- Modify: `home/AppIcon.kt` (tile, state, badges for `SmartFolderItem`), `home/HomeScreen.kt` (open, long-press menu), `home/HomeViewModel.kt` (`putGroupOnHome`)
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/SmartFolderTest.kt`

**Interfaces:**
- Consumes: Task 1 `SmartFolderItem`; Task 3 `AppGroup`; Task 6 `groups` flow (HomeScreen reads it through `CommandBarDeps.groups`).
- Produces:
  - `HomeViewModel.putGroupOnHome(groupId: String)`: places `SmartFolderItem(newId, groupId)` at `firstFreeCell()`. If the layout has no room it adds a page, the same as Add to home.
  - The tile looks like a folder tile: preview of the first members, name = group name, and a small `auto` dot when the group is inferred.
    - Badge count = sum of its members' badges.
    - Tap opens `SmartFolderSheet`: the members grid, tap launches, long-press opens the normal app menu.
    - The sheet has no "move out" (membership is the group's) and a footer link "Edit group" that opens the bar in GROUPS view.
  - Missing group id: the label is "Group removed" and the tile is dimmed; tap shows the sheet with that text and a Remove button. No visible members: the sheet says "No apps".
  - It updates live: a newly installed app that joins the group appears without reopening home.

- [ ] **Step 1: Write failing tests**:
  - `SmartFolderTest.putOnHomeAddsAFolderForTheGroup`.
  - `opensWithTheGroupsApps`.
  - `updatesWhenTheGroupChanges`: emit new groups → the sheet shows the new member.
  - `hiddenAppsNeverShow`.
  - `deletedGroupFolderSaysSoAndCanBeRemoved`.
  - `badgeSumsMembers`.
  - `tileHasOneTalkBackDescription`: "<name>, smart folder, N apps".
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*SmartFolderTest'` → FAIL.
- [ ] **Step 3: Implement**.
- [ ] **Step 4: Run** the same command, then the whole `:app:testDebugUnitTest` → all PASS.
- [ ] **Step 5: Commit** `feat(home): Smart Folders that follow a group live`.

### Task 9: New-install snackbar

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/InstallSnackbar.kt`
- Modify: `home/HomeViewModel.kt`, `home/HomeScreen.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/InstallSnackbarTest.kt`

**Interfaces:**
- Consumes: Task 3 `Grouper.purposeOf`; Task 1 `exclude`; the catalog events.
- Produces:
  - `HomeViewModel.newInstalls: SharedFlow<NewInstall>`, where `data class NewInstall(val entry: AppEntry, val groupId: String, val groupName: String)`.
    - Emitted only for a `PackageUpserted` whose package was in no earlier snapshot or upsert for that user since the process started, after the first snapshot for that user arrived.
    - Never emitted for `ProfileAvailability` or `PackagesUnavailable` returns, or for hidden apps.
  - Snackbar text: "<Label> installed → added to <Group>". Buttons `Undo` (→ `exclude(groupId, key)`) and `Put on home` (→ add an `AppItem` at the first free cell).
    - Tags `install-snackbar`, `install-undo`, `install-home`.
    - Shows for 6 s, polite live region. A newer install replaces an older one.

- [ ] **Step 1: Write failing tests**:
  - `InstallSnackbarTest.aNewPackageShowsTheSnackbar`.
  - `updatesAndProfileReturnsAreNotNewInstalls`: three cases: an upsert of a known package, profile availability returning, packages unavailable then back.
  - `undoExcludesFromTheGroup`.
  - `putOnHomeAddsTheApp`.
  - `newerInstallReplacesOlder`.
  - `hiddenInstallIsSilent`.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*InstallSnackbarTest'` → FAIL.
- [ ] **Step 3: Implement**.
- [ ] **Step 4: Run** the same command, then the whole `:app:testDebugUnitTest` → all PASS.
- [ ] **Step 5: Commit** `feat(home): "installed → added to group" snackbar with Undo and Put on home`.

### Task 10: Terminal stream and textures

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/ui/theme/Textures.kt`
- Modify: `commandbar/WhyThisSheet.kt` (stream), `commandbar/CommandBar.kt` (texture on the panel), `settings/SettingsScreen.kt` (Appearance row "Textures")
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/commandbar/TerminalStreamTest.kt`, `app/src/test/kotlin/net/cybercoretech/ghostdeck/ui/theme/TexturesTest.kt`

**Interfaces:**
- Consumes: Task 1 `Prefs.textures`; `LocalMotionPolicy` (`reduceMotion`, `powerSave`).
- Produces:
  ```kotlin
  enum class TextureMode { SHADER, STATIC, NONE }
  fun textureMode(sdk: Int, pref: String, reduceMotion: Boolean, powerSave: Boolean): TextureMode
  // "off" → NONE; powerSave or reduceMotion → STATIC only if pref == "on", else NONE; sdk >= 33 → SHADER; else STATIC
  fun streamDelayMs(lines: Int): Long        // min(80, 600 / lines); 0 for lines <= 1
  @Composable fun Modifier.terminalTexture(mode: TextureMode, subtle: Boolean,
      shaderFactory: () -> Any? = ::defaultScanlineShader): Modifier
  ```
  - SHADER: an AGSL `RuntimeShader` with scanlines plus a soft glow at the accent colour. Applied with `graphicsLayer { renderEffect = … }` or `drawWithCache` + `ShaderBrush`. The glow plays **once** for ≤ 600 ms when the bar opens; after that the scanlines are static.
  - STATIC: 1 px lines every 3 px at 4% alpha ("subtle") or 7% ("on"), drawn once with `drawWithCache`.
  - Any exception from the shader factory or from building the effect → STATIC, logged once with no text.
  - Stream: Why this? lines appear one at a time, `streamDelayMs(n)` apart. With `reduceMotion` or `powerSave` all lines show at once.
  - Appearance gains one row, "Textures: On / Subtle / Off" (tag `settings-textures`).

- [ ] **Step 1: Write failing tests**:
  - `TexturesTest.modeTable`: every combination of sdk 30/33, pref on/subtle/off, reduceMotion, powerSave against the rule above.
  - `streamDelayCapsAt600Total`: 3 lines → 80; 12 lines → 50; 1 line → 0.
  - `aShaderThatThrowsFallsBackToStatic`: `shaderFactory = { error("boom") }` → the composable still draws, and a semantics probe reports STATIC.
  - `TerminalStreamTest.linesStreamInWithMotionOn`: `mainClock.autoAdvance = false`, a fake policy with reduceMotion=false; after 0 ms one line shows, after `streamDelayMs` × 2 three show.
  - `reduceMotionShowsAllAtOnce`.
  - `texturesRowCyclesThePref`.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*TexturesTest' --tests '*TerminalStreamTest'` → FAIL.
- [ ] **Step 3: Implement**. Gate the AGSL code behind `Build.VERSION.SDK_INT >= 33` (`@RequiresApi(33)`). Lint must stay clean.
- [ ] **Step 4: Run** the same command, then the whole `:app:testDebugUnitTest` → all PASS.
- [ ] **Step 5: Commit** `feat(ui): Terminal stream for Why this? and scanline textures (AGSL on 33+, static below)`.

### Task 11: Polish: the M3b deferred minors

**Files:**
- Modify: `home/HomeScreen.kt` or `ItemMenu` (menu surface alpha), `engine/search/.../SearchEngine.kt` (self row), `settings/SearchKnowsPage.kt` (Usage Access row)
- Test: `HomeCommandBarTest`, `SearchEngineTest`, `SearchSettingsTest`

**Interfaces:**
- Consumes: nothing new.
- Produces three fixes, each pinned by a test:
  1. The item menu over bar results is opaque (`alpha = 1f`, like the M3b WhyThisSheet ruling). Test `itemMenuOverTheBarIsOpaque` asserts the surface's alpha semantics or the tag `menu-opaque`.
  2. The engine ranks the Ghostdeck app row below "Ghostdeck settings". `SearchEngine.index` gains `selfPackage: String? = null`; that app's row gets a 0.5 factor. Test `selfAppRanksBelowItsSettings`: query "ghostdeck" → SETTING row before the APP row.
  3. When Usage Access is on but not allowed, a tap opens the system Usage Access screen (it does not switch the toggle off), as the subtitle says. Test `usageAccessOnButNotAllowedOpensTheScreen`.

- [ ] **Step 1: Write the three failing tests.**
- [ ] **Step 2: Run** `./gradlew :engine:search:test :app:testDebugUnitTest --tests '*HomeCommandBarTest' --tests '*SearchSettingsTest'` → the three FAIL.
- [ ] **Step 3: Implement** the three fixes.
- [ ] **Step 4: Run** the same command → PASS.
- [ ] **Step 5: Commit** `fix: opaque item menu over the bar, self row below its settings, Usage Access row opens the screen`.

### Task 12: Gate, device pass, docs, PR

**Files:**
- Modify: `README.md` (status: M3b merged, M3c in review; an M3c list; screenshots `docs/screenshots/command-bar-groups.png`, `smart-folder.png`, `handoff.png`)
- Outside the repo, not committed: `~/Wiki/src/tools/ghostdeck.md`, `~/Vaults/blackbox-notes/Projects/Ghostdeck.md`, local `AGENT_HANDOFF.md`

- [ ] **Step 1: Gate.**
  - Run `bash tools/test-*.sh`, then `export ANDROID_HOME=~/android && ./gradlew assembleDebug testDebugUnitTest lint assembleRelease`, then the privacy gates (`tools/privacy-gate.sh` on the release APK, debug APK, mapping and both classpaths).
  - Expected: every command exits 0, `LatencyTest` p95 < 16 ms, and no `INTERNET` in either APK.
- [ ] **Step 2: Device pass** on 6169efb3 (ask the owner to unlock it; `install -r` the debug APK; lock to portrait for the pass). Check each item and take screenshots with no personal data:
  - GROUPS toggle; an auto header; collapse; BY USE wording.
  - Move to group, then Remove; a rule group `package^=com.google` with live count and error caret.
  - Put a group on home → Smart Folder opens, then delete the group → "Group removed".
  - `@claude hello there` / `@gpt` / `@gemini` → the app opens with the text in its input. **Do not send it.** Back out. Note which used PROCESS_TEXT.
  - Install snackbar: `adb -s 6169efb3 install -r` a small already-built APK the owner approves. **Ask before installing anything new.** If not approved, rely on the unit tests and say so.
  - The Why this? stream with animations on; Textures Off/Subtle/On (static path, API 30).
  - The three polish fixes.
  - Ask the owner whether an API 33+ device may be used for the AGSL check. Without one, report the shader path as unit-tested only.
  - Restore: animator 1.0, stay-awake off, auto-rotate on, Textures back to Subtle, test groups and Smart Folder removed.
- [ ] **Step 3: Docs.** README, Wiki, vault note and AGENT_HANDOFF with the M3c features, test totals and screenshots. Commit `docs: M3c groups, handoff and polish`.
- [ ] **Step 4: Push and PR.** `git push -u origin feat/m3c-groups-handoff` (new branch, no force). Then run `env -u GITHUB_TOKEN gh pr create` with the title "M3c: groups, handoff and polish" and a What / Why / How verified body ending with the attribution lines. Wait for CI `check` to pass. **Do not merge**: the owner merges.
