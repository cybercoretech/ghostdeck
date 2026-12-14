package net.cybercoretech.ghostdeck.model

import kotlinx.serialization.Serializable

/** The four spectral purposes (spec 2b.7). */
@Serializable
enum class Purpose { TALK, LOOK, GO, TOOLS }

// ApplicationInfo.CATEGORY_* values, kept as plain Ints so this module stays pure JVM.
private const val CATEGORY_GAME = 0
private const val CATEGORY_AUDIO = 1
private const val CATEGORY_VIDEO = 2
private const val CATEGORY_IMAGE = 3
private const val CATEGORY_SOCIAL = 4
private const val CATEGORY_MAPS = 6

/** Social is talk; audio, video, image and games are look; maps and browsers are go; everything else is tools. */
fun purposeFor(category: Int, handlesBrowsing: Boolean, handlesMaps: Boolean): Purpose = when {
    category == CATEGORY_SOCIAL -> Purpose.TALK
    category == CATEGORY_MAPS || handlesMaps || handlesBrowsing -> Purpose.GO
    category == CATEGORY_AUDIO || category == CATEGORY_VIDEO || category == CATEGORY_IMAGE || category == CATEGORY_GAME ->
        Purpose.LOOK
    else -> Purpose.TOOLS
}
