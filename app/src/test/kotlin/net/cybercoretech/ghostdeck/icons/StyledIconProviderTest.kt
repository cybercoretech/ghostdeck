package net.cybercoretech.ghostdeck.icons

import net.cybercoretech.ghostdeck.home.FakeIcons
import net.cybercoretech.ghostdeck.model.AppKey
import org.junit.Assert.assertEquals
import org.junit.Test

class StyledIconProviderTest {
    private val key = AppKey("p", "C", 0)
    private val system = FakeIcons()
    private val pack = FakeIcons()
    private val spectral = FakeIcons()
    private var style = "system"
    private var iconPack: String? = null
    private val icons = StyledIconProvider(system, pack, spectral, style = { style }, iconPack = { iconPack })

    private fun which(): String {
        icons.icon(key, 48)
        val hits = listOf("system" to system, "pack" to pack, "spectral" to spectral).filter { it.second.requests.isNotEmpty() }
        listOf(system, pack, spectral).forEach { it.requests.clear() }
        return hits.single().first
    }

    @Test fun styleChoosesTheProvider() {
        assertEquals("system", which())
        style = "spectral"
        assertEquals("spectral", which())
        style = "pack"
        assertEquals("a pack style with no pack: every app is uncovered, so Spectral tiles", "spectral", which())
        iconPack = "com.pack"
        assertEquals("pack", which())
        style = "spectral"
        assertEquals("spectral", which())
    }

    @Test fun systemStyleIgnoresConfiguredPack() {
        style = "system"
        iconPack = "com.pack"
        assertEquals("system", which())
    }
}
