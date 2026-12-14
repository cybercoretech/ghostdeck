package net.cybercoretech.ghostdeck.icons

import net.cybercoretech.ghostdeck.model.Purpose
import net.cybercoretech.ghostdeck.theme.Contrast
import net.cybercoretech.ghostdeck.theme.ThemePack
import net.cybercoretech.ghostdeck.theme.parseThemePack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SpectralTintTest {
    @Test fun defaultTintsMatchSpec() {
        val c = SpectralTint.colors(null)
        assertEquals(0xFFA78BFA.toInt(), c[Purpose.TALK])
        assertEquals(0xFFF472B6.toInt(), c[Purpose.LOOK])
        assertEquals(0xFF2DD4BF.toInt(), c[Purpose.GO])
        assertEquals(0xFFF0B35A.toInt(), c[Purpose.TOOLS])
    }

    @Test fun packRolesOverrideTints() {
        val roles = mapOf("accent_hot" to "010203", "hot_pink" to "040506", "cyan" to "070809", "orange" to "0a0b0c")
        val c = SpectralTint.colors(ThemePack("p", "P", roles))
        assertEquals(0xFF010203.toInt(), c[Purpose.TALK])
        assertEquals(0xFF040506.toInt(), c[Purpose.LOOK])
        assertEquals(0xFF070809.toInt(), c[Purpose.GO])
        assertEquals(0xFF0A0B0C.toInt(), c[Purpose.TOOLS])
    }

    @Test fun whiteGlyphPassesOnEveryBundledPack() {
        val dir = File("src/main/assets/themes")
        val files = dir.listFiles { f -> f.extension == "json" && f.nameWithoutExtension != "system" }!!
        assertEquals(4, files.size)
        for (f in files) {
            val pack = parseThemePack(f.nameWithoutExtension, f.nameWithoutExtension, f.readText()).getOrThrow()
            for ((purpose, tint) in SpectralTint.colors(pack)) {
                assertTrue("${f.name} $purpose", SpectralTint.glyphPasses(tint))
                val fill = SpectralTint.tileFill(tint) and 0xFFFFFF
                for (under in intArrayOf(0xFFFFFF, 0x000000)) {
                    val tile = Contrast.composite(fill, SpectralTint.TILE_ALPHA, under)
                    assertTrue("${f.name} $purpose over $under", Contrast.ratio(0xFFFFFF, tile) >= 3.0)
                }
            }
        }
    }
}
