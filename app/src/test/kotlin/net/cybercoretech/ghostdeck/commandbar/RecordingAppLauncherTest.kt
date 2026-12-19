package net.cybercoretech.ghostdeck.commandbar

import net.cybercoretech.ghostdeck.home.FakeLauncher
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.ShortcutItem
import org.junit.Assert.assertEquals
import org.junit.Test

class RecordingAppLauncherTest {
    @Test fun launchRecordsThenDelegates() {
        val inner = FakeLauncher()
        val recorded = mutableListOf<AppKey>()
        val launcher = RecordingAppLauncher(inner) { recorded += it }
        val k = AppKey("com.signal", "com.signal.Main", 0)
        launcher.launch(k, null)
        assertEquals(listOf(k), inner.launched)
        assertEquals(listOf(k), recorded)
        launcher.launchShortcut(ShortcutItem("id", "com.signal", "compose", 0, "Compose"), null)
        assertEquals(1, inner.shortcuts.size)
        assertEquals(listOf(k), recorded)
    }
}
