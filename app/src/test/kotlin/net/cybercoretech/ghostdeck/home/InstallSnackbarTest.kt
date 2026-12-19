package net.cybercoretech.ghostdeck.home

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.CatalogEvent
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.data.ConfigStore
import net.cybercoretech.ghostdeck.data.LoadResult
import net.cybercoretech.ghostdeck.platform.DefaultAppsResolver
import net.cybercoretech.ghostdeck.model.AppItem
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.testutil.RobolectricMotion
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckTheme
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class InstallSnackbarTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val tmp = TemporaryFolder()
    private val dispatcher = UnconfinedTestDispatcher()
    private val catalog = FakeCatalog()
    private val phone = AppKey("com.phone", "com.phone.Main", 0)
    private val signal = AppKey("org.signal", "org.signal.Main", 0)
    private val chess = AppKey("org.chess", "org.chess.Main", 0)
    private lateinit var store: ConfigStore
    private val got = mutableListOf<NewInstall>()

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        RobolectricMotion.disableAnimations(ApplicationProvider.getApplicationContext())
        store = ConfigStore(File(tmp.root, "config"))
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun entry(key: AppKey) = AppEntry(key, key.packageName.substringAfter('.').replaceFirstChar { it.uppercase() }, ProfileKind.PERSONAL)

    private fun vm(): HomeViewModel {
        val caps = mapOf("org.signal" to setOf("messaging"), "org.chess" to setOf("games"))
        val vm = HomeViewModel(
            store, catalog, DefaultAppsResolver { listOf(phone) }, dispatcher,
            capabilitiesOf = { apps -> apps.mapNotNull { a -> caps[a.key.packageName]?.let { a.key to it } }.toMap() },
        )
        CoroutineScope(dispatcher).launch { vm.newInstalls.collect { got += it } }
        catalog.flow.tryEmit(CatalogEvent.Snapshot(0, ProfileKind.PERSONAL, listOf(entry(phone))))
        return vm
    }

    private fun themed(content: @androidx.compose.runtime.Composable () -> Unit) = rule.setContent {
        GhostdeckTheme(ThemeRepository(ApplicationProvider.getApplicationContext()).load("ghostdeck")) { content() }
    }

    private fun install(key: AppKey) = catalog.flow.tryEmit(CatalogEvent.PackageUpserted(0, key.packageName, listOf(entry(key))))

    @Test fun aNewPackageShowsTheSnackbar() {
        vm()
        install(signal)
        assertEquals(listOf(NewInstall(entry(signal), "social", "Social")), got)

        var shown by mutableStateOf<NewInstall?>(got.single())
        themed { InstallSnackbar(shown, onUndo = {}, onPutOnHome = {}, onDismiss = { shown = null }) }
        rule.onNodeWithTag("install-snackbar").assertTextContains("Signal installed → added to Social", substring = true)
    }

    @Test fun updatesAndProfileReturnsAreNotNewInstalls() {
        vm()
        install(phone) // an update of a package the snapshot had
        catalog.flow.tryEmit(CatalogEvent.ProfileAvailability(0, false))
        catalog.flow.tryEmit(CatalogEvent.ProfileAvailability(0, true))
        catalog.flow.tryEmit(CatalogEvent.Snapshot(0, ProfileKind.PERSONAL, listOf(entry(phone))))
        catalog.flow.tryEmit(CatalogEvent.PackagesUnavailable(0, listOf("com.phone")))
        install(phone) // back from unmounted storage
        assertTrue(got.toString(), got.isEmpty())
    }

    @Test fun aReinstallAfterAnUninstallIsAnInstallAgain() {
        // Removed packages stayed "seen", so uninstall + install in one session showed nothing.
        vm()
        install(signal)
        catalog.flow.tryEmit(CatalogEvent.PackageRemoved(0, signal.packageName))
        install(signal)
        assertEquals(2, got.size)
    }

    @Test fun anUpsertBeforeTheUsersFirstSnapshotIsNotAnInstall() {
        vm()
        catalog.flow.tryEmit(CatalogEvent.PackageUpserted(10, "org.work", listOf(AppEntry(AppKey("org.work", "M", 10), "Work", ProfileKind.WORK))))
        assertTrue(got.isEmpty())
    }

    @Test fun undoExcludesFromTheGroup() {
        val vm = vm()
        install(signal)
        vm.undoInstall(got.single())
        val groups = (store.load() as LoadResult.Loaded).config.groups
        assertTrue(signal in groups.overrides.getValue("social").excluded)
    }

    @Test fun putOnHomeAddsTheApp() {
        val vm = vm()
        install(signal)
        vm.putInstallOnHome(got.single())
        assertTrue(vm.state.value.layout.pages.flatMap { it.placed }.any { (it.item as? AppItem)?.app == signal })
    }

    @Test fun newerInstallReplacesOlder() {
        vm()
        install(signal)
        install(chess)
        var shown by mutableStateOf<NewInstall?>(got[0])
        themed { InstallSnackbar(shown, onUndo = {}, onPutOnHome = {}, onDismiss = { shown = null }) }
        rule.runOnUiThread { shown = got[1] }
        rule.waitForIdle()
        rule.onNodeWithTag("install-snackbar").assertTextContains("Chess installed → added to Games", substring = true)
    }

    @Test fun buttonsCallBackAndDismiss() {
        var shown by mutableStateOf<NewInstall?>(NewInstall(entry(signal), "social", "Social"))
        var undone = 0
        themed { InstallSnackbar(shown, onUndo = { undone++ }, onPutOnHome = {}, onDismiss = { shown = null }) }
        rule.onNodeWithTag("install-undo").performClick()
        rule.waitForIdle()
        assertEquals(1, undone)
        rule.onNodeWithTag("install-snackbar").assertDoesNotExist()
    }

    @Test fun hiddenInstallIsSilent() {
        val vm = vm()
        vm.updateLayout { it.copy(hidden = setOf(signal)) }
        install(signal)
        assertTrue(got.isEmpty())
    }
}
