package net.cybercoretech.ghostdeck.icons

import net.cybercoretech.ghostdeck.model.Purpose
import net.cybercoretech.ghostdeck.theme.Contrast
import net.cybercoretech.ghostdeck.theme.ThemePack

/** Purpose tints for Spectral tiles (spec 2b.7) and the contrast rule for the white glyph drawn on them. */
object SpectralTint {
    /** Opacity of the tile's tinted fill. The wallpaper shows through the rest, so contrast is checked at this alpha. */
    const val TILE_ALPHA = 0.88f

    private const val MIN_GLYPH_RATIO = 3.0
    private const val WHITE = 0xFFFFFF
    private const val BLACK = 0x000000

    private val DEFAULTS = mapOf(
        Purpose.TALK to 0xFFA78BFA.toInt(),
        Purpose.LOOK to 0xFFF472B6.toInt(),
        Purpose.GO to 0xFF2DD4BF.toInt(),
        Purpose.TOOLS to 0xFFF0B35A.toInt(),
    )

    private val ROLES = mapOf(
        Purpose.TALK to "accent_hot",
        Purpose.LOOK to "hot_pink",
        Purpose.GO to "cyan",
        Purpose.TOOLS to "orange",
    )

    /** Tint per purpose: the pack's roles (accent_hot, hot_pink, cyan, orange) when present, else the defaults. */
    fun colors(pack: ThemePack?): Map<Purpose, Int> = Purpose.entries.associateWith { p ->
        val hex = pack?.roles?.get(ROLES.getValue(p))
        hex?.toIntOrNull(16)?.let { 0xFF000000.toInt() or it } ?: DEFAULTS.getValue(p)
    }

    /**
     * The colour the tile is actually filled with: [tint] darkened just enough that a white glyph reaches 3:1 on the
     * tile composited over pure white and pure black (the worst-case wallpapers, as in spec 2b.3).
     */
    fun tileFill(tint: Int): Int {
        val rgb = tint and 0xFFFFFF
        for (pct in 100 downTo 20 step 2) {
            val shaded = Contrast.composite(rgb, pct / 100f, BLACK)
            if (passes(shaded)) return 0xFF000000.toInt() or shaded
        }
        return 0xFF000000.toInt() or Contrast.composite(rgb, 0.2f, BLACK)
    }

    /** True when a white glyph is readable (3:1) on the tile built from [tint], over both worst-case wallpapers. */
    fun glyphPasses(tint: Int): Boolean = passes(tileFill(tint) and 0xFFFFFF)

    private fun passes(fill: Int): Boolean = intArrayOf(WHITE, BLACK).all { under ->
        Contrast.ratio(WHITE, Contrast.composite(fill, TILE_ALPHA, under)) >= MIN_GLYPH_RATIO
    }
}
