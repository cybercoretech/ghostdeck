package net.cybercoretech.ghostdeck.commandbar

import android.graphics.Rect
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.ShortcutItem
import net.cybercoretech.ghostdeck.platform.AppLauncher
import net.cybercoretech.ghostdeck.platform.AppShortcut
import net.cybercoretech.ghostdeck.search.SearchShortcut
import org.junit.Assert.assertEquals
import org.junit.Test

class ShortcutIndexTest {
    private class CountingLauncher : AppLauncher {
        var queries = 0
        override fun launch(key: AppKey, bounds: Rect?) = Unit
        override fun launchShortcut(item: ShortcutItem, bounds: Rect?) = Unit
        override fun appInfo(key: AppKey) = Unit
        override fun uninstall(key: AppKey) = Unit
        override fun shortcuts(key: AppKey): List<AppShortcut> {
            queries++
            return listOf(AppShortcut(key.packageName, "compose", "New message", key.userSerial))
        }
    }

    @Test fun cachesForFiveMinutes() {
        val launcher = CountingLauncher()
        var now = 0L
        val index = ShortcutIndex(launcher) { now }
        val apps = listOf(AppEntry(AppKey("com.signal", "Main", 0), "Signal", ProfileKind.PERSONAL))
        assertEquals(listOf(SearchShortcut("com.signal", "compose", "New message", 0)), index.shortcuts(apps))
        now = 60_000
        index.shortcuts(apps)
        assertEquals(1, launcher.queries)
        now = 6 * 60_000
        index.shortcuts(apps)
        assertEquals(2, launcher.queries)
        index.shortcuts(apps, force = true)
        assertEquals(3, launcher.queries)
    }
}
