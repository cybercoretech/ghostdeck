package net.cybercoretech.ghostdeck.widgets.host

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.UserHandle
import android.os.UserManager
import kotlin.math.ceil

data class ProviderEntry(
    val provider: ComponentName,
    val user: UserHandle,
    val label: String,
    val minSpanCells: Pair<Int, Int>,
    val previewRes: Int,
)

/** A provider's minimum size rounded up to whole cells (at least 1×1). Returns (columns, rows). */
fun minSpanCells(minWidthDp: Int, minHeightDp: Int, cellWidthDp: Int, cellHeightDp: Int): Pair<Int, Int> =
    ceil(minWidthDp.toDouble() / cellWidthDp).toInt().coerceAtLeast(1) to
        ceil(minHeightDp.toDouble() / cellHeightDp).toInt().coerceAtLeast(1)

/** Installed providers across every profile the launcher can see. */
class WidgetProviders(
    private val context: Context,
    private val cellWidthDp: Int = 80,
    private val cellHeightDp: Int = 100,
) {
    fun list(): List<ProviderEntry> {
        val manager = AppWidgetManager.getInstance(context)
        val profiles = context.getSystemService(UserManager::class.java).userProfiles
        return profiles.flatMap { user ->
            manager.getInstalledProvidersForProfile(user).map { info ->
                ProviderEntry(
                    provider = info.provider,
                    user = user,
                    label = info.loadLabel(context.packageManager),
                    minSpanCells = minSpanCells(
                        info.minWidth.pxToDp(),
                        info.minHeight.pxToDp(),
                        cellWidthDp,
                        cellHeightDp,
                    ),
                    previewRes = info.previewImage,
                )
            }
        }.sortedBy { it.label.lowercase() }
    }

    /** [android.appwidget.AppWidgetProviderInfo.minWidth] is in pixels. */
    private fun Int.pxToDp(): Int = ceil(this / context.resources.displayMetrics.density).toInt()
}
