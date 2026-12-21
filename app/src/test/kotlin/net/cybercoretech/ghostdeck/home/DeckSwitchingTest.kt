package net.cybercoretech.ghostdeck.home

import java.io.File
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.CatalogEvent
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.data.ConfigStore
import net.cybercoretech.ghostdeck.data.DeckStateStore
import net.cybercoretech.ghostdeck.data.LoadResult
import net.cybercoretech.ghostdeck.decks.DeckTemplate
import net.cybercoretech.ghostdeck.model.AppItem
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.model.Deck
import net.cybercoretech.ghostdeck.model.GhostdeckConfig
import net.cybercoretech.ghostdeck.model.HOME_DECK_ID
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.Page
import net.cybercoretech.ghostdeck.model.PinAt
import net.cybercoretech.ghostdeck.model.PinForever
import net.cybercoretech.ghostdeck.model.Placed
import net.cybercoretech.ghostdeck.model.allAppKeys
import net.cybercoretech.ghostdeck.model.cell
import net.cybercoretech.ghostdeck.platform.DefaultAppsResolver
import net.cybercoretech.ghostdeck.testutil.FakeHostOps
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class DeckSwitchingTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dispatcher = UnconfinedTestDispatcher()
    private val catalog = FakeCatalog()
    private val maps = AppKey("com.maps", "com.maps.Main", 0)
    private val phone = AppKey("com.phone", "com.phone.Main", 0)
    private val zone = ZoneId.of("Europe/London")
    private var now = 1_000_000_000_000L
    private val host = FakeHostOps(mutableSetOf(42))
    private lateinit var store: ConfigStore
    private lateinit var deckState: DeckStateStore

    private val homeLayout = Layout(pages = listOf(Page(listOf(Placed(AppItem("p", phone), cell(0, 0))))))
    private val carLayout = Layout(pages = listOf(Page(listOf(Placed(AppItem("m", maps), cell(0, 0))))))

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        store = ConfigStore(File(tmp.root, "config"))
        deckState = DeckStateStore(File(tmp.root, "decks"))
        store.save(
            GhostdeckConfig(
                decks = listOf(Deck("car", "Car", "🚗", layout = carLayout), Deck(HOME_DECK_ID, "Home", "home", layout = homeLayout)),
                activeDeckId = HOME_DECK_ID,
            ),
        )
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm() = HomeViewModel(
        store, catalog, DefaultAppsResolver { emptyList() }, dispatcher, widgetHost = host,
        deckState = deckState, clock = { now }, zone = { zone },
    )

    private fun saved() = (store.load() as LoadResult.Loaded).config

    @Test fun switchDeckChangesLayoutAndSaves() {
        val vm = vm()
        vm.switchDeck("car")
        assertEquals(carLayout, vm.state.value.layout)
        assertEquals("car", vm.state.value.activeDeckId)
        assertEquals("car", saved().activeDeckId)
        assertEquals(listOf("car", HOME_DECK_ID), vm.state.value.decks.map { it.id })
    }

    @Test fun switchWritesHistoryAndAnnounces() {
        val vm = vm()
        vm.switchDeck("car")
        val h = vm.state.value.deckHistory.single()
        assertEquals(HOME_DECK_ID, h.fromId); assertEquals("car", h.toId); assertEquals("Picked by you", h.reason)
        assertEquals("Car deck. Picked by you.", vm.state.value.announcement)
        assertEquals("Picked by you", vm.state.value.deckReason)
        vm.announced()
        assertNull(vm.state.value.announcement)
    }

    @Test fun pinForAnHourEndsOnResumeAfterExpiry() {
        val vm = vm()
        vm.pinDeck("car", PinAt(now + 3_600_000))
        assertEquals("car", vm.state.value.activeDeckId)
        now += 3_600_001
        vm.onResume()
        assertEquals(HOME_DECK_ID, vm.state.value.activeDeckId)
        assertNull(vm.state.value.pinned)
        assertEquals("Home is the default", vm.state.value.deckReason)
    }

    @Test fun unpinReturnsToFallbackOnResume() {
        val vm = vm()
        vm.pinDeck("car", PinForever)
        vm.unpin()
        vm.onResume()
        assertEquals(HOME_DECK_ID, vm.state.value.activeDeckId)
    }

    @Test fun switchDuringEditIsQueued() {
        val vm = vm()
        vm.pinDeck("car", PinAt(now + 1_000))
        vm.setEditing(true)
        now += 2_000
        vm.onResume()
        assertEquals("car", vm.state.value.activeDeckId)
        vm.switchDeck(HOME_DECK_ID)
        assertEquals("car", vm.state.value.activeDeckId)
        vm.setEditing(false)
        assertEquals(HOME_DECK_ID, vm.state.value.activeDeckId)
    }

    @Test fun deletingThePinnedDeckSwitchesHome() {
        val vm = vm()
        vm.pinDeck("car", PinForever)
        vm.deleteDeck("car")
        assertEquals(HOME_DECK_ID, vm.state.value.activeDeckId)
        assertNull(vm.state.value.pinned)
        assertEquals(listOf(HOME_DECK_ID), saved().decks.map { it.id })
    }

    @Test fun deletingACloneKeepsSharedWidgets() {
        val widget = Layout(pages = listOf(Page(listOf(Placed(AppWidgetItem("w", 42, "p/.P", 0), cell(0, 0))))))
        store.save(saved().copy(decks = listOf(Deck("car", "Car", "🚗", layout = widget), saved().decks.last())))
        val vm = vm()
        vm.createDeck(null, cloneOf = "car")
        val clone = vm.state.value.decks.first { it.id !in setOf("car", HOME_DECK_ID) }.id
        vm.deleteDeck(clone)
        assertTrue(host.deleted.isEmpty())
        vm.deleteDeck("car")
        assertEquals(listOf(42), host.deleted)
    }

    @Test fun uninstallCleansEveryDeck() {
        store.save(saved().copy(decks = saved().decks.map { if (it.id == "car") it.copy(dimmed = setOf(maps), searchBoost = setOf(maps)) else it }))
        val vm = vm()
        catalog.flow.tryEmit(CatalogEvent.Snapshot(0, ProfileKind.PERSONAL, listOf(AppEntry(maps, "Maps", ProfileKind.PERSONAL), AppEntry(phone, "Phone", ProfileKind.PERSONAL))))
        catalog.flow.tryEmit(CatalogEvent.PackageRemoved(0, "com.maps"))
        val car = saved().decks.first { it.id == "car" }
        assertTrue(car.layout.allAppKeys().isEmpty())
        assertTrue(car.dimmed.isEmpty() && car.searchBoost.isEmpty())
    }

    @Test fun createFromTemplateSwitchesToIt() {
        val vm = vm()
        vm.createDeck(DeckTemplate.GYM, null)
        val s = vm.state.value
        val gym = s.decks.first { it.name == "Gym" }
        assertEquals(gym.id, s.activeDeckId)
        assertTrue(gym.hasRules)
        assertEquals(homeLayout, s.layout)
        assertEquals(HOME_DECK_ID, s.decks.last().id)
    }

    @Test fun stateSurvivesRestart() {
        vm().pinDeck("car", PinForever)
        val again = vm()
        assertEquals("car", again.state.value.activeDeckId)
        assertEquals(PinForever, again.state.value.pinned?.until)
        assertEquals(1, again.state.value.deckHistory.size)
    }

    @Test fun dimAndBoostApplyToTheActiveDeck() {
        val vm = vm()
        vm.switchDeck("car")
        vm.toggleDimmed(maps); vm.toggleBoost(maps)
        assertEquals(setOf(maps), vm.state.value.dimmed)
        assertEquals(setOf(maps), vm.state.value.boosted)
        assertTrue(saved().decks.first { it.id == HOME_DECK_ID }.dimmed.isEmpty())
    }
}
