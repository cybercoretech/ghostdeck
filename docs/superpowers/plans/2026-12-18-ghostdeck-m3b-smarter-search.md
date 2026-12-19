# M3b: Smarter Search Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The Command Bar understands phrases (`call mom`, `text mom I'm late`, `remind me in 10m`, `wake me at 7`), finds contacts when you allow it, maps everyday words to apps (`photo` → your camera apps), learns from the time of day and from what you pick, can use Usage Access if you switch it on, explains every result with **Why this?**, and gets one settings section, "Search & suggestions", with **What Ghostdeck knows → Search**.

**Architecture:** M3a's pure-Kotlin `:engine:search` gains the phrase grammar, a contacts index, lexicon matching, three scorers (time of day, corrections, Usage Access), a ranking floor, and two pure helpers for Why this? and What Ghostdeck knows. `:core:model` gains the new `Action` cases, the signals fields (corrections, kept queries, usage days), the lexicon model and the new prefs. `:app` gains the Android adapters (contacts, capability probing, lexicon loading, Usage Access), the recorder and bar changes, the dock search pill and the settings section.

**Tech Stack:** Kotlin 2 / JVM 17, Jetpack Compose (BOM 2025.10.00), kotlinx-serialization, coroutines, JUnit4 + Robolectric 4.16.1. No new third-party dependencies.

**Spec:** `docs/superpowers/specs/2026-12-18-ghostdeck-m3-command-bar-design.md` §5.4–5.9, §5.11, §7 row M3b (parent: `docs/superpowers/specs/2026-11-07-ghostdeck-mvp-design.md` §8.3–8.5, §11a.3)

## Global Constraints

- The core APK has **no `android.permission.INTERNET`**; the APK/mapping/gradle privacy gates must pass unchanged.
- New permissions, both **opt-in and never requested up front**: `android.permission.READ_CONTACTS` (runtime: asked only from the bar's "Allow contacts search" row or the settings toggle) and `android.permission.PACKAGE_USAGE_STATS` (special access: declared with `tools:ignore="ProtectedPermissions"`, granted only by the user in the system Usage Access screen). PRIVACY.md gets a row for each. `Dial` uses `ACTION_DIAL` (no `CALL_PHONE`); `Sms` uses `ACTION_SENDTO smsto:` (no SMS permission).
- `:engine:search` keeps **no Android imports**.
- Keystroke → results **< 16 ms** p95 on the JVM, now with contacts, the lexicon and every scorer on (design §3 Goal 1).
- **Contact names, numbers and message bodies are never written to disk** by Ghostdeck: not in `search-signals.json`, not in the config, not in logs (design §5.7 anti-goal: nothing leaves the phone; Claude's call: nothing about contacts is kept either).
- Hidden apps and apps of locked/paused profiles stay out of every result, including lexicon matches (design §5.5).
- Learned signals stay in `filesDir/signals/search-signals.json`, never in the config export. **Settings** (the new `Prefs` fields) are user choices and do live in the config.
- Half-lives: frecency **7 days** (M3a, unchanged), corrections **30 days**, capped at **500** entries (design §5.7). Kept queries: the last **100**, only while Keep history is on.
- Usage Access is read **when the bar opens, at most every 15 minutes**, off the main thread, never with the screen off (design §5.7).
- **Learning off** stops all recording and makes ranking match-only; stored signals stay on disk but are ignored. **Forget everything** deletes the file (design §5.7).
- Touch targets ≥ 48 dp; one merged TalkBack description per row; 200% font scale holds (parent §13).
- Robolectric UI tests disable animations with `RobolectricMotion.disableAnimations(ctx)`.
- Work on `feat/m3b-smarter-search`, cut from `main` at the PR #7 merge (`fdda301`). Commits end with the line `Project contributor` (AGENTS.md). Check `git config user.email` is the noreply address before the first commit.
- Device checks use only the 9198S tablet: `adb -s 6169efb3` (`adb -s` on every call; the Fire TV is often attached too). Never the owner's phone. The tablet has a PIN: ask the owner to unlock it. Never place a call or send a message: the dialer and SMS composer are opened, checked and left with Back. Restore animator scale and stay-on afterwards; Ghostdeck debug stays installed (it is the tablet's home).

**Plan-level calls (Claude's, within the spec):**
1. **Keep history needs a use, or it is data kept for nothing.** With Keep history on, the empty bar shows up to 3 recent searches as chips above RECENT; a tap fills the input. Phrase queries (`call …`, `text …`) are never kept, because they carry names and messages.
2. **Usage Access is per package and per day.** `UsageStatsManager` daily buckets give foreground time, not hours or launches, so Usage Access feeds its own `UsageAccessScorer` (days used lately), not the time-of-day histogram, and it applies only to personal-profile apps (the stats cover the calling user only).
3. **The time-of-day histogram is computed from the launch log** (the newest 50 launches per app, M3a) rather than stored as 24 counters, so the file format grows only by additive fields and a launch never has to update two places.
4. **Category aliases (design §5.5) arrive through the lexicon**: `ApplicationInfo.category` becomes a capability (`games`, `music`, `social`…), so one mechanism covers synonyms and categories.
5. **The ranking floor** (an M3a deferred minor: weak subsequence matches padding the list) is fixed here, because it is ranking work and M3b is the ranking PR.

## Review Focus

1. **An M3a signals file** (schema 1, only `apps`) must load with its launch history intact and the new fields empty, not be moved aside as corrupt. → Task 1 `m3aSignalsFileKeepsItsLaunches`.
2. **Contact data never reaches disk**: a `call`/`text` query is never kept in history, and picking a contact, call or SMS row never records a correction (the row ids hold numbers). → Task 1 `phraseQueriesAreNeverKept`, Task 7 `contactPicksRecordNoCorrection`.
3. **Usage Access revoked in Android's settings** while the pref is on: the next resume or bar open drops the usage data, the read does not throw, and ranking carries on without it. → Task 6 `readWithoutAccessReturnsNull`, Task 7 `revokedAccessDropsUsageOnNextSync`.
4. **Contacts permission denied, or revoked later**: `call`/`text` show the Allow row again, free text shows no contacts, nothing crashes. → Task 2 `callWithoutContactsAccessOffersTheAllowRow`, Task 6 `contactsWithoutPermissionAreEmpty`.
5. **Learning off**: no launch, pick or query is recorded, Recent is empty, and ranking is match quality only, while the file on disk is untouched. → Task 4 `recentIsEmptyWithLearningOff`, Task 7 `learningOffRecordsNothing`.

---

### Task 1: Signals and prefs model

**Files:**
- Modify: `core/model/src/main/kotlin/net/cybercoretech/ghostdeck/model/SearchSignals.kt`
- Modify: `core/model/src/main/kotlin/net/cybercoretech/ghostdeck/model/Config.kt` (`Prefs`)
- Test: `core/model/src/test/kotlin/net/cybercoretech/ghostdeck/model/SearchSignalsTest.kt`, `core/data/src/test/kotlin/net/cybercoretech/ghostdeck/data/SignalsStoreTest.kt`

**Interfaces:**
- Consumes: M3a `SearchSignals`, `AppSignal`, `recordLaunch`, `SignalsStore`.
- Produces:
  ```kotlin
  @Serializable data class SearchSignals(
      val schema: Int = 1,                                   // stays 1: every new field is additive with a default
      val apps: Map<String, AppSignal> = emptyMap(),
      val corrections: List<Correction> = emptyList(),
      val queries: List<String> = emptyList(),               // newest last, at most 100
      val usage: Map<String, UsageSignal> = emptyMap(),      // keyed by packageName; source "usage-access"
  )
  @Serializable data class Correction(val query: String, val target: String, val picks: List<Long>)  // query normalised; target = SearchResult.id; newest 10 picks
  @Serializable data class UsageSignal(val days: List<Long>)  // start-of-day millis of days used, newest last, none older than 60 days
  const val CORRECTION_HALF_LIFE_MS: Long = 30L * 24 * 60 * 60 * 1000
  fun correctionWeight(c: Correction, now: Long): Double     // Σ 0.5^((now − t) / 30 d), future t counts as now
  fun SearchSignals.recordCorrection(query: String, target: String, now: Long): SearchSignals  // at most 500 corrections: the lowest weight goes
  fun SearchSignals.removeCorrection(query: String, target: String): SearchSignals
  fun SearchSignals.recordQuery(text: String): SearchSignals // trimmed; blank, or first word "call"/"text" (case-blind) → unchanged; a repeat moves to the end; keeps 100
  fun SearchSignals.mergeUsage(days: Map<String, List<Long>>, now: Long): SearchSignals  // union per package, sorted, drops days older than 60 d
  fun SearchSignals.dropUsage(): SearchSignals
  fun SearchSignals.clearQueries(): SearchSignals
  // Prefs gains (all in the config, all default off except learning):
  val searchLearning: Boolean = true
  val searchKeepHistory: Boolean = false
  val searchContacts: Boolean = false
  val searchUsageAccess: Boolean = false
  val dockSearchPill: Boolean = false
  ```

- [ ] **Step 1: Write failing tests**: `SearchSignalsTest.correctionWeightHalvesIn30Days`; `correctionsAreCappedAt500` (501 distinct → 500, the oldest-picked gone); `repeatPicksAccumulateOnOneCorrection` (same query+target twice → one entry, 2 picks); `removeCorrectionRemovesOnlyThatPair`; `queriesKeepTheLast100AndMoveRepeatsToTheEnd`; `phraseQueriesAreNeverKept` (`"call mom"`, `"Text mom I'm late"`, `"   "` leave `queries` unchanged; `"call"` alone is also not kept); `mergeUsageUnitesDaysAndDropsOld` (a day 61 d old is gone, duplicates collapse); `dropUsageEmptiesOnlyUsage`; `SignalsStoreTest.m3aSignalsFileKeepsItsLaunches` (write the literal M3a JSON `{"schema":1,"apps":{"p/c/0":{"launches":[1,2]}}}` → `load()` has those 2 launches, empty corrections/queries/usage, and no `search-signals.corrupt-*` file exists); `newFieldsRoundTrip`.
- [ ] **Step 2: Run** `./gradlew :core:model:test :core:data:test` → the new tests FAIL (unresolved references).
- [ ] **Step 3: Implement** the fields and functions in `SearchSignals.kt` and the five `Prefs` fields.
- [ ] **Step 4: Run** the same command → all PASS.
- [ ] **Step 5: Commit** `feat(search): corrections, kept queries and usage days in the signals file; search prefs`.

### Task 2: Phrases, contacts and the new actions

**Files:**
- Modify: `core/model/src/main/kotlin/net/cybercoretech/ghostdeck/model/Action.kt`
- Modify: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/QueryParser.kt`, `Results.kt`, `CommandResults.kt`, `SearchEngine.kt`
- Create: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/Contacts.kt`
- Test: `engine/search/src/test/.../search/QueryParserTest.kt`, `engine/search/src/test/.../search/ContactsTest.kt`

**Interfaces:**
- Consumes: M3a `QueryParser`, `ParsedQuery`, `SearchEngine`, `SearchResult`, `commandResults`, `COMMAND_SCORE`.
- Produces:
  ```kotlin
  // Action.kt
  data class SetTimer(val seconds: Int, val label: String? = null) : Action   // label added, default keeps M3a call sites
  data class Dial(val number: String) : Action
  data class Sms(val number: String, val body: String) : Action
  data object AllowContactsSearch : Action        // home asks for READ_CONTACTS; ActionRunner returns false for it
  // QueryParser.kt
  data class Timer(val seconds: Int, val text: String, val label: String? = null) : ParsedQuery
  data class Call(val target: String, val text: String) : ParsedQuery   // target as typed (case kept)
  data class Text(val rest: String, val text: String) : ParsedQuery     // name + body, split by the engine
  // HINTED adds "call ", "text ", "remind me in ", "wake me at "
  // Results.kt
  enum class ResultKind { APP, SHORTCUT, CALC, UNIT, TIMER, ALARM, SETTING, WEB, NOTICE, CONTACT, CALL, SMS, PERMISSION }
  data class ContactNumber(val number: String, val label: String)      // label: "Mobile", "Work"…
  data class SearchContact(val id: Long, val name: String, val numbers: List<ContactNumber>)
  // SearchContext gains: val contactsAccess: Boolean = false
  // SearchEngine gains:
  fun indexContacts(contacts: List<SearchContact>)                      // swapped in whole, like index()
  // Contacts.kt
  fun looksLikeNumber(text: String): Boolean   // only digits, spaces, + - ( ) . and at least 3 digits
  ```
- Grammar (design §5.4, §5.6 Phrases):
  - `call <x>` → `Call(x)`; `text <x…>` → `Text(x…)` (both need a non-blank argument, otherwise free text).
  - `wake me at <time>` → `Alarm` (same time rules as `alarm`); `remind me in <duration> [to <label>]` → `Timer(seconds, text, label)` with `label` as typed; `timer for <duration>` → `Timer`.
- Rows (all at `COMMAND_SCORE`, ahead of fuzzy results, the WEB row still last):
  - `Call` with `looksLikeNumber(target)` → one CALL row `"Call <target>"`, `Dial(target)`; no contacts needed.
  - `Call`/`Text` naming a person while `!ctx.contactsAccess` → one PERMISSION row `"Allow contacts search"`, subtitle `"Find people by name for call and text"`, action `AllowContactsSearch`.
  - `Call` with access → contacts whose name matches `target` (Matcher, EXACT through INITIALS only), one CALL row per number: title `"Call <name>"`, subtitle `"<label> · <number>"`, `Dial(number)`, best match first, at most 6 rows.
  - `Text` with access → the name is the longest run of the first 1–3 words of `rest` that matches a contact (EXACT through INITIALS); the body is the remaining text **with its original case**. One SMS row per number: title `"Text <name>: <body>"` (or `"Text <name>"` with no body), `Sms(number, body)`. A number as the first word works the same without access.
  - Free text with access → CONTACT rows (one per number, title = name, subtitle `"<label> · <number>"`, `Dial(number)`) ranked among apps by match quality.
  - Row ids: `"contact:<id>:<n>"`, `"call:<id>:<n>"`, `"sms:<id>:<n>"` where `n` is the number's index (ids hold no number); `"call:number"` for a dialled number.

- [ ] **Step 1: Write failing tests**: `QueryParserTest.callAndTextParse` (`"call Mom"` → `Call("Mom", …)`, `"text mom I'm late"` → `Text("mom I'm late", …)`, `"call"` → FreeText); `wakeMeAtIsAnAlarm` (`"wake me at 7:15"` → `Alarm(7, 15, …)`); `remindMeInIsALabelledTimer` (`"remind me in 10m to Call Bob"` → `Timer(600, …, "Call Bob")`); `timerForParses` (`"timer for 90s"` → `Timer(90, …)`); `phraseHints` (`hint("ca") == "ll "`, `hint("rem") == "ind me in "`, `hint("wak") == "e me at "`, `hint("t") == null`, the M3a hint tests unchanged); `ContactsTest.callANumberNeedsNoAccess` (`"call 555 0100"` → one CALL row, `Dial("555 0100")`); `callWithoutContactsAccessOffersTheAllowRow` (contacts indexed, `contactsAccess = false` → exactly one PERMISSION row and no contact rows; free text `"mom"` shows no CONTACT row either); `callListsEveryNumber` (Mom with Mobile + Work → two CALL rows, subtitles `"Mobile · …"`, `"Work · …"`); `textSplitsNameAndBody` (contacts "Mom", "Mo Salah": `"text mom I'm late"` → `Sms(momNumber, "I'm late")`; `"text mo salah hi"` → body `"hi"` for Mo Salah); `textBodyKeepsItsCase`; `freeTextFindsContacts`; `rowIdsHoldNoNumbers` (no result id contains a digit run from any indexed number).
- [ ] **Step 2: Run** `./gradlew :engine:search:test` → the new tests FAIL.
- [ ] **Step 3: Implement** the parser rules and hints, the new `Action` cases, `indexContacts`, the command rows in `commandResults` (which now needs the engine's contacts: pass them in as a parameter), and CONTACT rows in `textResults` when `ctx.contactsAccess`. Update `ResultKind.spoken()` in `app/.../commandbar/ResultRow.kt` (`"contact"`, `"call"`, `"text message"`, `"permission"`) and add `Dial`/`Sms`/`AllowContactsSearch` branches to `ActionRunner.run` returning `false` for now (Task 6 fills Dial and Sms), so `:app` still compiles.
- [ ] **Step 4: Run** `./gradlew :engine:search:test :app:compileDebugKotlin` → PASS / BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `feat(search): call, text, remind and wake phrases with opt-in contact rows`.

### Task 3: Intent lexicon and capability matching

**Files:**
- Create: `core/model/src/main/kotlin/net/cybercoretech/ghostdeck/model/Lexicon.kt`
- Modify: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/Matcher.kt` (`MatchKind.LEXICON`), `SearchEngine.kt`
- Create: `app/src/main/assets/lexicon/en.json`
- Test: `engine/search/src/test/.../search/LexiconTest.kt`

**Interfaces:**
- Consumes: M3a `SearchEngine.index`, `Matcher`, `Prepared`.
- Produces:
  ```kotlin
  @Serializable data class Lexicon(val schema: Int = 1, val entries: List<LexiconEntry> = emptyList())
  @Serializable data class LexiconEntry(val capability: String, val words: List<String>)
  enum class MatchKind { EXACT, PREFIX, WORD_PREFIX, INITIALS, SUBSEQUENCE, TYPO, LEXICON }
  // SearchEngine.index gains two parameters with defaults (M3a callers unchanged):
  fun index(apps: List<AppEntry>, shortcuts: List<SearchShortcut>,
            lexicon: Lexicon = Lexicon(), capabilities: Map<AppKey, Set<String>> = emptyMap())
  const val LEXICON_FACTOR = 0.70   // a lexicon match scores 0.70 × the synonym's EXACT or PREFIX quality
  ```
- Rules: a query of at least 3 characters that is an EXACT or PREFIX match of a lexicon word gives every indexed app with that word's capability a LEXICON match of `LEXICON_FACTOR × quality`. The app keeps its better match if its own label or alias already matched. The reason is `Reason("lexicon", "\"<word>\" means <capability>", quality)`. Only apps passed to `index` can match, so hidden and locked apps stay out.
- `en.json`: at least **250 words** across these capabilities, which are exactly the ones Task 6 can probe: `camera, video_capture, maps, browser, email, messaging, phone, contacts, calendar, clock, calculator, gallery, music, video, pdf, store, settings, games, social, news, productivity`. Words are lowercase English. A word may serve two capabilities (`video`).

- [ ] **Step 1: Write failing tests**: `LexiconTest.synonymFindsTheCapableApp` (`Lexicon(listOf(LexiconEntry("camera", listOf("photo","selfie"))))`, an app "Open Camera" with capability `camera`: `"selfie"` → that app, kind APP, a `lexicon` reason `"\"selfie\" means camera"`); `prefixOfASynonymMatches` (`"pho"` finds it); `twoLettersDoNotUseTheLexicon` (`"ph"` → no lexicon match); `ownLabelBeatsLexicon` (an app named "Photos" with capability `gallery` and the camera app: `"photo"` ranks Photos first); `appsWithoutTheCapabilityStayOut`; `unindexedAppsNeverMatch` (a capability for an app not passed to `index` gives no row).
- [ ] **Step 2: Run** `./gradlew :engine:search:test` → FAIL.
- [ ] **Step 3: Implement** the model, `MatchKind.LEXICON`, the index fields (lexicon words prepared once at index time) and the matching in `textResults`; write `en.json`.
- [ ] **Step 4: Run** `./gradlew :engine:search:test` → PASS.
- [ ] **Step 5: Commit** `feat(search): everyday words find capable apps through a bundled lexicon`.

### Task 4: Time of day, corrections, Usage Access and the ranking floor

**Files:**
- Create: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/Scorers.kt`
- Modify: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/Results.kt` (`SearchContext.zone`), `SearchEngine.kt`, `Frecency.kt` (`recent`)
- Modify: `engine/search/src/test/.../search/LatencyTest.kt`
- Test: `engine/search/src/test/.../search/ScorersTest.kt`, `SearchEngineTest.kt`, `FrecencyTest.kt`

**Interfaces:**
- Consumes: Task 1 `Correction`, `correctionWeight`, `UsageSignal`; M3a `ResultScorer`, `signalKey`, `normalize`.
- Produces:
  ```kotlin
  // SearchContext gains: val zone: java.time.ZoneId = java.time.ZoneId.systemDefault(), and (from SearchEngine.search) val query: String = ""
  class TimeOfDayScorer : ResultScorer     // APP rows
  class CorrectionScorer : ResultScorer    // any row whose id has a correction for normalize(ctx.query)
  class UsageAccessScorer : ResultScorer   // APP rows of ProfileKind.PERSONAL apps, by packageName
  ```
- Values:
  - **TimeOfDay**: from the app's launch times in `ctx.zone`, count the launches whose hour is within ±1 of the current hour (wrapping midnight). With at least 5 launches in total and a share ≥ 0.3: factor `1 + share`, detail `"opened %d of %d times around %02d:00"` (k, total, current hour). Otherwise null.
  - **Correction**: factor `1 + min(2.0, correctionWeight)`, detail `"picked for \"<query>\" before"`.
  - **UsageAccess**: `w = Σ 0.5^((now − day) / 7 d)` over the package's days; factor `1 + 0.5 × ln(1 + w)`, detail `"used on %d days lately (Usage Access)"`. Null with no days.
  - `SearchEngine.search` sets `ctx.copy(query = raw)` before ranking, so scorers see the text.
  - **Ranking floor**: when any fuzzy result matched at INITIALS or better, drop SUBSEQUENCE matches with quality below **0.55** and every TYPO match. LEXICON and command rows are never dropped.
  - `recent()` returns an empty list when `!ctx.learning`.
  - `AppContainer` (Task 9) builds `SearchEngine(listOf(FrecencyScorer(), TimeOfDayScorer(), CorrectionScorer(), UsageAccessScorer()))`.

- [ ] **Step 1: Write failing tests**: `ScorersTest.morningAppIsBoostedInTheMorning` (6 launches at 08:xx UTC, `zone = UTC`, now 08:30 → factor `2.0`, detail `"opened 6 of 6 times around 08:00"`; at 20:30 → null); `fewLaunchesGiveNoTimeBoost` (4 launches → null); `aWrappedHourCountsAroundMidnight` (launches at 23:xx, now 00:10 → boosted); `correctionBoostsThePickedRow` (correction `"s"` → `"app:…signal…"` picked now → factor `2.0` for query `"S "` (normalised), null for query `"si"`); `correctionCapsAtThree`; `usageAccessBoostsPersonalAppsOnly` (same package in WORK → null); `SearchEngineTest.weakSubsequenceMatchesDropWhenAStrongMatchExists` (apps "Signal" and "Messaging": `"sig"` → Signal only; with only "Messaging" indexed, `"sig"` → Messaging); `typosDropWhenAStrongMatchExists`; `learningOffIgnoresEveryScorer` (strong signals, `learning = false` → the plain match order and only match reasons); `FrecencyTest.recentIsEmptyWithLearningOff`.
- [ ] **Step 2: Run** `./gradlew :engine:search:test` → FAIL.
- [ ] **Step 3: Implement** the scorers, the context fields, the floor in `search` and the `recent` guard. Extend `LatencyTest` to index 1,000 contacts (2 numbers each, `contactsAccess = true`), a 300-word lexicon over 21 capabilities assigned round-robin to the 600 apps, all four scorers with signals for 300 apps, and add `"call ma"`, `"text no hi"`, `"selfie"` to the queries.
- [ ] **Step 4: Run** `./gradlew :engine:search:test` → PASS, and the `LatencyTest` line shows p95 < 16 ms.
- [ ] **Step 5: Commit** `feat(search): time-of-day, correction and Usage Access scorers; drop weak matches under a strong one`.

### Task 5: Why this? and What Ghostdeck knows (pure helpers)

**Files:**
- Create: `engine/search/src/main/kotlin/net/cybercoretech/ghostdeck/search/Explain.kt`
- Test: `engine/search/src/test/.../search/ExplainTest.kt`

**Interfaces:**
- Consumes: `SearchResult`, `Reason`, Task 1 signals, `frecency`, `correctionWeight`.
- Produces:
  ```kotlin
  fun whyLines(result: SearchResult): List<String>
  enum class DayPart { MORNING, AFTERNOON, EVENING, NIGHT }   // hours 5–11, 12–17, 18–22, and 23 plus 0–4
  data class KnownApp(val key: String, val label: String, val value: Double)          // key = signalKey
  data class SearchKnowledge(
      val byDayPart: Map<DayPart, List<KnownApp>>,   // top 3 per part by launches in that part (value = count)
      val frecent: List<KnownApp>,                   // top 10 by frecency (value = frecency)
      val corrections: List<Correction>,             // heaviest first
      val queries: List<String>,                     // newest first
      val usagePackages: Int,                        // how many packages have Usage Access days
  )
  fun searchKnowledge(signals: SearchSignals, labels: Map<String, String>, now: Long, zone: java.time.ZoneId): SearchKnowledge
  ```
- `whyLines` formats, one line per reason, then the score:
  - `match` / `lexicon` → `"Match: <detail> · %.2f"`; `command` → `"Command: <detail>"`; any scorer → `"<Detail capitalised> · ×%.2f"`.
  - Last line: `"Score %.2f"`. Numbers use `Locale.ROOT`.
- `labels` maps signal keys to app labels. A key with no label (the app is gone) is left out of `byDayPart` and `frecent`.

- [ ] **Step 1: Write failing tests**: `ExplainTest.whyLinesReadInOrder` (a result with match 0.95 prefix on "Signal" and frecency ×2.39, score 2.27 → `["Match: prefix on \"Signal\" · 0.95", "Used 3× recently · ×2.39", "Score 2.27"]`); `commandRowsSayWhatCommand`; `whyLinesIgnoreTheLocale` (`Locale.setDefault(Locale.GERMANY)` → still `0.95`, restored after); `knowledgeGroupsByDayPart` (3 morning launches of A, 2 evening of B, `zone = UTC`); `knowledgeSkipsUninstalledApps`; `knowledgeListsCorrectionsHeaviestFirstAndQueriesNewestFirst`.
- [ ] **Step 2: Run** `./gradlew :engine:search:test` → FAIL.
- [ ] **Step 3: Implement** `Explain.kt`.
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `feat(search): Why this? lines and the search slice of What Ghostdeck knows`.

### Task 6: Android adapters: contacts, capabilities, lexicon, Usage Access, dial and SMS

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/commandbar/AndroidContacts.kt`, `CapabilityProbe.kt`, `LexiconLoader.kt`, `UsageAccess.kt`
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/commandbar/ActionRunner.kt`, `app/src/main/AndroidManifest.xml`, `PRIVACY.md`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/commandbar/AndroidContactsTest.kt`, `CapabilityProbeTest.kt`, `LexiconAssetTest.kt`, `UsageAccessTest.kt`, `ActionRunnerTest.kt`

**Interfaces:**
- Consumes: Task 2 `SearchContact`, `ContactNumber`, `Dial`, `Sms`, `AllowContactsSearch`; Task 3 `Lexicon`; `GhostdeckJson`.
- Produces:
  ```kotlin
  class AndroidContacts(private val context: Context, private val clock: () -> Long = System::currentTimeMillis) {
      fun granted(): Boolean
      fun contacts(force: Boolean = false): List<SearchContact>   // empty without READ_CONTACTS; cached 5 min like ShortcutIndex; @Synchronized
  }
  data class PhoneRow(val contactId: Long, val name: String, val number: String, val label: String)
  fun groupPhones(rows: List<PhoneRow>): List<SearchContact>       // one contact per id; numbers equal after removing spaces, dashes, dots and parentheses collapse to one
  class CapabilityProbe(private val context: Context) {
      fun capabilities(apps: List<AppEntry>): Map<AppKey, Set<String>>   // by packageName, applied to every AppKey of that package
  }
  object LexiconLoader { fun load(context: Context): Lexicon }   // assets/lexicon/en.json; a broken asset → Lexicon() and a Log.w
  class UsageAccess(private val context: Context) {
      fun granted(): Boolean                                        // AppOpsManager OPSTR_GET_USAGE_STATS == MODE_ALLOWED
      fun read(now: Long): Map<String, List<Long>>?                 // null when not granted or on SecurityException
      fun settingsIntent(): Intent                                  // Settings.ACTION_USAGE_ACCESS_SETTINGS
  }
  ```
- Probes (one row per capability; a package has a capability when any probe matches it):

  | Capability | Probe |
  |---|---|
  | camera | `MediaStore.ACTION_IMAGE_CAPTURE` |
  | video_capture | `MediaStore.ACTION_VIDEO_CAPTURE` |
  | maps | `VIEW geo:0,0`, or category `CATEGORY_MAPS` |
  | browser | `VIEW http://example.com` with `CATEGORY_BROWSABLE` |
  | email | `SENDTO mailto:`, or main selector `CATEGORY_APP_EMAIL` |
  | messaging | `SENDTO smsto:`, or main selector `CATEGORY_APP_MESSAGING` |
  | phone | `DIAL tel:` |
  | contacts / calendar / calculator / gallery / music / store | main selector `CATEGORY_APP_CONTACTS` / `_CALENDAR` / `_CALCULATOR` / `_GALLERY` / `_MUSIC` / `_MARKET` |
  | clock | `AlarmClock.ACTION_SET_ALARM` |
  | pdf | `VIEW` with type `application/pdf` |
  | settings | `Settings.ACTION_SETTINGS` |
  | gallery, music, video, games, social, news, productivity | also `ApplicationInfo.category` `IMAGE`, `AUDIO`, `VIDEO`, `GAME`, `SOCIAL`, `NEWS`, `PRODUCTIVITY` |
- Usage read: `queryUsageStats(INTERVAL_DAILY, now − 14 d, now)`. A package counts on a bucket's day when `totalTimeInForeground ≥ 60_000`. The value is that day's start in the system zone.
- ActionRunner:
  - `Dial` → `Intent(ACTION_DIAL, Uri.fromParts("tel", number, null))`.
  - `Sms` → `Intent(ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).putExtra("sms_body", body)`.
  - Both go through `start()`. `AllowContactsSearch` → `false`.
- Manifest:
  - `<uses-permission android:name="android.permission.READ_CONTACTS" />` and `<uses-permission android:name="android.permission.PACKAGE_USAGE_STATS" tools:ignore="ProtectedPermissions" />`.
  - Queries for `DIAL` with `tel`, `SENDTO` with `mailto`, `VIDEO_CAPTURE`, `VIEW geo`, `VIEW application/pdf`. The main-selector categories need none: launcher visibility already covers those apps.
  - Comments say each is for the Command Bar.
- PRIVACY.md, two rows:
  - **Contacts (opt-in)**: `READ_CONTACTS`, asked only when you switch on contact search or tap "Allow contacts search". Names and numbers are read when the bar opens, kept in memory only, and never written to disk.
  - **Usage Access (opt-in)**: granted only by you in Android's settings, read at most every 15 minutes while the bar is open, which days each app was used and nothing else. Switching it off, or revoking it, deletes what was read.

- [ ] **Step 1: Write failing tests** (Robolectric `@Config(sdk = [35])`):
  - `AndroidContactsTest.contactsWithoutPermissionAreEmpty`.
  - `groupPhonesMergesOneContactAndDuplicateNumbers` (`"555-0100"` and `"555 0100"` → one number).
  - `CapabilityProbeTest.imageCaptureMeansCamera` (`ShadowPackageManager` resolve info for `IMAGE_CAPTURE` in package `x.cam` → `camera` for x.cam's key).
  - `gameCategoryMeansGames`.
  - `LexiconAssetTest.everyCapabilityIsProbedAndThereAreEnoughWords` (decode `src/main/assets/lexicon/en.json` with `GhostdeckJson`; capabilities ⊆ the probe set; ≥ 250 words; every word lowercase and non-blank).
  - `UsageAccessTest.readWithoutAccessReturnsNull`.
  - `readKeepsDaysWithAMinuteOfUse` (`ShadowAppOpsManager` allowed, `ShadowUsageStatsManager` daily stats: 2 min on day 1, 10 s on day 2 → only day 1).
  - `ActionRunnerTest.dialOpensTheDialerWithTheNumber` (the started intent is `ACTION_DIAL` with `tel:` data).
  - `smsCarriesTheBody`.
  - `allowContactsIsNotAnIntent`.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*AndroidContactsTest' --tests '*CapabilityProbeTest' --tests '*LexiconAssetTest' --tests '*UsageAccessTest' --tests '*ActionRunnerTest'` → the new tests FAIL.
- [ ] **Step 3: Implement** the four adapters, the ActionRunner branches, the manifest entries and the PRIVACY.md rows.
- [ ] **Step 4: Run** the same command → PASS. Then `bash tools/tests/test-charter-sync.sh` → `ok` ×3 (the charter itself is unchanged), and `./gradlew :app:lintDebug` → no new errors.
- [ ] **Step 5: Commit** `feat(commandbar): contacts, capability probing, lexicon asset and Usage Access adapters; dial and SMS`.

### Task 7: Recorder: picks, kept queries, usage sync and learning off

**Files:**
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/commandbar/SignalsRecorder.kt`
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/commandbar/UsageSync.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/commandbar/SignalsRecorderTest.kt`, `UsageSyncTest.kt`

**Interfaces:**
- Consumes: Task 1 model functions; Task 6 `UsageAccess`; `normalize` (public in `:engine:search`).
- Produces:
  ```kotlin
  class SignalsRecorder(store, io, scope, clock = System::currentTimeMillis,
                        private val learning: () -> Boolean = { true },
                        private val keepHistory: () -> Boolean = { false }) {
      fun record(key: AppKey)                                         // no-op while !learning()
      fun recordPick(query: String, index: Int, result: SearchResult) // while learning(): a correction when index > 0 and kind is APP, SHORTCUT or SETTING; recordQuery(query) when keepHistory()
      fun mergeUsage(days: Map<String, List<Long>>)
      fun dropUsage()
      fun removeCorrection(query: String, target: String)
      fun clearQueries()
      fun forgetEverything()                                          // store.clear() and an empty state
  }
  class UsageSync(private val access: UsageAccess, private val recorder: SignalsRecorder,
                  private val enabled: () -> Boolean, private val clock: () -> Long = System::currentTimeMillis) {
      fun onBarOpened()   // enabled & granted & 15 min since the last read → recorder.mergeUsage(read); not enabled or not granted → recorder.dropUsage()
      fun onResume()      // not enabled or not granted → recorder.dropUsage()
  }
  ```
- Every mutation goes through the same `pending`/`loaded` path as `record`: a change made before the file loads is replayed onto it. Each one saves on `io`.
- Corrections are keyed by `normalize(query)`.

- [ ] **Step 1: Write failing tests**: `SignalsRecorderTest.learningOffRecordsNothing` (`learning = { false }`, seeded signals: after `record` and `recordPick(index = 2)` both `signals.value` and a fresh `store.load()` equal the seeded signals); `pickBelowTheTopRecordsACorrection`; `topPickRecordsNoCorrection`; `contactPicksRecordNoCorrection` (CONTACT, CALL and SMS rows at index 1 → no correction); `queriesAreKeptOnlyWithKeepHistory`; `forgetEverythingDeletesTheFile`; `picksBeforeLoadAreReplayed`; `UsageSyncTest.readsAtMostEvery15Minutes` (a fake clock: two opens 5 min apart → one read; 16 min later → a second); `revokedAccessDropsUsageOnNextSync` (usage present, access now refused → `onResume` leaves `usage` empty); `switchedOffDropsUsage`.
  - `UsageAccess` is a final class: give `UsageSync` an `access: () -> Map<String, List<Long>>?` and a `granted: () -> Boolean` instead, if faking it is awkward. Record that choice in the ledger.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*SignalsRecorderTest' --tests '*UsageSyncTest'` → FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `feat(commandbar): record picks and kept searches, sync Usage Access, honour learning off`.

### Task 8: The bar: Why this?, the Allow row, recent searches and the dock pill

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/commandbar/WhyThisSheet.kt`, `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/DockSearchPill.kt`
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/commandbar/CommandBar.kt`, `CommandBarDeps.kt`, `app/src/main/kotlin/net/cybercoretech/ghostdeck/home/HomeScreen.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/commandbar/CommandBarTest.kt`, `app/src/test/kotlin/net/cybercoretech/ghostdeck/home/HomeCommandBarTest.kt`

**Interfaces:**
- Consumes: Task 5 `whyLines`; Task 2 `AllowContactsSearch`; Task 7 `recordPick` (through deps).
- Produces:
  ```kotlin
  class CommandBarDeps(engine, context, run, refreshShortcuts,          // M3a fields unchanged; refreshShortcuts now "refresh what the bar searches"
      val onPicked: (query: String, index: Int, result: SearchResult) -> Unit = { _, _, _ -> },
      val recentQueries: () -> List<String> = { emptyList() },
      val allowContacts: () -> Unit = {},
  )
  // CommandBar gains: recentQueries: List<String> = emptyList(), onLongPressResult: (SearchResult) -> Unit = { it.app?.let(onLongPressApp) }
  // onRun gains the row index: onRun: (SearchResult, Int, Rect?) -> Unit   (apps-view taps pass -1)
  @Composable fun WhyThisSheet(result: SearchResult, onDismiss: () -> Unit)   // tag "why-this"; title, then one Text per whyLines line (mono)
  @Composable fun DockSearchPill(onOpen: () -> Unit, modifier: Modifier = Modifier)  // tag "dock-search-pill"; "❯ search", 48 dp tall, TalkBack "Open the Command Bar"
  // ItemMenuHost gains: onWhyThis: (() -> Unit)? = null   → a "Why this?" first row when set
  ```
- Behaviour:
  - Long-pressing a result row with an app opens the item menu with a **Why this?** first row. Any other row opens `WhyThisSheet` directly. Apps-view tiles keep the plain menu.
  - Running a row reports `deps.onPicked(query, index, result)` before the action runs, for every row with an action (index ≥ 0).
  - `AllowContactsSearch` → `deps.allowContacts()`, and the bar stays open.
  - With nothing typed and `recentQueries` not empty: a `SEARCHES` label and up to 3 chips (tags `recent-search-<i>`) above RECENT. A tap calls `state.onQuery(text)`.
  - With `state.prefs.dockSearchPill`, `DockSearchPill` sits right above `Dock(...)` in HomeScreen, even when the dock has no items. A tap opens the bar like swipe-up does (`openBar("")`).

- [ ] **Step 1: Write failing tests**: `CommandBarTest.longPressingACalcRowShowsWhyThis` (sheet shows `"Command: calculator"`); `pickingTheSecondResultReportsItsIndex` (↑ then Enter → `onRun(_, 1, _)`); `recentSearchesFillTheInput`; `noSearchChipsWithoutHistory`; `HomeCommandBarTest.appResultMenuOffersWhyThis`; `allowContactsRowAsksForAccessAndKeepsTheBar` (an engine row with `AllowContactsSearch` → `allowContacts` called once, `command-bar` still shown); `pickIsReportedBeforeTheBarCloses`; `dockPillOpensTheBarOnlyWhenOn` (pref off → no `dock-search-pill`; on → tap → `command-bar` shown); `learningOffHidesRecent` (a context with `learning = false` and launches → no `command-recent`).
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*CommandBarTest' --tests '*HomeCommandBarTest'` → FAIL.
- [ ] **Step 3: Implement.** The existing M3a CommandBar/HomeCommandBar/EditMode/HomeScreen tests must keep passing (update their `onRun` lambdas for the new index parameter only).
- [ ] **Step 4: Run** `./gradlew :app:testDebugUnitTest` → PASS.
- [ ] **Step 5: Commit** `feat(commandbar): Why this?, the allow-contacts row, recent searches and the dock search pill`.

### Task 9: "Search & suggestions" settings, What Ghostdeck knows, and wiring

**Files:**
- Create: `app/src/main/kotlin/net/cybercoretech/ghostdeck/settings/SearchKnowsPage.kt`
- Modify: `app/src/main/kotlin/net/cybercoretech/ghostdeck/settings/SettingsScreen.kt`, `app/src/main/kotlin/net/cybercoretech/ghostdeck/GhostdeckApp.kt`, `app/src/main/kotlin/net/cybercoretech/ghostdeck/MainActivity.kt`
- Test: `app/src/test/kotlin/net/cybercoretech/ghostdeck/settings/SearchSettingsTest.kt`

**Interfaces:**
- Consumes: Tasks 1–8.
- Produces: `SettingsScreen` gains parameters, all defaulted so existing call sites and tests compile:
  ```kotlin
  contactsGranted: Boolean = false, usageAccessGranted: Boolean = false,
  searchKnowledge: SearchKnowledge? = null,
  onRequestContacts: () -> Unit = {}, onOpenUsageAccess: () -> Unit = {},
  onClearSearchHistory: () -> Unit = {}, onRemoveCorrection: (Correction) -> Unit = {}, onForgetSearch: () -> Unit = {},
  ```
- Section **"Search & suggestions"** (tag `section-search & suggestions`), after "Home", in this order. One section only (design §3 anti-goal).
  - **Learning**: `searchLearning`. *"Rank results by what you open and when. Off: plain matching, nothing recorded."*
  - **Keep search history**: `searchKeepHistory`. Off also calls `onClearSearchHistory`. *"Show your last few searches when the bar opens. Searches for people are never kept."*
  - **Clear search history**: a button, `onClearSearchHistory`.
  - **Search contacts**: on with `contactsGranted` sets the pref. On without it calls `onRequestContacts` and leaves the pref to MainActivity's result. Off clears the pref. *"Find people for call and text. To take the permission back, use Android's app settings."*
  - **Better suggestions (Usage Access)**: on sets the pref and, without `usageAccessGranted`, calls `onOpenUsageAccess`. While on but not granted, the row's subtitle reads *"Not allowed yet: tap to open Usage Access"*. *"Lets Ghostdeck see which days you used each app, including apps opened outside Ghostdeck. Read on the phone only, at most every 15 minutes."*
  - **Search pill in the dock**: `dockSearchPill`.
  - **What Ghostdeck knows → Search**: a `NavRow` (tag `search-knows`) to a new page `PAGE_SEARCH_KNOWS`, titled "What Ghostdeck knows".
    - Shows: top apps per day part, the frecency list, the corrections (each with a Remove button, tag `remove-correction-<i>`), recent searches, and "Usage Access data for N apps" when N > 0.
    - **Reset** (tag `search-reset`): the first tap turns it into "Tap again to erase everything"; the second calls `onForgetSearch`.
- Wiring:
  - **AppContainer**:
    - `SearchEngine` gets the four scorers.
    - `SignalsRecorder` gets `learning`/`keepHistory` lambdas reading `@Volatile` prefs that MainActivity pushes in, the way `iconStyle` is pushed today.
    - New fields: `contacts = AndroidContacts(app)`, `capabilities = CapabilityProbe(app)`, `usageAccess = UsageAccess(app)`, `usageSync`, and `lexicon` (loaded lazily on `io`).
  - **MainActivity**:
    - **Contacts permission**: a `RequestPermission` launcher for `READ_CONTACTS`. On grant it sets `searchContacts = true` and reloads contacts with `force = true` into `engine.indexContacts`. On deny nothing changes.
    - **Re-index**: the `LaunchedEffect` also passes the lexicon and `capabilities.capabilities(searchable)` to `index`.
    - **`refreshShortcuts`** also reloads contacts when `contactsAccess` (cached) and calls `usageSync.onBarOpened()` on io.
    - **`onResume`** refreshes `contactsGranted`/`usageAccessGranted` state and calls `usageSync.onResume()`.
    - **The `context` lambda** sets `learning`, `contactsAccess = prefs.searchContacts && contacts.granted()` and the system zone.
    - **Bar callbacks**: `onPicked` → `signals.recordPick`; `recentQueries` → the last 3 kept queries, newest first; `allowContacts` → the permission launcher.
    - **Settings**: gets `searchKnowledge(signals.value, labels, now, zone)`, computed when the settings page is shown.

- [ ] **Step 1: Write failing tests**: `SearchSettingsTest.searchSectionTogglesWriteThePrefs` (learning, keep history, pill); `keepHistoryOffClearsHistory`; `searchContactsAsksWhenNotGranted` (`onRequestContacts` called, pref unchanged); `searchContactsOnWhenGranted`; `usageAccessOpensTheSystemScreenWhenNotGranted`; `whatGhostdeckKnowsListsAndRemovesCorrections`; `resetNeedsASecondTap`.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*SearchSettingsTest'` → FAIL.
- [ ] **Step 3: Implement** the section, the page and the wiring.
- [ ] **Step 4: Run** `./gradlew :app:testDebugUnitTest` → PASS (every existing test included).
- [ ] **Step 5: Commit** `feat(settings): Search & suggestions with What Ghostdeck knows; wire contacts, lexicon and Usage Access`.

### Task 10: Full gate, device pass, docs, PR

**Files:**
- Modify: `README.md`, `docs/screenshots/` (new `command-bar-why.png`, `settings-search.png`), `~/Wiki/src/tools/ghostdeck.md`, `~/Vaults/blackbox-notes/Projects/Ghostdeck.md`, local `AGENT_HANDOFF.md` (not committed)

- [ ] **Step 1: Gate.** Run:
  - `for t in tools/tests/test-*.sh; do bash "$t"; done`
  - `./gradlew assembleDebug testDebugUnitTest lint assembleRelease`
  - `tools/privacy-gate.sh apk app/build/outputs/apk/release/app-release-unsigned.apk`, `tools/privacy-gate.sh mapping < app/build/outputs/mapping/release/mapping.txt`, `tools/privacy-gate.sh gradle releaseRuntimeClasspath` (and the debug APK/classpath, as CI does).

  Expected: every command exits 0, the APK gate says "no INTERNET", and the LatencyTest line is p95 < 16 ms. Record the test totals.
- [ ] **Step 2: Device pass** on the tablet, after the owner unlocks it.
  - **Setup**: `adb -s 6169efb3 install -r app/build/outputs/apk/debug/app-debug.apk`, animator scale 0, stay-on.
  - **Phrases and permissions**:
    - `call` + a name → the Allow row → the permission prompt → allow → contact rows, without names in screenshots.
    - Tap one → the dialer opens with the number; Back, no call.
    - `text <name> hi` → the SMS composer has `hi`; Back, no send.
    - `remind me in 1m` → the AOSP Clock timer (pick it in the chooser, never "Always"); stop it.
  - **Search**:
    - `selfie` → the camera apps.
    - `sig` → no weak padding rows.
    - Long-press a row → Why this? (screenshot `command-bar-why.png`).
    - Pick the second result for a query twice → it rises to first.
  - **Settings**:
    - Turn Usage Access on → the system screen opens; grant it, come back, open the bar; What Ghostdeck knows shows "Usage Access data for N apps".
    - Revoke it in Android settings → resume → the line is gone.
    - Learning off → Recent is empty.
    - Dock pill on → tap opens the bar.
    - Screenshot `settings-search.png`.
  - **Restore**: turn Learning and the pill back to how the owner had them, revoke Usage Access and contacts if the owner had not granted them before, animator scale 1.0, stay-on false.
  - Ledger every finding; fix any bug found TDD-first (RED → GREEN) before going on.
- [ ] **Step 3: Docs.**
  - **README**: status line, a short "Smarter search (M3b)" list, the two screenshots.
  - **Wiki page and vault note**: an M3b paragraph each.
  - **AGENT_HANDOFF.md**: "Current state", with what was and wasn't device-verified.
- [ ] **Step 4: Commit and PR.**
  - Commit `docs: M3b smarter search`.
  - Push `feat/m3b-smarter-search` (a new branch, no force).
  - Open the PR "M3b: smarter search" with what / why / how verified and "Calls I made". End it with `🤖 Generated with [Claude Code](https://claude.com/claude-code)`.
  - Watch CI until green. **Do not merge**: the owner merges.
