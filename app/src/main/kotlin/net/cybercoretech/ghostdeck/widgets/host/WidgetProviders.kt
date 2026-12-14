package net.cybercoretech.ghostdeck.widgets.host

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.os.UserHandle
import android.os.UserManager
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.ceil

data class ProviderEntry(
    val provider: ComponentName,
    val user: UserHandle,
    val label: String,
    /** Placement size: the provider's minimum, in whole cells (at least 1x1). */
    val minSpanCells: Pair<Int, Int>,
    val previewRes: Int,
    /** The app the provider belongs to: the source badge in the picker. */
    val appLabel: String = "",
    val userSerial: Long = 0,
    /** How far it can shrink, in whole cells (never above [minSpanCells]). */
    val minResizeCells: Pair<Int, Int> = 1 to 1,
)

/** A provider's minimum size rounded up to whole cells (at least 1×1). Returns (columns, rows). */
fun minSpanCells(minWidthDp: Int, minHeightDp: Int, cellWidthDp: Int, cellHeightDp: Int): Pair<Int, Int> =
    ceil(minWidthDp.toDouble() / cellWidthDp).toInt().coerceAtLeast(1) to
        ceil(minHeightDp.toDouble() / cellHeightDp).toInt().coerceAtLeast(1)

/** Providers of locked or paused profiles can't be bound, so they aren't offered. */
fun pickableProviders(all: List<ProviderEntry>, unavailableUsers: Set<Long>): List<ProviderEntry> =
    all.filter { it.userSerial !in unavailableUsers }

/** A resize to [cols]×[rows] cells, held at or above the provider's own minimum. */
fun clampToProviderMin(cols: Int, rows: Int, min: Pair<Int, Int>): Pair<Int, Int> =
    cols.coerceAtLeast(min.first) to rows.coerceAtLeast(min.second)

/** What the picker needs from the system's providers; faked in tests. */
interface WidgetProviderSource {
    fun list(): List<ProviderEntry>

    /** The provider's own preview, or null when it ships none. Reads from disk: call off the main thread. */
    fun preview(entry: ProviderEntry, sizePx: Int): Bitmap?
}

/** Installed providers across every profile the launcher can see. */
class WidgetProviders(
    private val context: Context,
    private val cellWidthDp: Int = 80,
    private val cellHeightDp: Int = 100,
) : WidgetProviderSource {
    private val infos = HashMap<Pair<ComponentName, UserHandle>, AppWidgetProviderInfo>()

    override fun list(): List<ProviderEntry> {
        val manager = AppWidgetManager.getInstance(context)
        val users = context.getSystemService(UserManager::class.java)
        val pm = context.packageManager
        val apps = context.getSystemService(LauncherApps::class.java)
        val found = users.userProfiles.flatMap { user ->
            val serial = users.getSerialNumberForUser(user)
            manager.getInstalledProvidersForProfile(user).map { info ->
                synchronized(infos) { infos[info.provider to user] = info }
                val span = minSpanCells(info.minWidth.pxToDp(), info.minHeight.pxToDp(), cellWidthDp, cellHeightDp)
                val resize = if (info.minResizeWidth > 0 || info.minResizeHeight > 0) {
                    minSpanCells(info.minResizeWidth.coerceAtLeast(0).pxToDp(), info.minResizeHeight.coerceAtLeast(0).pxToDp(), cellWidthDp, cellHeightDp)
                } else 1 to 1
                ProviderEntry(
                    provider = info.provider,
                    user = user,
                    label = info.loadLabel(pm),
                    minSpanCells = span,
                    previewRes = info.previewImage,
                    appLabel = runCatching { apps.getApplicationInfo(info.provider.packageName, 0, user).loadLabel(pm).toString() }.getOrDefault(info.provider.packageName),
                    userSerial = serial,
                    minResizeCells = resize.first.coerceAtMost(span.first) to resize.second.coerceAtMost(span.second),
                )
            }
        }
        return found.sortedBy { it.label.lowercase() }
    }

    override fun preview(entry: ProviderEntry, sizePx: Int): Bitmap? {
        val info = synchronized(infos) { infos[entry.provider to entry.user] } ?: return null
        return runCatching {
            val d = info.loadPreviewImage(context, 0) ?: return@runCatching null
            val w = d.intrinsicWidth.coerceAtLeast(1)
            val h = d.intrinsicHeight.coerceAtLeast(1)
            val scale = sizePx.toFloat() / maxOf(w, h)
            d.toBitmap((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
        }.getOrNull()
    }

    /** [android.appwidget.AppWidgetProviderInfo.minWidth] is in pixels. */
    private fun Int.pxToDp(): Int = ceil(this / context.resources.displayMetrics.density).toInt()
}
