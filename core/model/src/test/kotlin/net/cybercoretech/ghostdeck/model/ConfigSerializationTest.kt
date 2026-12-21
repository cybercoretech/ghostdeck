package net.cybercoretech.ghostdeck.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigSerializationTest {
    private val k = AppKey("p.a", "C", 0)

    private fun sample(): GhostdeckConfig {
        val items = listOf(
            Placed(AppItem("a", k, "Alpha", LaunchApp(AppKey("p.b", "C", 10))), cell(0, 0)),
            Placed(ShortcutItem("s", "p.c", "sc1", 0, "Short", LaunchShortcut("p.d", "sc2", 0)), Cell(3, 1)),
            Placed(
                FolderItem("f", "Fold", listOf(AppItem("c1", k, swipeUp = ShowShortcuts), AppItem("c2", AppKey("p.e", "C", 0)))),
                cell(2, 2),
            ),
        )
        val layout = Layout(
            pages = listOf(Page(items)),
            dock = Dock(listOf(AppItem("d", k), null, null)),
            hidden = setOf(AppKey("p.h", "C", 0)),
        )
        return GhostdeckConfig(decks = listOf(Deck("d1", "Home", "h", 0xFFA78BFAL, layout)), activeDeckId = "d1")
    }

    @Test fun roundTripsEveryItemAndActionSubtype() {
        val cfg = sample()
        val text = GhostdeckJson.encodeToString(cfg)
        assertEquals(cfg, GhostdeckJson.decodeFromString<GhostdeckConfig>(text))
    }

    @Test fun jsonShape() {
        val text = GhostdeckJson.encodeToString(sample())
        val root = Json.parseToJsonElement(text).jsonObject
        assertEquals("1", root["schema"]!!.jsonPrimitive.content)
        assertTrue(types(text).containsAll(setOf("app", "shortcut", "folder", "launchApp", "launchShortcut", "shortcutList")))
    }

    @Test fun ignoresUnknownKeys() {
        val text = GhostdeckJson.encodeToString(sample()).replaceFirst("{", "{\"futureField\": 1,")
        assertEquals(sample(), GhostdeckJson.decodeFromString<GhostdeckConfig>(text))
    }

    @Test fun roundTripsWidgetItems() {
        val t = TileItem("t", TileKind.NEXT_ALARM, "mono", "n", WidgetFrame(false, 0.5f, 8), WidgetVisibility.VOID)
        val w = AppWidgetItem("w", 42, "p.x/.W", 0, WidgetFrame(), WidgetVisibility.VOID)
        val s = StackItem("s", listOf(t, w), 1, true)
        val a = AppItem("a", k, purposeOverride = Purpose.GO)
        val layout = Layout(pages = listOf(Page(listOf(Placed(t, cell(0, 0, 2, 1)), Placed(s, cell(0, 2, 4, 2)), Placed(a, cell(4, 0))))))
        val cfg = GhostdeckConfig(decks = listOf(Deck("d1", "Home", "h", null, layout)), activeDeckId = "d1")
        val text = GhostdeckJson.encodeToString(cfg)
        assertEquals(cfg, GhostdeckJson.decodeFromString<GhostdeckConfig>(text))
        assertTrue(types(text).containsAll(setOf("appWidget", "tile", "stack")))
    }

    @Test fun m1ConfigDecodesUnchanged() {
        val m1 = """
        {"schema":1,"activeDeckId":"d1","decks":[{"id":"d1","name":"Home","icon":"h","layout":{
          "grid":{"cols":5,"rows":6},
          "pages":[{"placed":[
            {"item":{"type":"app","id":"a","app":{"packageName":"p.a","className":"C","userSerial":0},"customLabel":"Alpha"},"cell":{"x":0,"y":0,"spanX":2,"spanY":2}},
            {"item":{"type":"shortcut","id":"s","packageName":"p.c","shortcutId":"sc1","userSerial":0,"label":"Short"},"cell":{"x":3,"y":1,"spanX":2,"spanY":2}},
            {"item":{"type":"folder","id":"f","name":"Fold","children":[
              {"type":"app","id":"c1","app":{"packageName":"p.a","className":"C","userSerial":0}},
              {"type":"app","id":"c2","app":{"packageName":"p.e","className":"C","userSerial":0}}]},"cell":{"x":4,"y":4,"spanX":2,"spanY":2}}
          ]}],
          "dock":{"items":[{"type":"app","id":"d","app":{"packageName":"p.a","className":"C","userSerial":0}},null,null,null,null]},
          "hidden":[]}}],
         "prefs":{"iconPack":null,"badges":false,"onboardingDone":true,"themePack":"ghostdeck","fineGrid":false,"swipeMarks":true,"labsUnlocked":false,"debugGridBounds":false}}
        """.trimIndent()
        val cfg = GhostdeckJson.decodeFromString<GhostdeckConfig>(m1)
        val items = cfg.decks[0].layout.pages[0].placed.map { it.item }
        assertEquals(listOf("a", "s", "f"), items.map { it.id })
        assertEquals(null, (items[0] as AppItem).purposeOverride)
        val again = GhostdeckJson.decodeFromString<GhostdeckConfig>(GhostdeckJson.encodeToString(cfg))
        assertEquals(items, again.decks[0].layout.pages[0].placed.map { it.item })
        assertEquals(cfg, again)
    }

    private fun types(text: String): Set<String> {
        val out = mutableSetOf<String>()
        fun walk(e: kotlinx.serialization.json.JsonElement) {
            when (e) {
                is JsonObject -> {
                    e["type"]?.jsonPrimitive?.content?.let(out::add)
                    e.values.forEach(::walk)
                }
                is kotlinx.serialization.json.JsonArray -> e.forEach(::walk)
                else -> Unit
            }
        }
        walk(Json.parseToJsonElement(text))
        return out
    }

    @Test fun oldConfigPagesDecodeAsNotExplicit() {
        val old = """
        {"schema":1,"activeDeckId":"d1","decks":[{"id":"d1","name":"Home","icon":"h","layout":{
          "grid":{"cols":5,"rows":6},
          "pages":[{"placed":[]}],
          "dock":{"items":[null,null,null,null,null]},
          "hidden":[]}}]}
        """.trimIndent()
        val cfg = GhostdeckJson.decodeFromString<GhostdeckConfig>(old)
        assertEquals(false, cfg.decks[0].layout.pages[0].addedByUser)
    }

    @Test fun m1ConfigWithBadgesTrueMigratesToDot() {
        val m1 = GhostdeckJson.decodeFromString<Prefs>("""{"badges":true}""")
        val migrated = m1.migrateBadgeStyle()
        assertEquals(BadgeStyle.DOT, migrated.badgeStyle)
        assertEquals(null, migrated.badges)
    }

    @Test fun m1ConfigWithBadgesFalseMigratesToOff() {
        val m1 = GhostdeckJson.decodeFromString<Prefs>("""{"badges":false}""")
        val migrated = m1.migrateBadgeStyle()
        assertEquals(BadgeStyle.OFF, migrated.badgeStyle)
        assertEquals(null, migrated.badges)
    }

    @Test fun aChosenBadgeStyleIsNotOverwrittenByTheLegacyFlag() {
        val chosen = Prefs(badges = true, badgeStyle = BadgeStyle.NUMERIC)
        val migrated = chosen.migrateBadgeStyle()
        assertEquals(BadgeStyle.NUMERIC, migrated.badgeStyle)
        assertEquals(null, migrated.badges)
    }

    @Test fun aChosenBadgeStyleSurvivesLegacyBadgesFalse() {
        listOf(BadgeStyle.DOT, BadgeStyle.NUMERIC).forEach { style ->
            val migrated = Prefs(badges = false, badgeStyle = style).migrateBadgeStyle()
            assertEquals(style, migrated.badgeStyle)
            assertEquals(null, migrated.badges)
        }
    }

    @Test fun anAlreadyMigratedConfigIsANoOp() {
        val prefs = Prefs(badges = null, badgeStyle = BadgeStyle.NUMERIC)
        assertSame(prefs, prefs.migrateBadgeStyle())
    }

    @Test fun badgeStyleRoundTrips() {
        BadgeStyle.entries.forEach { style ->
            val prefs = Prefs(badgeStyle = style)
            assertEquals(prefs, GhostdeckJson.decodeFromString<Prefs>(GhostdeckJson.encodeToString(prefs)))
        }
    }

    @Test fun m2PrefsDefaultOffAndRoundTrip() {
        val m1Prefs = """{"iconPack":null,"badges":false,"onboardingDone":true}"""
        val p = GhostdeckJson.decodeFromString<Prefs>(m1Prefs)
        assertEquals("system", p.iconStyle)
        assertEquals(false, p.leftPanel)
        val on = p.copy(iconStyle = "spectral", leftPanel = true)
        assertEquals(on, GhostdeckJson.decodeFromString<Prefs>(GhostdeckJson.encodeToString(on)))
    }

    @Test fun m3bConfigLoadsWithEmptyGroups() {
        val m3b = """{"schema":1,"decks":[{"id":"d","name":"D","icon":"h","layout":{}}],"activeDeckId":"d",
            "prefs":{"searchLearning":true,"dockSearchPill":false}}"""
        val cfg = GhostdeckJson.decodeFromString<GhostdeckConfig>(m3b)
        assertEquals(SmartGroups(), cfg.groups)
        assertEquals("subtle", cfg.prefs.textures)
    }

    @Test fun smartFolderRoundTrips() {
        val layout = Layout(pages = listOf(Page(listOf(Placed(SmartFolderItem("sf", "social"), Cell(0, 0))))))
        val cfg = GhostdeckConfig(
            decks = listOf(Deck("d", "D", "h", null, layout)), activeDeckId = "d",
            groups = SmartGroups().addRule("Mine", "package^=org.", "r1").pin("social", AppKey("p", "c", 0)),
        )
        val text = GhostdeckJson.encodeToString(GhostdeckConfig.serializer(), cfg)
        assertTrue(text, text.contains("\"smartFolder\""))
        assertEquals(cfg, GhostdeckJson.decodeFromString<GhostdeckConfig>(text))
    }

    @Test fun configWithoutDeckFieldsLoads() {
        val json = """{"schema":1,"decks":[{"id":"home","name":"Home","icon":"home","layout":{}}],"activeDeckId":"home","prefs":{}}"""
        val c = GhostdeckJson.decodeFromString(GhostdeckConfig.serializer(), json)
        val d = c.decks.single()
        assertTrue(d.rules.isEmpty() && d.dimmed.isEmpty() && d.searchBoost.isEmpty())
        assertTrue(c.prefs.deckChip)
    }

    @Test fun rulesAndStateRoundTrip() {
        val rules = listOf(
            DeckRule(listOf(TimeWindow(540, 1020, setOf(1, 2, 3, 4, 5)), WifiSsid(null))),
            DeckRule(listOf(BluetoothDevice("AA:BB", "Car"), Charging, Headphones)),
        )
        val cfg = GhostdeckConfig(decks = listOf(Deck("home", "Home", "home", layout = Layout(), rules = rules, dimmed = setOf(k), searchBoost = setOf(k))), activeDeckId = "home")
        assertEquals(cfg, GhostdeckJson.decodeFromString(GhostdeckConfig.serializer(), GhostdeckJson.encodeToString(GhostdeckConfig.serializer(), cfg)))
        val state = DeckState(
            DeckPin("car", PinAt(5L), 1L),
            listOf(DeckSwitch(2L, "home", "car", "Picked by you")),
        )
        for (pin in listOf(PinAt(5L), PinNextChange(setOf("work")), PinForever)) {
            val s = state.copy(pin = state.pin!!.copy(until = pin))
            assertEquals(s, GhostdeckJson.decodeFromString(DeckState.serializer(), GhostdeckJson.encodeToString(DeckState.serializer(), s)))
        }
    }
}
