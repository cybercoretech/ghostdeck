package net.cybercoretech.ghostdeck.home

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.CatalogEvent
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.data.ConfigStore
import net.cybercoretech.ghostdeck.data.LoadResult
import net.cybercoretech.ghostdeck.edit.DragSource
import net.cybercoretech.ghostdeck.edit.DropZone
import net.cybercoretech.ghostdeck.edit.EditController
import net.cybercoretech.ghostdeck.model.AppItem
import net.cybercoretech.ghostdeck.model.Target
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.Deck
import net.cybercoretech.ghostdeck.model.Dock
import net.cybercoretech.ghostdeck.model.GhostdeckConfig
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.Page
import net.cybercoretech.ghostdeck.model.Placed
import net.cybercoretech.ghostdeck.model.allAppKeys
import net.cybercoretech.ghostdeck.model.cell
import net.cybercoretech.ghostdeck.platform.DefaultAppsResolver
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.model.StackItem
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.TileKind
import net.cybercoretech.ghostdeck.model.remove
import net.cybercoretech.ghostdeck.model.findItem
import net.cybercoretech.ghostdeck.testutil.FakeHostOps
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dispatcher = UnconfinedTestDispatcher()
    private val catalog = FakeCatalog()
    private val phone = AppKey("com.phone", "com.phone.Main", 0)
    private val maps = AppKey("com.maps", "com.maps.Main", 0)
    private val vault = AppKey("com.vault", "com.vault.Main", 10)
    private lateinit var store: ConfigStore

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        store = ConfigStore(File(tmp.root, "config"))
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private val badgeFlow = kotlinx.coroutines.flow.MutableStateFlow<Map<String, Int>>(emptyMap())

    private fun vm(defaults: List<AppKey> = listOf(phone)) =
        HomeViewModel(store, catalog, DefaultAppsResolver { defaults }, dispatcher, badgeFlow)

    private fun entry(key: AppKey, profile: ProfileKind = ProfileKind.PERSONAL) = AppEntry(key, key.packageName, profile)

    private fun seed(layout: Layout) {
        store.save(GhostdeckConfig(decks = listOf(Deck("home", "Home", "home", layout = layout)), activeDeckId = "home"))
    }

    private fun saved(): Layout =
        ((store.load() as LoadResult.Loaded).config.decks.single().layout)

    @Test fun unreadableConfigIsNotOverwritten() {
        store.file.apply { parentFile!!.mkdirs(); mkdir() } // readText() throws IOException
        val vm = vm()
        assertTrue(store.file.isDirectory)
        assertTrue(store.file.parentFile!!.list()!!.none { it.startsWith("config.corrupt-") })
        assertNotNull(vm.state.value.loadIssue)
        assertTrue(vm.state.value.loaded)
    }

    @Test fun unreadableConfigIsNeverOverwrittenByLaterSaves() {
        // A real file with real content that cannot be read (as after a transient I/O error).
        val dir = File(tmp.root, "unreadable").apply { mkdirs() }
        val original = """{"schema":1,"keep":"this exact text"}"""
        File(dir, "config.json").writeText(original)
        store = ConfigStore(dir, reader = { throw java.io.IOException("EIO") })
        val vm = vm()
        assertNotNull(vm.state.value.loadIssue)
        assertTrue("no onboarding for a user who has a config", vm.state.value.prefs.onboardingDone)

        vm.updateLayout { it.copy(grid = net.cybercoretech.ghostdeck.model.GridSize(4, 5)) }
        vm.updatePrefs { it.copy(swipeMarks = false) }
        catalog.flow.tryEmit(CatalogEvent.Snapshot(0, ProfileKind.PERSONAL, listOf(entry(phone))))

        assertEquals(original, File(dir, "config.json").readText())
        assertEquals("edits still apply in memory", false, vm.state.value.prefs.swipeMarks)
        assertTrue(dir.list()!!.none { it.startsWith("config.corrupt-") || it.endsWith(".tmp") })
    }

    @Test fun missingConfigCreatesDefaultAndSaves() {
        val vm = vm()
        val dock = vm.state.value.layout.dock.items
        assertEquals(phone, (dock.first() as AppItem).app)
        assertNull(vm.state.value.loadIssue)
        assertEquals(vm.state.value.layout, saved())
    }

    @Test fun updatePrefsPersistsAndPublishes() {
        val vm = vm()
        assertTrue(vm.state.value.loaded)
        vm.updatePrefs { it.copy(onboardingDone = true, themePack = "terminal-ghost-alpha") }
        assertTrue(vm.state.value.prefs.onboardingDone)
        val reloaded = (store.load() as LoadResult.Loaded).config.prefs
        assertEquals("terminal-ghost-alpha", reloaded.themePack)
        assertTrue(reloaded.onboardingDone)
    }

    @Test fun updateGroupsPersistsAndPublishes() {
        val vm = vm()
        vm.updateGroups { it.copy(order = listOf("work")) }
        vm.updateGroups { it.copy(rules = listOf(net.cybercoretech.ghostdeck.model.RuleGroup("r1", "Mine", "label=x"))) }
        assertEquals(listOf("work"), vm.state.value.groups.order)
        val reloaded = (store.load() as LoadResult.Loaded).config.groups
        assertEquals(listOf("work"), reloaded.order)
        assertEquals("Mine", reloaded.rules.single().name)
    }

    @Test fun putGroupOnHomeAddsASmartFolder() {
        val vm = vm()
        vm.putGroupOnHome("social")
        val folder = vm.state.value.layout.pages.flatMap { it.placed }.map { it.item }
            .filterIsInstance<net.cybercoretech.ghostdeck.model.SmartFolderItem>().single()
        assertEquals("social", folder.groupId)
        assertEquals(vm.state.value.layout, saved())
    }

    @Test fun resizeGridMovesOverflowAndPersists() {
        seed(Layout(pages = listOf(Page(listOf(Placed(AppItem("a", maps), cell(4, 5)))))))
        val vm = vm()
        vm.resizeGrid(net.cybercoretech.ghostdeck.model.GridSize(3, 4))
        assertEquals(net.cybercoretech.ghostdeck.model.GridSize(3, 4), vm.state.value.layout.grid)
        assertEquals(setOf(maps), vm.state.value.layout.allAppKeys())
        assertEquals(vm.state.value.layout, saved())
    }

    @Test fun resizeDockMovesOverflowToGrid() {
        val items = listOf(phone, maps, AppKey("com.c", "com.c.Main", 0)).mapIndexed { i, k -> AppItem("d$i", k) }
        seed(Layout(dock = Dock(items)))
        val vm = vm()
        vm.resizeDock(1)
        val layout = vm.state.value.layout
        assertEquals(1, layout.dock.items.size)
        assertEquals(listOf("d1", "d2"), layout.pages.flatMap { p -> p.placed.map { it.item.id } })
        assertEquals(layout, saved())
    }

    @Test fun corruptConfigSurfacesLoadIssue() {
        store.file.parentFile!!.mkdirs()
        store.file.writeText("{ not json")
        val vm = vm()
        assertNotNull(vm.state.value.loadIssue)
        assertEquals(phone, (vm.state.value.layout.dock.items.first() as AppItem).app)
        assertTrue("corrupt file is kept aside", store.file.parentFile!!.listFiles()!!.any { it.name.startsWith("config.corrupt-") })
    }

    @Test fun configWithoutActiveDeckIsReportedNotCrashed() {
        store.file.parentFile!!.mkdirs()
        store.file.writeText("""{"schema":1,"decks":[],"activeDeckId":"home"}""")
        val vm = vm()
        assertTrue(vm.state.value.loaded)
        assertTrue(vm.state.value.loadIssue!!.contains("config.corrupt-"))
        assertEquals(phone, (vm.state.value.layout.dock.items.first() as AppItem).app)
    }

    @Test fun dismissLoadIssueClearsIt() {
        store.file.parentFile!!.mkdirs()
        store.file.writeText("{ not json")
        val vm = vm()
        assertTrue(vm.state.value.loadIssue!!.contains("config.corrupt-"))
        vm.dismissLoadIssue()
        assertNull(vm.state.value.loadIssue)
    }

    @Test fun packageRemovedUpdatesAndPersists() {
        seed(Layout(pages = listOf(Page(listOf(Placed(AppItem("a", maps), cell(1, 1)))))))
        val vm = vm()
        catalog.flow.tryEmit(CatalogEvent.Snapshot(0, ProfileKind.PERSONAL, listOf(entry(maps))))
        assertEquals(setOf(maps), vm.state.value.layout.allAppKeys())
        catalog.flow.tryEmit(CatalogEvent.PackageRemoved(0, "com.maps"))
        assertTrue(vm.state.value.layout.allAppKeys().isEmpty())
        assertTrue(saved().allAppKeys().isEmpty())
    }

    @Test fun privateProfileLockKeepsItems() {
        seed(Layout(
            pages = listOf(Page(listOf(Placed(AppItem("v", vault), cell(0, 0))))),
            dock = Dock(listOf(AppItem("dv", vault), null, null)),
        ))
        val vm = vm()
        catalog.flow.tryEmit(CatalogEvent.Snapshot(10, ProfileKind.PRIVATE, listOf(entry(vault, ProfileKind.PRIVATE))))
        catalog.flow.tryEmit(CatalogEvent.ProfileAvailability(10, false))
        assertEquals(setOf(10L), vm.state.value.unavailableUsers)
        assertEquals("the UI learns it is Private Space, to hide it", ProfileKind.PRIVATE, vm.state.value.profiles[10L])
        assertEquals(setOf(vault), vm.state.value.layout.allAppKeys())
        assertEquals(setOf(vault), saved().allAppKeys())
        assertTrue(vm.state.value.layout.dock.items.first() is AppItem)
    }

    @Test fun updateLayoutPersistsToActiveDeck() {
        val vm = vm()
        vm.updateLayout { it.copy(pages = it.pages + Page()) }
        assertEquals(2, vm.state.value.layout.pages.size)
        assertEquals(2, saved().pages.size)
    }

    @Test fun packageRemovedDuringDragIsNotResurrected() {
        val dragged = AppItem("a", phone)
        seed(Layout(pages = listOf(Page(listOf(Placed(dragged, cell(0, 0)), Placed(AppItem("b", maps), cell(1, 1)))))))
        val vm = vm()
        catalog.flow.tryEmit(CatalogEvent.Snapshot(0, ProfileKind.PERSONAL, listOf(entry(phone), entry(maps))))

        val controller = EditController(vm.state.value.layout)
        controller.startDrag(DragSource.Existing("a"))
        assertTrue(controller.hover(DropZone.OnTarget(Target.Grid(0, cell(3, 3)))))
        val commit = controller.pendingTransform()

        catalog.flow.tryEmit(CatalogEvent.PackageRemoved(0, "com.maps"))
        controller.drop()
        vm.updateLayout(commit)

        assertEquals(setOf(phone), vm.state.value.layout.allAppKeys())
        assertEquals(setOf(phone), saved().allAppKeys())
        assertEquals(cell(3, 3), saved().pages[0].placed.single().cell)
    }

    private fun seedPrefs(badges: Boolean) {
        store.save(GhostdeckConfig(
            decks = listOf(Deck("home", "Home", "home", layout = Layout())), activeDeckId = "home",
            prefs = net.cybercoretech.ghostdeck.model.Prefs(badges = badges),
        ))
    }

    @Test fun badgesReachStateWhenPrefOn() {
        seedPrefs(badges = true)
        val vm = vm()
        badgeFlow.value = mapOf("com.phone/0" to 2)
        assertEquals(mapOf("com.phone/0" to 2), vm.state.value.badges)
    }

    @Test fun noDotWhenBadgesPrefOff() {
        seedPrefs(badges = false)
        val vm = vm()
        badgeFlow.value = mapOf("com.phone/0" to 2)
        assertTrue(vm.state.value.badges.isEmpty())
    }

    // ---- M2 widgets -------------------------------------------------------

    private fun aw(id: String, wid: Int) = AppWidgetItem(id, wid, "com.w/.W", 0L)

    @Test fun removingWidgetDeletesHostId() {
        val host = FakeHostOps(mutableSetOf(5, 6))
        val stack = StackItem("s", listOf(aw("m1", 6), TileItem("m2", TileKind.CLOCK)))
        seed(Layout(pages = listOf(Page(listOf(Placed(aw("w", 5), cell(0, 0, 2, 2)), Placed(stack, cell(2, 0, 2, 2)))))))
        val vm = HomeViewModel(store, catalog, DefaultAppsResolver { emptyList() }, dispatcher, badgeFlow, widgetHost = host)
        vm.updateLayout { it.remove("w") }
        assertEquals(listOf(5), host.deleted)
        vm.updateLayout { it.remove("s") }
        assertEquals("stack members' ids go too", listOf(5, 6), host.deleted)
        vm.updateLayout { it }
        assertEquals("moves and no-ops delete nothing", listOf(5, 6), host.deleted)
    }

    @Test fun orphanWidgetIdsDeletedOnStart() {
        val host = FakeHostOps(mutableSetOf(5, 9, 11, 12))
        val home = Layout(pages = listOf(Page(listOf(Placed(aw("w", 5), cell(0, 0, 2, 2))))))
        val work = Layout(pages = listOf(Page(listOf(Placed(aw("x", 9), cell(0, 0, 2, 2))))))
        store.save(GhostdeckConfig(decks = listOf(Deck("home", "Home", "h", layout = home), Deck("work", "Work", "w", layout = work)), activeDeckId = "home"))
        val logged = mutableListOf<List<Int>>()
        HomeViewModel(
            store, catalog, DefaultAppsResolver { emptyList() }, dispatcher, badgeFlow,
            widgetHost = host, inFlightWidgets = { setOf(11) }, logOrphans = { logged += it },
        )
        assertEquals("ids on every deck and the in-flight bind are kept", listOf(12), host.deleted)
        assertEquals("the dry run is logged once, before deleting", listOf(listOf(12)), logged)
    }

    @Test fun orphansNotDeletedWhenConfigUnreadable() {
        val host = FakeHostOps(mutableSetOf(5))
        store.file.apply { parentFile!!.mkdirs(); mkdir() }
        HomeViewModel(store, catalog, DefaultAppsResolver { emptyList() }, dispatcher, badgeFlow, widgetHost = host)
        assertTrue("defaults in memory are not the real layout", host.deleted.isEmpty())
    }

    @Test fun addedWidgetIsSavedBeforeTheCallback() {
        seed(Layout())
        val vm = vm(emptyList())
        var savedWhenCalled: Boolean? = null
        vm.addWidget(aw("new", 21), spanX = 4, spanY = 2) { ok ->
            savedWhenCalled = ok && saved().findItem("new") != null
        }
        assertEquals("the bind flow may be told placed(id) only after the save", true, savedWhenCalled)
        assertEquals(cell(0, 0, 2, 1), saved().pages[0].placed.single().cell)
    }

    @Test fun addWidgetReportsThePageItLandedOn() {
        // Page 0 is full for a 5x6 grid when a 10x12 widget sits on it.
        seed(Layout(pages = listOf(net.cybercoretech.ghostdeck.model.Page(listOf(
            net.cybercoretech.ghostdeck.model.Placed(aw("big", 20), cell(0, 0, 5, 6)),
        )))))
        val vm = vm(emptyList())
        var page = -1
        vm.addWidget(aw("new", 21), spanX = 4, spanY = 2, onCommitted = {}, onPlaced = { page = it })
        assertEquals(1, page)
    }

    @Test fun m1ConfigWithPackMigratesToPackStyle() {
        store.save(GhostdeckConfig(
            decks = listOf(Deck("home", "Home", "home", layout = Layout())), activeDeckId = "home",
            prefs = net.cybercoretech.ghostdeck.model.Prefs(iconPack = "com.pack"),
        ))
        val vm = vm()
        assertEquals("pack", vm.state.value.prefs.iconStyle)
        assertEquals("pack", (store.load() as LoadResult.Loaded).config.prefs.iconStyle)

        // Once migrated, a later choice of "system" with the pack still set is kept.
        vm.updatePrefs { it.copy(iconStyle = "system") }
        assertEquals("system", vm().state.value.prefs.iconStyle)
    }
}
