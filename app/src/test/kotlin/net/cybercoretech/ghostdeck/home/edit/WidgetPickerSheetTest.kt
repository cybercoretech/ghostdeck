package net.cybercoretech.ghostdeck.home.edit

import android.content.ComponentName
import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import net.cybercoretech.ghostdeck.model.TileKind
import net.cybercoretech.ghostdeck.testutil.RobolectricMotion
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckTheme
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository
import net.cybercoretech.ghostdeck.widgets.host.ProviderEntry
import net.cybercoretech.ghostdeck.widgets.host.pickableProviders
import net.cybercoretech.ghostdeck.widgets.host.clampToProviderMin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetPickerSheetTest {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val me = android.os.Process.myUserHandle()

    @Before fun animationsOff() = RobolectricMotion.disableAnimations(ctx)

    private fun provider(pkg: String, label: String, app: String, serial: Long = 0, min: Pair<Int, Int> = 2 to 1, resize: Pair<Int, Int> = 1 to 1) =
        ProviderEntry(ComponentName(pkg, "$pkg.W"), me, label, min, 0, appLabel = app, userSerial = serial, minResizeCells = resize)

    private val providers = listOf(
        provider("com.weather", "Forecast", "Weatherly"),
        provider("com.music", "Now playing", "Tunes"),
    )
    private val pickedTiles = mutableListOf<TileKind>()
    private val pickedProviders = mutableListOf<ProviderEntry>()

    private fun show(list: List<ProviderEntry> = providers, busy: Boolean = false) = rule.setContent {
        GhostdeckTheme(ThemeRepository(ctx).load("ghostdeck")) {
            WidgetPickerSheet(
                providers = list, profiles = emptyMap(), busy = busy,
                onPickTile = { pickedTiles += it }, onPickProvider = { pickedProviders += it }, onDismiss = {},
            )
        }
    }

    private fun scrollTo(tag: String) = rule.onNodeWithTag("widget-list").performScrollToNode(hasTestTag(tag))

    @Test fun pickerListsTilesAndProviders() {
        show()
        TileKind.entries.forEach {
            scrollTo("widget-tile-${it.name}")
            rule.onNodeWithTag("widget-tile-${it.name}").assertExists()
        }
        scrollTo("widget-provider-com.weather/com.weather.W-0")
        rule.onNodeWithTag("widget-provider-com.weather/com.weather.W-0").assertExists()
        scrollTo("widget-provider-com.music/com.music.W-0")
        rule.onNodeWithTag("widget-provider-com.music/com.music.W-0").assertExists()
    }

    @Test fun everyTileHasAOneLineDescription() {
        assertEquals(TileKind.entries.toSet(), TILE_OFFERS.map { it.kind }.toSet())
        TILE_OFFERS.forEach { assertTrue(it.description.isNotBlank() && '\n' !in it.description) }
    }

    @Test fun pickerSearchFilters() {
        show()
        rule.onNodeWithTag("widget-search").performTextInput("cast")
        scrollTo("widget-provider-com.weather/com.weather.W-0")
        rule.onAllNodesWithTag("widget-provider-com.music/com.music.W-0").assertCountEquals(0)
        rule.onAllNodesWithTag("widget-tile-CLOCK").assertCountEquals(0)
        rule.onNodeWithTag("widget-search").performTextInput("zzz")
        rule.onAllNodesWithTag("widget-provider-com.weather/com.weather.W-0").assertCountEquals(0)
        rule.onNodeWithTag("widget-none").assertExists()
    }

    @Test fun searchAlsoFindsATile() {
        show()
        rule.onNodeWithTag("widget-search").performTextInput("alarm")
        scrollTo("widget-tile-NEXT_ALARM")
        rule.onAllNodesWithTag("widget-tile-CLOCK").assertCountEquals(0)
        rule.onAllNodesWithTag("widget-provider-com.weather/com.weather.W-0").assertCountEquals(0)
    }

    @Test fun pickerShowsSourceBadges() {
        show()
        scrollTo("widget-tile-CLOCK")
        rule.onNodeWithTag("widget-badge-tile-CLOCK", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("widget-badge-tile-CLOCK", useUnmergedTree = true).assertTextEq("Ghostdeck")
        scrollTo("widget-provider-com.weather/com.weather.W-0")
        rule.onNodeWithTag("widget-badge-provider-com.weather/com.weather.W-0", useUnmergedTree = true).assertTextEq("Weatherly")
        scrollTo("widget-provider-com.music/com.music.W-0")
        rule.onNodeWithTag("widget-badge-provider-com.music/com.music.W-0", useUnmergedTree = true).assertTextEq("Tunes")
    }

    @Test fun pickerExplainsAppWidgetLimit() {
        show()
        scrollTo("widget-limit")
        rule.onNodeWithTag("widget-limit", useUnmergedTree = true)
            .assertTextEq("Android widgets keep their own look; Ghostdeck can only frame them.")
    }

    @Test fun pickerSheetIsOpaqueEnoughOverHomeContent() {
        var alpha = 0f
        rule.setContent { GhostdeckTheme(ThemeRepository(ctx).load("ghostdeck")) { alpha = net.cybercoretech.ghostdeck.home.rememberSheetAlpha() } }
        rule.waitForIdle()
        assertTrue("sheet alpha $alpha", alpha >= 0.85f)
    }

    @Test fun noProvidersMeansNoLimitNote() {
        show(emptyList())
        rule.onAllNodesWithTag("widget-limit").assertCountEquals(0)
    }

    @Test fun tapsReportTheChoice() {
        show()
        scrollTo("widget-tile-BATTERY")
        rule.onNodeWithTag("widget-tile-BATTERY").performClick()
        assertEquals(listOf(TileKind.BATTERY), pickedTiles)
        scrollTo("widget-provider-com.music/com.music.W-0")
        rule.onNodeWithTag("widget-provider-com.music/com.music.W-0").performClick()
        assertEquals(listOf(providers[1]), pickedProviders)
    }

    @Test fun providerRowsAreDisabledWhileABindIsInFlight() {
        show(busy = true)
        scrollTo("widget-provider-com.weather/com.weather.W-0")
        rule.onNodeWithTag("widget-provider-com.weather/com.weather.W-0").assertIsNotEnabled().performClick()
        assertTrue(pickedProviders.isEmpty())
        scrollTo("widget-tile-CLOCK")
        rule.onNodeWithTag("widget-tile-CLOCK").assertIsEnabled()
    }

    @Test fun lockedProfilesProvidersAreNotListed() {
        val work = provider("com.work", "Tasks", "WorkApp", serial = 10)
        val list = providers + work
        assertEquals(providers, pickableProviders(list, unavailableUsers = setOf(10L)))
        assertEquals(list, pickableProviders(list, unavailableUsers = emptySet()))
    }

    @Test fun resizeNeverGoesBelowTheProvidersMinimum() {
        // Whole cells: a 1x1 request on a widget that can shrink to 2x2 lands on 2x2; bigger requests pass.
        assertEquals(2 to 2, clampToProviderMin(1, 1, 2 to 2))
        assertEquals(3 to 2, clampToProviderMin(3, 2, 3 to 2))
        assertEquals(5 to 5, clampToProviderMin(5, 5, 2 to 2))
        assertEquals(2 to 3, clampToProviderMin(1, 3, 2 to 2))
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertTextEq(expected: String) {
    assertTextEquals(expected)
}
