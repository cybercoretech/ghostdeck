# M3a: Search Engine + Command Bar Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Swipe up on home opens a Terminal Ghost Command Bar that finds apps and shortcuts with typos, does sums, unit conversions, timers, alarms, settings and web-search handoff, ranks by Ghostdeck's own launch log, and shows Recent + the A-Z apps view when nothing is typed.

**Architecture:** A new pure-Kotlin `:engine:search` module (L2) holds the matcher, the query parser, calculator, units, the search engine and the frecency scorer, all JVM-tested. `:core:model` gains the shared `Action` type and the `SearchSignals` data; `:core:data` gains `SignalsStore`. `:app` adds Android adapters (recording launcher, shortcut index, `ActionRunner`) and the `commandbar/` UI, which replaces the drawer overlay and reuses its grid as `AppsView`.

**Tech Stack:** Kotlin 2 / JVM 17, Jetpack Compose (BOM 2025.10.00), kotlinx-serialization, coroutines, JUnit4 + Robolectric 4.16.1. No new third-party dependencies.

**Spec:** `docs/superpowers/specs/2026-12-18-ghostdeck-m3-command-bar-design.md` (parent: `docs/superpowers/specs/2026-11-07-ghostdeck-mvp-design.md`)

## Global Constraints

- The core APK has **no `android.permission.INTERNET`**; `tools/privacy-gate.sh` and the APK/mapping/gradle privacy gates must pass unchanged.
- The only new permission in M3a is `com.android.alarm.permission.SET_ALARM` (normal, no prompt). No permission is requested up front.
- `:engine:search` has **no Android imports** (plain `org.jetbrains.kotlin.jvm` module, `jvmToolchain(17)`), like `:core:model`.
- Keystroke → results **< 16 ms** (design §3 Goal 1, parent §13).
- Hidden apps and apps of unavailable (locked/paused) profiles never appear in the bar: not in Recent, the apps view or results, and neither do their shortcuts (design §5.5).
- Learned signals live in `filesDir/signals/search-signals.json`, never in the config export, never on the clipboard (design §5.7).
- Frecency half-life is **7 days** (parent §8.3).
- Touch targets ≥ 48 dp; one merged TalkBack description per row; 200% font scale holds (parent §13).
- Terminal surfaces use `GhostdeckFonts.mono` (JetBrains Mono), the `❯` prompt, a ~92% opaque panel with an accent hairline (parent §2b.1).
- Robolectric UI tests disable animations with `RobolectricMotion.disableAnimations(ctx)`.
- Work on `feat/m3a-command-bar`, cut from `main` **after** the design + plan PR (`docs/m3-command-bar-design`) merges. Commits end with the line `Project contributor` (AGENTS.md). Check `git config user.email` is the noreply address before the first commit.
- Device checks use only the 9198S tablet: `adb -s 6169efb3`. Never the owner's phone. Restore animator scale and stay-on afterwards.
- **Plan-level note:** the dock search pill moves to M3b, where its settings toggle lives (design §5.9); M3a opens the bar by swipe-up and the hardware keyboard only. App-category aliases (design §5.5) also arrive in M3b with the lexicon.

## Review Focus

1. **A recent app that has since been uninstalled, hidden or locked** must vanish from Recent and results, not show a dead tile or crash on tap. → Task 8 `recentSkipsAppsNotInTheIndex`, Task 6 `hiddenAndUnavailableAppsAndTheirShortcutsStayOut`.
2. **A corrupt or truncated `search-signals.json`** (killed mid-write, hand edit) starts fresh with an empty history and keeps the bad file aside, never a crash loop. → Task 8 `corruptSignalsFileLoadsEmptyAndMovesAside`.
3. **A German or French phone** must still show `8.04672 km`, not `8,04672`, and must not mis-parse `5.5 km`. → Task 3 `formattingIgnoresTheDefaultLocale`.
4. **Odd queries**: only spaces, emoji, a 300-character paste, RTL text, a lone operator `*`. They give no crash, no calculator row and an answer within the time budget. → Task 1 `oddQueriesNeverThrow`, Task 3 `notAnExpressionReturnsNull`.
5. **Typing faster than the engine answers** must show results for the latest text, never stale results for an earlier prefix. → Task 11 `latestQueryWinsOverASlowerEarlierOne`.

---

### Task 1: `:engine:search` module, normalisation and the matcher

**Files:**
- Create: `engine/search/build.gradle.kts` (copy `interaction/home/build.gradle.kts`: kotlin jvm, `api(project(":core:model"))`, junit)
- Modify: `settings.gradle.kts` (add `":engine:search"` to `include(...)`), `app/build.gradle.kts` (add `implementation(project(":engine:search"))`)
- Create: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/Normalize.kt`, `.../search/Matcher.kt`
- Test: `engine/search/src/test/kotlin/net/cybercoretech/ghostdeck/search/MatcherTest.kt`

**Interfaces:**
- Produces: `fun normalize(text: String): String` (lowercase, NFD accents stripped, whitespace collapsed and trimmed); `enum class MatchKind { EXACT, PREFIX, WORD_PREFIX, INITIALS, SUBSEQUENCE, TYPO }`; `data class Match(val quality: Double, val kind: MatchKind, val matched: String)`; `object Matcher { fun match(query: String, label: String, aliases: List<String> = emptyList()): Match? }`.
- Quality bands (pinned, so later scoring can rely on them): EXACT `1.0`; PREFIX `0.90..0.99` (higher when the query covers more of the label); WORD_PREFIX `0.80..0.89`; INITIALS `0.75`; SUBSEQUENCE `0.40..0.74` (fzf-style: word-start bonus, gap penalty); TYPO `0.20..0.39` (Task 2). A match through an alias scores its band × `0.9` and sets `matched` to the alias.

- [ ] **Step 1: Write failing tests** in `MatcherTest.kt`:
  - `normalizeFoldsCaseAccentsAndSpace`: `normalize("  Émile  Zola ") == "emile zola"`
  - `exactBeatsPrefixBeatsWordPrefix`: for label `"Signal"`: `match("signal")!!.kind == EXACT`, `match("sig")!!.kind == PREFIX`; `match("maps", "Google Maps")!!.kind == WORD_PREFIX`; and the qualities are strictly ordered EXACT > PREFIX > WORD_PREFIX
  - `initialsMatch`: `match("gm", "Google Maps")!!.kind == INITIALS`, quality `0.75`
  - `subsequenceMatchScoresInBand`: `match("sgnl", "Signal")!!.kind == SUBSEQUENCE` with quality in `0.40..0.74`
  - `accentBlind`: `match("emile", "Émile")!!.kind == EXACT`
  - `aliasMatchesAreDiscounted`: `match("camera", "Pixel Camera X", aliases = listOf("googlecamera"))` is WORD_PREFIX on the label (not the alias); `match("googlecam", "Cam", aliases = listOf("googlecamera"))!!.matched == "googlecamera"` with quality ≤ `0.99 * 0.9`
  - `noMatchIsNull`: `match("zzz", "Signal") == null`; `match("", "Signal") == null`
  - `oddQueriesNeverThrow`: for `"   "`, `"🙂🙂"`, `"*"`, `"שלום"`, and `"a".repeat(300)`, `match(q, "Signal")` returns without throwing (null is fine)
- [ ] **Step 2: Run** `./gradlew :engine:search:test --tests '*MatcherTest*'` → FAIL (module/classes missing).
- [ ] **Step 3: Implement** the module files, `normalize` (reuse the NFD + `NON_SPACING_MARK` approach from `AppDrawer.sectionLetter`) and `Matcher.match` (no typo fallback yet; it returns null where Task 2 will add TYPO).
- [ ] **Step 4: Run** the test → PASS. Run `./gradlew :app:assembleDebug` → BUILD SUCCESSFUL (the new module wires in).
- [ ] **Step 5: Commit** `feat(search): engine module with normalisation and the fuzzy matcher`.

### Task 2: Typo tolerance

**Files:**
- Create: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/Typo.kt`
- Modify: `.../search/Matcher.kt` (fall back to typo matching when nothing else matched)
- Test: `engine/search/src/test/kotlin/net/cybercoretech/ghostdeck/search/TypoTest.kt`

**Interfaces:**
- Consumes: `Matcher`, `MatchKind.TYPO` (Task 1).
- Produces: `internal fun keyCost(a: Char, b: Char): Double` (`0.5` for QWERTY neighbours including diagonals, else `1.0`); `internal fun damerau(a: String, b: String): Double` (optimal-string-alignment distance: insert/delete `1.0`, substitute `keyCost`, adjacent transposition `1.0`).
- Rule (design §5.5): compare each query token against each label token **and** the label with spaces removed. Allowed distance ≤ `1.0` for tokens of ≤ 4 chars, ≤ `2.0` for longer ones. Quality = `0.39 - 0.19 * (distance / allowed)`, so it stays in `0.20..0.39`.

- [ ] **Step 1: Write failing tests**: `keyCostAdjacentIsHalf` (`keyCost('s','d') == 0.5`, `keyCost('q','p') == 1.0`); `damerauCountsTransposition` (`damerau("sigal","signal") == 1.0`, `damerau("singal","signal") == 1.0`); `typosFindTheApp` (`Matcher.match("spotfy","Spotify")!!.kind == TYPO`, same for `"whtsapp"`/`"WhatsApp"` and `"sptfy"`/`"Spotify"`); `shortTokensAllowOnlyOneEdit` (`match("cxt","Calendar") == null`, `match("cst","Cat")?.kind == TYPO`); `typoNeverOutranksARealMatch` (for label `"Maps"`, quality of `match("map")` > quality of `match("mapz")`).
- [ ] **Step 2: Run** `./gradlew :engine:search:test --tests '*TypoTest*'` → FAIL.
- [ ] **Step 3: Implement** `Typo.kt` and the fallback in `Matcher.match`.
- [ ] **Step 4: Run** `./gradlew :engine:search:test` → all PASS (Task 1's tests included).
- [ ] **Step 5: Commit** `feat(search): typo tolerance with keyboard-adjacent edits`.

### Task 3: Calculator

**Files:**
- Create: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/Calculator.kt`, `.../search/NumberFormat.kt`
- Test: `engine/search/src/test/kotlin/net/cybercoretech/ghostdeck/search/CalculatorTest.kt`

**Interfaces:**
- Produces: `object Calculator { fun evaluate(text: String): Double? }`, which returns null when the text isn't an expression or has no finite result; `fun formatNumber(value: Double): String` (at most 10 significant digits, no trailing zeros, `.` as the decimal mark whatever the locale, `-0` shown as `0`).
- Grammar (recursive descent, design §5.6): `+ - * /`, `^` (right-associative, binds tighter than unary minus, so `-3^2 == -9`), parentheses, postfix `%` = ÷100, `x% of y` = x/100·y, functions `sqrt abs round ln log` (log = base 10), constants `pi e`, `×` and `÷` accepted as `*` `/`. Text with no operator and no function call (`"42"`, `"pi"`, `"spotify"`) is **not** an expression → null.

- [ ] **Step 1: Write failing tests**: `basicArithmetic` (`evaluate("14*23") == 322.0`, `evaluate("2+3*4") == 14.0`, `evaluate("(1+2)*3") == 9.0`, `evaluate("2^10") == 1024.0`, `evaluate("-3^2") == -9.0`); `percentages` (`evaluate("20% of 85") == 17.0`, `evaluate("50%") == 0.5`); `functionsAndConstants` (`formatNumber(evaluate("sqrt(2)")!!) == "1.414213562"`, `evaluate("round(2.5)") == 3.0`, `evaluate("log(1000)") == 3.0`, `evaluate("2*pi")` ≈ `6.283185307`); `notAnExpressionReturnsNull` (`"42"`, `"pi"`, `"spotify"`, `"*"`, `"2+"`, `"10/0"`, `"sqrt(-1)"`, `"(1+2"`, `""` all null); `formattingIgnoresTheDefaultLocale` (set `Locale.setDefault(Locale.GERMANY)` in the test, restored in `finally`: `formatNumber(8.04672) == "8.04672"`, `evaluate("5.5*2") == 11.0`); `formatTrimsZeros` (`formatNumber(322.0) == "322"`, `formatNumber(1e21) == "1e21"`, `formatNumber(-0.0) == "0"`).
- [ ] **Step 2: Run** `./gradlew :engine:search:test --tests '*CalculatorTest*'` → FAIL.
- [ ] **Step 3: Implement** the parser and `formatNumber` (use `BigDecimal(value).round(MathContext(10)).stripTrailingZeros().toPlainString()`, switching to `e` notation when the exponent is ≥ 21 or ≤ -7).
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `feat(search): local calculator`.

### Task 4: Unit conversion

**Files:**
- Create: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/Units.kt`
- Test: `engine/search/src/test/kotlin/net/cybercoretech/ghostdeck/search/UnitsTest.kt`

**Interfaces:**
- Consumes: `formatNumber` (Task 3).
- Produces: `enum class Dimension { LENGTH, MASS, TEMPERATURE, VOLUME, SPEED, AREA, TIME, DATA }`; `data class UnitDef(val symbol: String, val names: List<String>, val dimension: Dimension, val toBase: (Double) -> Double, val fromBase: (Double) -> Double)`; `data class Conversion(val amount: Double, val from: UnitDef, val to: UnitDef, val result: Double)`; `object Units { fun convert(text: String): Conversion? }`.
- Accepts `<number> <unit> (in|to|as) <unit>`, with or without a space between the number and the unit (`72f in c`). The unit table is the builder's within these dimensions; DATA has SI (`kB MB GB TB`, ×1000) **and** IEC (`KiB MiB GiB TiB`, ×1024). **No currency.**

- [ ] **Step 1: Write failing tests**: `distance` (`convert("5 mi in km")!!.result` ≈ `8.04672` within 1e-9); `temperature` (`convert("72f in c")!!.result` ≈ `22.2222222`, `convert("100 c to f")!!.result` ≈ `212.0`); `dataSiVsIec` (`convert("1 GiB in MB")!!.result` ≈ `1073.741824`, `convert("1 GB in MiB")!!.result` ≈ `953.6743164`); `speedAndMass` (`convert("100 km/h in mph")!!.result` ≈ `62.13711922`, `convert("1 kg in lb")!!.result` ≈ `2.204622622`); `mismatchedOrUnknownIsNull` (`"5 mi in kg"`, `"5 usd in eur"`, `"mi in km"`, `"5 mi"` all null).
- [ ] **Step 2: Run** `./gradlew :engine:search:test --tests '*UnitsTest*'` → FAIL.
- [ ] **Step 3: Implement** the table and parser.
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `feat(search): unit conversion without currency`.

### Task 5: Query parser and verb hints

**Files:**
- Create: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/QueryParser.kt`
- Test: `engine/search/src/test/kotlin/net/cybercoretech/ghostdeck/search/QueryParserTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  sealed interface ParsedQuery {
      data class FreeText(val text: String) : ParsedQuery
      data class Timer(val seconds: Int, val text: String) : ParsedQuery
      data class Alarm(val hour: Int, val minute: Int, val text: String) : ParsedQuery
      data class Web(val text: String) : ParsedQuery
      data class Calc(val text: String) : ParsedQuery          // "=" prefix forces the calculator
      data class Reserved(val verb: String, val milestone: String) : ParsedQuery
      data object AppsView : ParsedQuery                        // "apps"
  }
  object QueryParser { fun parse(raw: String): ParsedQuery; fun hint(raw: String): String? }
  ```
- `hint` returns the missing **suffix** of the one built-in verb the text is a prefix of (`"tim"` → `"er "`), or null when there are none or several.

- [ ] **Step 1: Write failing tests**: `timers` (`parse("timer 10m") == Timer(600, …)`, `"timer 1h30m"` → 5400, `"timer 90s"` → 90, `"timer 10"` → 600 (a bare number means minutes), `"timer"` → `FreeText("timer")`); `alarms` (`"alarm 6:30"` → `Alarm(6,30,…)`, `"alarm 18:05"` → (18,5), `"alarm 6:30pm"` → (18,30), `"alarm 12am"` → (0,0), `"alarm 25:00"` → `FreeText`); `webAndCalc` (`parse("?best ramen") == Web("best ramen")`, `parse("?") == FreeText("?")`, `parse("= 2+2") == Calc("2+2")`); `reservedVerbs` (`parse("deck car") == Reserved("deck","M4")`, same for `pin`, `unpin`, `why`); `appsVerb` (`parse("apps") == AppsView`); `everythingElseIsFreeText` (`parse("  Signal ") == FreeText("Signal")`); `hints` (`hint("tim") == "er "`, `hint("al") == "arm "`, `hint("a") == null` because `alarm` and `apps` share it, `hint("de") == null` because reserved verbs get no hints, `hint("timer 5") == null`).
- [ ] **Step 2: Run** `./gradlew :engine:search:test --tests '*QueryParserTest*'` → FAIL.
- [ ] **Step 3: Implement** `QueryParser` (verbs are case-insensitive; `text` keeps the user's original text for display).
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `feat(search): query grammar, reserved verbs and hints`.

### Task 6: `Action` type, result types and the search engine over apps and shortcuts

**Files:**
- Create: `core/model/src/main/kotlin/net/cybercoretech/ghostdeck/model/Action.kt`
- Create: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/Results.kt`, `.../search/SearchEngine.kt`, `.../search/Aliases.kt`
- Test: `core/model/src/test/kotlin/net/cybercoretech/ghostdeck/model/ActionTest.kt`, `engine/search/src/test/kotlin/net/cybercoretech/ghostdeck/search/SearchEngineTest.kt`, `.../search/LatencyTest.kt`

**Interfaces:**
- Consumes: `Matcher` (Tasks 1–2), `QueryParser` (Task 5), `AppEntry`/`ProfileKind` (`net.cybercoretech.ghostdeck.catalog`), `ItemAction` family (`model/Items.kt`).
- Produces in `:core:model`:
  ```kotlin
  sealed interface Action
  data class OpenApp(val app: AppKey) : Action
  data class OpenShortcut(val packageName: String, val shortcutId: String, val userSerial: Long, val label: String) : Action
  data class SetTimer(val seconds: Int) : Action
  data class SetAlarm(val hour: Int, val minute: Int) : Action
  data class OpenSettings(val target: SettingsTarget) : Action
  data class WebSearch(val text: String) : Action
  data class CopyText(val text: String) : Action
  enum class SettingsTarget { INTERNET_PANEL, WIFI_PANEL, VOLUME_PANEL, NFC_PANEL, BLUETOOTH, BATTERY, DND, DISPLAY, SOUND, LOCATION, APPS, STORAGE, GHOSTDECK }
  fun ItemAction.toAction(): Action?   // LaunchApp → OpenApp, LaunchShortcut → OpenShortcut (label = shortcutId), ShowShortcuts → null
  ```
- Produces in `:engine:search`:
  ```kotlin
  enum class ResultKind { APP, SHORTCUT, CALC, UNIT, TIMER, ALARM, SETTING, WEB, NOTICE }
  data class Reason(val label: String, val detail: String, val factor: Double)
  data class SearchResult(val id: String, val title: String, val subtitle: String?, val kind: ResultKind,
                          val action: Action?, val app: AppEntry?, val score: Double, val reasons: List<Reason>)
  data class SearchShortcut(val packageName: String, val id: String, val label: String, val userSerial: Long)
  data class SearchContext(val nowMillis: Long, val signals: SearchSignals = SearchSignals(),
                           val learning: Boolean = true, val webSearchAvailable: Boolean = true)
  fun interface ResultScorer { fun factor(result: SearchResult, ctx: SearchContext): Reason? }  // null = neutral
  class SearchEngine(private val scorers: List<ResultScorer> = emptyList()) {
      fun index(apps: List<AppEntry>, shortcuts: List<SearchShortcut>)
      fun search(raw: String, ctx: SearchContext): List<SearchResult>   // at most MAX_RESULTS = 12
  }
  internal fun aliasesFor(key: AppKey): List<String>   // package segments minus com/org/net/android/app/apps
  ```
  `SearchSignals` is defined in Task 8. In this task, create it as `@Serializable data class SearchSignals(val schema: Int = 1, val apps: Map<String, AppSignal> = emptyMap())` with `@Serializable data class AppSignal(val launches: List<Long> = emptyList())` in `core/model/.../model/SearchSignals.kt`, so `SearchContext` compiles. Task 8 adds behaviour.
- Scoring: `score = match.quality × Π(scorer factors)`, sorted by score descending, ties by label. When `ctx.learning` is false, scorers are skipped. Callers pass only visible, non-hidden apps to `index`. The engine keeps a shortcut only when an indexed app has the same `packageName` + `userSerial`. A shortcut's subtitle is the app's label. A work or private app's subtitle says "Work" or "Private". The index is rebuilt in `index`, never in `search`.

- [ ] **Step 1: Write failing tests**:
  - `ActionTest.itemActionsMap`: `LaunchApp(k).toAction() == OpenApp(k)`, `ShowShortcuts.toAction() == null`
  - `SearchEngineTest.findsAppsByPrefixInitialsAndTypo`: index `Signal`, `Google Maps`, `Spotify`; `search("sig")` first result title `"Signal"`, kind `APP`, action `OpenApp(signal.key)`; `search("gm")` first `"Google Maps"`; `search("spotfy")` first `"Spotify"`
  - `packageSegmentsAreAliases`: app label `"Camera"`, key package `com.google.android.GoogleCamera`: `search("googlecamera")` finds it
  - `shortcutsAreFoundAndLabelledWithTheirApp`: shortcut `"New message"` of Signal: `search("new mes")` gives kind `SHORTCUT`, subtitle `"Signal"`, action `OpenShortcut(…)`
  - `hiddenAndUnavailableAppsAndTheirShortcutsStayOut`: index without app X but with a shortcut for X: `search` for X's label and for its shortcut label both return nothing of kind APP/SHORTCUT
  - `profilesAreSaidInTheSubtitle`: a WORK `Gmail` and a PERSONAL `Gmail` both appear; the work one's subtitle is `"Work"`
  - `scorersMultiplyAndExplain`: a scorer returning `Reason("test","",2.0)` for Spotify makes it outrank an equal match, and its reasons contain that reason; with `learning = false` the order is the plain match order
  - `resultsAreCapped`: 40 apps starting with "a": `search("a").size == 12`
  - `LatencyTest.keystrokeStaysUnderBudget`: index 600 synthetic apps + 3,000 shortcuts; warm up 50 queries, then time 200 single-keystroke queries from a fixed list; p95 < 16 ms (print the p50/p95 to stdout for the PR)
- [ ] **Step 2: Run** `./gradlew :core:model:test --tests '*ActionTest*' :engine:search:test --tests '*SearchEngineTest*' --tests '*LatencyTest*'` → FAIL.
- [ ] **Step 3: Implement** `Action.kt`, `SearchSignals.kt` (data only), `Results.kt`, `Aliases.kt`, `SearchEngine` (only FreeText goes through apps/shortcuts here; the other `ParsedQuery` cases return nothing until Task 7).
- [ ] **Step 4: Run** → PASS; `./gradlew :core:model:test :engine:search:test` all green.
- [ ] **Step 5: Commit** `feat(search): Action type and the engine over apps and shortcuts`.

### Task 7: Command results: calculator, units, timers, alarms, settings, web, reserved verbs

**Files:**
- Create: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/CommandResults.kt`, `.../search/SettingsKeywords.kt`
- Modify: `.../search/SearchEngine.kt`
- Test: `engine/search/src/test/kotlin/net/cybercoretech/ghostdeck/search/CommandResultsTest.kt`

**Interfaces:**
- Consumes: `Calculator`, `formatNumber`, `Units`, `QueryParser`, `ParsedQuery`, `SearchResult`, `Action` (Tasks 3–6).
- Produces: `internal fun commandResults(parsed: ParsedQuery, ctx: SearchContext): List<SearchResult>`; `internal val SETTINGS_KEYWORDS: Map<SettingsTarget, List<String>>` (at least `wifi`, `internet`, `volume`, `nfc`, `bluetooth`, `battery`, `dnd`/`do not disturb`, `display`/`brightness`, `sound`, `location`/`gps`, `apps`, `storage`, `ghostdeck`/`launcher settings`).
- Ordering (design §5.6): a parsed command (Timer, Alarm, Calc, a successful calculator or unit result for FreeText) comes **first** with score `2.0`. A `Reserved` verb gives one NOTICE row first (title `"Comes with Context Decks (M4)"`, action null) and no fuzzy results. Settings rows come from `Matcher` over the keywords, scored like apps. The WEB row (`Search web for "…"`, `WebSearch(text)`) always comes **last**, only when `ctx.webSearchAvailable`, only for non-blank FreeText or `Web`. `?text` gives only the WEB row.

- [ ] **Step 1: Write failing tests**: `expressionGivesACalcRowFirst` (`search("14*23")[0]` has kind CALC, title `"= 322"`, action `CopyText("322")`); `unitsGiveAUnitRow` (`search("5 mi in km")[0]` has title `"8.04672 km"`, action `CopyText("8.04672")`); `timerAndAlarmRows` (`search("timer 10m")[0].action == SetTimer(600)`, title `"Timer 10 min"`; `search("alarm 6:30")[0].action == SetAlarm(6,30)`, title `"Alarm 06:30"`); `settingsByKeyword` (`search("bluet")` contains a SETTING row with `OpenSettings(BLUETOOTH)`); `webRowIsLastAndOptional` (`search("ramen").last().kind == WEB`; with `webSearchAvailable = false` no WEB row; `search("   ")` has no WEB row); `questionMarkIsOnlyWeb` (`search("?ramen")` is exactly one WEB row); `reservedVerbsShowANotice` (`search("deck car")` is one NOTICE row whose title mentions `M4`); `appsStillShowUnderACommand` (index an app named `"Timer Pro"`: `search("timer 10m")` has the TIMER row first and `"Timer Pro"` after it).
- [ ] **Step 2: Run** `./gradlew :engine:search:test --tests '*CommandResultsTest*'` → FAIL.
- [ ] **Step 3: Implement** `commandResults`, the keyword table, and the merge in `SearchEngine.search` (commands first, then ranked apps/shortcuts/settings, then WEB; cap 12 with the WEB row kept).
- [ ] **Step 4: Run** `./gradlew :engine:search:test` → all PASS (including `LatencyTest`).
- [ ] **Step 5: Commit** `feat(search): calculator, units, timers, alarms, settings and web rows`.

### Task 8: Launch signals, frecency and Recent

**Files:**
- Modify: `core/model/src/main/kotlin/net/cybercoretech/ghostdeck/model/SearchSignals.kt`
- Create: `core/data/src/main/kotlin/net/cybercoretech/ghostdeck/data/SignalsStore.kt`
- Create: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/Frecency.kt`
- Modify: `.../search/SearchEngine.kt` (add `recent`)
- Test: `core/model/src/test/.../model/SearchSignalsTest.kt`, `core/data/src/test/kotlin/net/cybercoretech/ghostdeck/data/SignalsStoreTest.kt`, `engine/search/src/test/.../search/FrecencyTest.kt`

**Interfaces:**
- Consumes: `SearchSignals`, `AppSignal` (Task 6), `SearchEngine`, `ResultScorer` (Task 6).
- Produces:
  ```kotlin
  fun signalKey(key: AppKey): String                      // "pkg/class/userSerial"
  fun SearchSignals.recordLaunch(key: AppKey, now: Long): SearchSignals   // keeps the newest 50 launches per app, at most 500 apps (drops the least frecent)
  const val FRECENCY_HALF_LIFE_MS: Long = 7L * 24 * 60 * 60 * 1000
  fun frecency(launches: List<Long>, now: Long): Double   // Σ 0.5^((now − t) / half-life); future timestamps count as now
  class FrecencyScorer : ResultScorer                     // APP results only: factor 1 + ln(1 + frecency); Reason("frecency", "used N× recently", factor); null when 0
  fun SearchEngine.recent(ctx: SearchContext, limit: Int): List<AppEntry>  // indexed apps with frecency > 0, most frecent first
  class SignalsStore(private val dir: File, private val clock: () -> Long = System::currentTimeMillis) {
      val file: File                       // dir/search-signals.json
      fun load(): SearchSignals            // missing → empty; unreadable/corrupt/unknown schema → empty, and the file moved to search-signals.corrupt-<stamp>.json
      fun save(signals: SearchSignals)     // atomic: tmp, fsync, rename (as ConfigStore.save)
      fun clear()                          // deletes the file
  }
  ```

- [ ] **Step 1: Write failing tests**: `SearchSignalsTest.recordKeepsTheNewest50` (51 launches → 50, oldest dropped); `appsAreCappedAt500`; `FrecencyTest.halfLifeHalvesTheWeight` (`frecency(listOf(now - FRECENCY_HALF_LIFE_MS), now)` ≈ `0.5`, `frecency(listOf(now), now) == 1.0`); `scorerExplainsAndIgnoresUnused` (an app launched 3× today gets factor `1 + ln(1 + ~3)` and detail `"used 3× recently"`; a never-launched app → null); `recentIsOrderedByFrecency`; `recentSkipsAppsNotInTheIndex` (signals for an app not passed to `index`, because it was uninstalled, hidden or locked, never appear in `recent`); `SignalsStoreTest.roundTrip`, `missingFileLoadsEmpty`, `corruptSignalsFileLoadsEmptyAndMovesAside` (write `"{not json"` → `load()` is empty, the original path is gone, a `search-signals.corrupt-*.json` exists), `clearDeletesTheFile`.
- [ ] **Step 2: Run** `./gradlew :core:model:test :core:data:test :engine:search:test` → the new tests FAIL.
- [ ] **Step 3: Implement** the functions and `SignalsStore` (use `GhostdeckJson` from `:core:data` for encoding).
- [ ] **Step 4: Run** the same command → all PASS.
- [ ] **Step 5: Commit** `feat(search): launch signals, frecency scorer and Recent`.

### Task 9: Android adapters: recording launcher, shortcut index, ActionRunner, manifest

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/commandbar/RecordingAppLauncher.kt`, `.../commandbar/SignalsRecorder.kt`, `.../commandbar/ShortcutIndex.kt`, `.../commandbar/ActionRunner.kt`
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/GhostdeckApp.kt` (`AppContainer`: wrap the launcher, add `signals`, `shortcutIndex`, `actionRunner`, `searchEngine`), `app/src/main/AndroidManifest.xml`, `PRIVACY.md`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/commandbar/ActionRunnerTest.kt`, `.../commandbar/RecordingAppLauncherTest.kt`, `.../commandbar/ShortcutIndexTest.kt`

**Interfaces:**
- Consumes: `AppLauncher`, `AppShortcut` (`platform/AppLauncher.kt`), `SignalsStore`, `recordLaunch` (Task 8), `Action` (Task 6), `SearchShortcut`, `SearchEngine` (Task 6).
- Produces:
  ```kotlin
  class RecordingAppLauncher(private val inner: AppLauncher, private val onLaunch: (AppKey) -> Unit) : AppLauncher by inner
  class SignalsRecorder(private val store: SignalsStore, private val io: CoroutineDispatcher, private val scope: CoroutineScope,
                        private val clock: () -> Long = System::currentTimeMillis) {
      val signals: StateFlow<SearchSignals>      // loaded on io at construction
      fun record(key: AppKey)                    // updates the flow, saves on io
  }
  class ShortcutIndex(private val launcher: AppLauncher, private val clock: () -> Long = System::currentTimeMillis) {
      fun shortcuts(apps: List<AppEntry>, force: Boolean = false): List<SearchShortcut>  // cached; re-reads at most every 5 min or when force (catalog change); call off the main thread
  }
  class ActionRunner(private val context: Context, private val launcher: AppLauncher) {
      fun run(action: Action, bounds: Rect?): Boolean    // false when nothing handles it
      fun webSearchAvailable(): Boolean
  }
  ```
- Intents: `SetTimer` → `AlarmClock.ACTION_SET_TIMER` with `EXTRA_LENGTH`; `SetAlarm` → `AlarmClock.ACTION_SET_ALARM` with `EXTRA_HOUR`/`EXTRA_MINUTES`; `WebSearch` → `Intent.ACTION_WEB_SEARCH` with `SearchManager.QUERY`; `OpenSettings` → `Settings.Panel.ACTION_*` for the four panels, otherwise the matching `Settings.ACTION_*` (`BLUETOOTH_SETTINGS`, `BATTERY_SAVER_SETTINGS`, `ZEN_MODE_PRIORITY_SETTINGS` for DND, `DISPLAY_SETTINGS`, `SOUND_SETTINGS`, `LOCATION_SOURCE_SETTINGS`, `MANAGE_APPLICATIONS_SETTINGS`, `INTERNAL_STORAGE_SETTINGS`), and `GHOSTDECK` → the app's own settings (the existing `onOpenSettings` route); `CopyText` → `ClipboardManager` with label `"Ghostdeck result"`; `OpenApp` / `OpenShortcut` → `launcher.launch` / `launcher.launchShortcut`. All with `FLAG_ACTIVITY_NEW_TASK`, guarded like `AndroidAppLauncher.guarded`.
- Manifest: add `<uses-permission android:name="com.android.alarm.permission.SET_ALARM" />`. Add `<queries>` intents for `android.intent.action.WEB_SEARCH`, `android.intent.action.SET_TIMER`, `android.intent.action.SET_ALARM`. `PRIVACY.md`: add one line for SET_ALARM ("lets the Command Bar hand a timer or alarm to your clock app; no prompt, no access to existing alarms").

- [ ] **Step 1: Write failing tests** (Robolectric, `@Config(sdk = [35])`): `ActionRunnerTest.timerIntent` (run `SetTimer(600)` → `shadowOf(app).nextStartedActivity` has action `ACTION_SET_TIMER`, `EXTRA_LENGTH == 600`); `alarmIntent`; `webSearchIntent` (`SearchManager.QUERY == "ramen"`); `bluetoothSettings`; `copyTextPutsItOnTheClipboard`; `nothingHandlesItReturnsFalse` (with no resolver, `run(WebSearch("x"))` is false and nothing throws); `RecordingAppLauncherTest.launchRecordsThenDelegates` (with `FakeLauncher` as inner: `launch(k)` → `FakeLauncher.launched == [k]` and `onLaunch` got `k`; `launchShortcut` is not recorded); `ShortcutIndexTest.cachesForFiveMinutes` (fake clock: two calls 1 min apart query the launcher once; at 6 min, twice; `force = true` always re-reads).
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*commandbar*'` → FAIL.
- [ ] **Step 3: Implement** the four classes, the manifest and PRIVACY.md lines, and the `AppContainer` wiring (`val launcher: AppLauncher = RecordingAppLauncher(AndroidAppLauncher(app)) { signals.record(it) }`, with `signals` created first).
- [ ] **Step 4: Run** the tests → PASS. Run `tools/privacy-gate.sh` and the tool test scripts in `tools/` (`for t in tools/test-*.sh; do bash "$t" || exit 1; done`) → exit 0, no INTERNET.
- [ ] **Step 5: Commit** `feat(commandbar): launch recording, shortcut index and action runner`.

### Task 10: Extract `AppsView` from the drawer

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/commandbar/AppsView.kt` (moved grid, headers, letter strip, tiles, scrub bubble, overscroll-close and the pure helpers `sectionLetter`, `letterAt`, `stripLetters`, `drawerRows`, `DrawerRow`)
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/drawer/AppDrawer.kt` (becomes search field + `AppsView`; deleted in Task 12)
- Test: move the grid and strip cases from `app/src/test/.../home/drawer/AppDrawerTest.kt` into `app/src/test/kotlin/net/cybercoretech/ghostdeck/commandbar/AppsViewTest.kt`; keep only the search-field cases in `AppDrawerTest`

**Interfaces:**
- Produces: `@Composable fun AppsView(apps: List<AppEntry>, hidden: Set<AppKey>, env: TileEnv, grid: GridSize, onLaunch: (AppEntry, Rect?) -> Unit, onLongPress: (AppEntry) -> Unit, onPullDown: () -> Unit, modifier: Modifier = Modifier, header: LazyGridScope.() -> Unit = {})`. `header` is drawn as full-span items before the A-Z rows (Recent goes there in Task 11). `drawerRows(apps, query = "")` keeps its signature. **Test tags stay as they are** (`drawer-grid`, `drawer-header-*`, `drawer-letter-*`, `drawer-app-*`, `drawer-scrub-bubble`) so the moved tests change only their setup.

- [ ] **Step 1: Move the tests first**: create `AppsViewTest` with the grid/strip/badge/overscroll/scrub cases (`rowsAreAlphabeticalWithOneHeaderPerLetter` … `aCancelledScrubClearsTheBubble`), set up through `AppsView`, plus a new `headerSlotIsDrawnAboveTheLetters` (a header item tagged `test-header` is above `drawer-header-A` by bounds).
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*AppsViewTest*'` → FAIL (no `AppsView`).
- [ ] **Step 3: Implement** the extraction: cut the code from `AppDrawer.kt` into `AppsView.kt` without behaviour changes, and make `AppDrawer` = `DrawerSearch` + `AppsView`.
- [ ] **Step 4: Run** `--tests '*AppsViewTest*' --tests '*AppDrawerTest*' --tests '*EditModeTest*' --tests '*HomeScreenTest*'` → PASS.
- [ ] **Step 5: Commit** `refactor(commandbar): extract the A-Z apps view from the drawer`.

### Task 11: The Command Bar UI

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/commandbar/CommandBarState.kt`, `.../commandbar/CommandBar.kt`, `.../commandbar/ResultRow.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/commandbar/CommandBarStateTest.kt`, `.../commandbar/CommandBarTest.kt`

**Interfaces:**
- Consumes: `SearchEngine`, `SearchResult`, `SearchContext`, `QueryParser.hint`, `recent` (Tasks 5–8); `AppsView` (Task 10); `ItemMenu` long-press flow (`HomeScreen` `MenuTarget.Drawer`).
- Produces:
  ```kotlin
  class CommandBarState(private val engine: SearchEngine, private val context: () -> SearchContext,
                        private val scope: CoroutineScope, private val worker: CoroutineDispatcher = Dispatchers.Default) {
      var query: String; val results: List<SearchResult>; var selected: Int; val hint: String?
      fun onQuery(text: String)   // cancels the running search, starts a new one on worker; results only ever reflect the latest text
      fun move(delta: Int)        // ↑/↓, clamped
      fun acceptHint()            // appends hint to query
  }
  @Composable fun CommandBar(state: CommandBarState, apps: List<AppEntry>, hidden: Set<AppKey>, recent: List<AppEntry>,
                             env: TileEnv, grid: GridSize, onRun: (SearchResult, Rect?) -> Unit,
                             onLongPressApp: (AppEntry) -> Unit, onClose: () -> Unit, backEnabled: Boolean = true,
                             initialText: String = "")
  ```
- Layout (design §5.8): input row at the **bottom** (tag `command-input`, `❯` prompt, block caret, `×` clear tag `command-clear`, hint drawn as muted ghost text tag `command-hint`); above it, with a blank query, `AppsView` with a Recent header (tag `command-recent`, one row of `grid.cols` tiles, omitted when `recent` is empty, label `RECENT`, then `ALL APPS` label); with text, a results list (tag `command-results`) whose **best result sits nearest the input**, each row tagged `command-result-$index` with title, subtitle and a mono uppercase kind tag. The selected row is highlighted. The panel uses `tokens.glass` at `0.92` alpha with a 1 dp `tokens.accent` hairline on top.
- The query `apps` (`ParsedQuery.AppsView`) shows the same Recent + apps view as a blank query. Test: `appsVerbShowsTheAppsView`.
- Keys: Enter or IME Go → run `results[selected]`; ↑/↓ → `move`; Tab or → at the end of the text → `acceptHint`; Esc → `onClose`. Back (when `backEnabled`) and `AppsView.onPullDown` → `onClose`.
- TalkBack: each row merges to `"<title>, <kind spoken>"` (e.g. `"Signal, app"`, `"= 322, result"`), plus `", <subtitle>"` when present; a polite live region (tag `command-count`) says `"<n> results"` 300 ms after typing stops.

- [ ] **Step 1: Write failing tests**:
  - `CommandBarStateTest.latestQueryWinsOverASlowerEarlierOne`: with a `StandardTestDispatcher` worker and an engine wrapper whose search for `"s"` suspends until released, call `onQuery("s")` then `onQuery("si")`, release both: `results` match `"si"`
  - `selectionClampsAndResetsOnNewText`; `acceptHintAppendsTheSuffix` (`"tim"` → `"timer "`)
  - `CommandBarTest.blankQueryShowsRecentThenAllApps` (`command-recent` above `drawer-header-A`); `noRecentRowWithoutHistory`
  - `typingShowsResultsBestNearestTheInput` (type `"sig"`: `command-result-0` is Signal and its top is below `command-result-1`'s top)
  - `enterRunsTheTopResult` (press Enter on the input: `onRun` got Signal's result)
  - `arrowDownThenEnterRunsTheSecond`; `tabAcceptsTheHint`; `escAndBackClose`
  - `longPressOnAnAppRowOpensTheAppMenu` (`onLongPressApp` got the entry); `rowsSpeakTitleAndKind` (`command-result-0` content description `"Signal, app"`); `fontScale200StillShowsTheInput` (`Density(fontScale = 2f)`: `command-input` is displayed with height ≥ 48 dp)
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*CommandBar*'` → FAIL.
- [ ] **Step 3: Implement** `CommandBarState`, `CommandBar` and `ResultRow`.
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `feat(commandbar): the Terminal Ghost command bar`.

### Task 12: Wire the bar into home and retire the drawer

**Files:**
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/HomeScreen.kt` (`drawerOpen` → `barOpen`; the swipe-up opens the bar; the overlay predicate, home-press reset and long-press `MenuTarget.Drawer` path are kept), `app/src/main/kotlin/net/cybercoretech/ghostdeck/MainActivity.kt` (printable keys on home → typed flow), `app/src/main/kotlin/net/cybercoretech/ghostdeck/GhostdeckApp.kt` (re-index on catalog change, off the main thread)
- Delete: `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/drawer/AppDrawer.kt`, `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/drawer/AppDrawerTest.kt` (its remaining search-field cases are covered by `CommandBarTest`)
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/HomeScreenTest.kt`, `.../home/edit/EditModeTest.kt` (rename the drawer tests to the bar), new `app/src/test/kotlin/net/cybercoretech/ghostdeck/commandbar/HomeCommandBarTest.kt`

**Interfaces:**
- Consumes: `CommandBar`, `CommandBarState` (Task 11); `ActionRunner`, `SignalsRecorder`, `ShortcutIndex` (Task 9); `SearchEngine.index/recent` (Tasks 6, 8).
- Produces: `class CommandBarDeps(val engine: SearchEngine, val context: () -> SearchContext, val run: (Action, Rect?) -> Boolean, val refreshShortcuts: () -> Unit)`, and new `HomeScreen` parameters `commandBar: CommandBarDeps? = null` (null → a plain `SearchEngine()` that runs `OpenApp` through `launcher`, so existing tests keep working) and `typedKeys: Flow<Char> = emptyFlow()`.
- Behaviour: swipe-up (same threshold and guards as the drawer today) opens the bar and calls `refreshShortcuts()`. A character from `typedKeys`, while home shows with no overlay and not editing, opens the bar with that character as `initialText`. Running a result calls `commandBar.run(result.action, bounds)`, then closes the bar; NOTICE rows don't close it. `OpenSettings(SettingsTarget.GHOSTDECK)` is handled in `HomeScreen` by calling `onOpenSettings()` instead of `run`. Home press, Back and pull-down close it. `MainActivity.onKeyDown` emits `event.unicodeChar.toChar()` for printable keys without Ctrl/Alt/Meta while settings is not open, and returns true only when it emitted.

- [ ] **Step 1: Write failing tests**: `HomeCommandBarTest.swipeUpOpensTheBar` (`command-bar` shown, no `app-drawer`); `runningAnAppLaunchesAndCloses` (type `"sig"`, Enter → `FakeLauncher.launched == [signal]`, bar gone); `typedKeyOpensTheBarPrefilled` (emit `'s'` → `command-input` text is `"s"`); `typedKeyIgnoredWhileEditing`; `homePressClosesTheBar`; `noticeRowsKeepTheBarOpen` (type `"deck car"`, Enter → the bar stays); `ghostdeckSettingsRowOpensOurSettings` (type `"ghostdeck"`, run the SETTING row → `onOpenSettings` called once, bar closed). Rename the `EditModeTest`/`HomeScreenTest` drawer tests (`longPressInTheDrawerDoesNotEnterEditMode`, `drawerMenuOnlyOffersRowsThatApply`, the swipe-down/Back/left-panel cases) to open the bar instead, with the same assertions.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*HomeCommandBarTest*' --tests '*EditModeTest*' --tests '*HomeScreenTest*'` → FAIL.
- [ ] **Step 3: Implement** the wiring, delete the drawer files, add the `MainActivity` key routing and the `AppContainer` re-index (collect the catalog flow; on each change `withContext(Dispatchers.Default) { engine.index(visibleNotHidden, shortcutIndex.shortcuts(it, force = true)) }`).
- [ ] **Step 4: Run** `./gradlew :app:testDebugUnitTest` → all PASS (report the total).
- [ ] **Step 5: Commit** `feat(home): swipe up opens the command bar; the drawer becomes its apps view`.

### Task 13: Full gate, device pass, docs, PR

**Files:**
- Create: `docs/screenshots/command-bar-empty.png`, `docs/screenshots/command-bar-results.png`, `docs/screenshots/command-bar-calc.png`
- Modify: `README.md` (status line, a "Command Bar" bullet list, the screenshots replacing the two drawer shots), `~/Wiki/src/tools/ghostdeck.md`, the vault note `Projects/Ghostdeck.md`, local `AGENT_HANDOFF.md` (not committed)

- [ ] **Step 1: Full gate**: `for t in tools/test-*.sh; do bash "$t" || exit 1; done && ./gradlew assembleDebug testDebugUnitTest lint assembleRelease && tools/privacy-gate.sh` plus the APK/mapping/gradle gates as CI runs them → exit 0. Record the test totals per module and the `LatencyTest` p50/p95.
- [ ] **Step 2: Device pass on the 9198S tablet** (`adb -s 6169efb3`; `svc power stayon true` and `settings put global animator_duration_scale 0` first, both restored after; install with `adb -s 6169efb3 install -r`, never `installDebug`): swipe up → empty state with Recent after a few launches; type `sig`, `gm`, `spotfy` → the right app on top; `14*23` → `= 322` and tapping copies it; `5 mi in km`; `timer 1m` → the clock app opens with the timer; `bluetooth` → Bluetooth settings; `?ramen` → a browser search, or the row is absent if nothing handles it; `deck car` → the M4 notice; Back, pull-down and launch all close it. Take the three screenshots with `adb -s 6169efb3 exec-out screencap -p`. Then uninstall the debug app and restore settings.
- [ ] **Step 3: Docs**: README, Wiki and vault updated; AGENT_HANDOFF "Current state" updated with what was verified and anything not verified on a device.
- [ ] **Step 4: Commit** `docs: M3a command bar` and push `feat/m3a-command-bar`; open the PR "M3a: search engine and Command Bar" with what / why / how verified, ending with `🤖 Generated with [Claude Code](https://claude.com/claude-code)`; watch CI until green. **Do not merge**: the owner merges.
