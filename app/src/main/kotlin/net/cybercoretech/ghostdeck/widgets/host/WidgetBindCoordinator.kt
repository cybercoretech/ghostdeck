package net.cybercoretech.ghostdeck.widgets.host

import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.model.SUB

/**
 * Drives [WidgetBindFlow] from the activity's result callbacks: bind permission, then configure, then the layout
 * save. A bind never starts while another is in flight ([busy]), and the id stays protected until the save is done.
 * The flow itself lives in the app container, so a recreated activity picks up where the old one stopped.
 */
class WidgetBindCoordinator(
    private val flow: WidgetBindFlow,
    private val launchBind: (Intent) -> Unit,
    private val launchConfigure: (appWidgetId: Int) -> Unit,
    /** Adds [item] at (spanX, spanY) half-cells; calls back on the main thread once saved (true) or not (false). */
    private val addWidget: (item: AppWidgetItem, spanX: Int, spanY: Int, onCommitted: (Boolean) -> Unit) -> Unit,
    private val onFailed: (String) -> Unit = {},
) {
    /** True from [start] until the widget is saved or the flow gives up; the picker disables its provider rows. */
    var busy by mutableStateOf(flow.inFlightId != null)
        private set

    /** The span (half-cells) the widget being bound will be placed at. Keep it across activity recreation. */
    var pendingSpan: Pair<Int, Int> = SUB to SUB
        private set

    fun restore(span: Pair<Int, Int>) {
        pendingSpan = span
        busy = flow.inFlightId != null
    }

    fun start(entry: ProviderEntry) {
        if (busy || flow.inFlightId != null) return
        pendingSpan = entry.minSpanCells.first.coerceAtLeast(1) * SUB to entry.minSpanCells.second.coerceAtLeast(1) * SUB
        handle(flow.start(entry.provider, entry.user))
    }

    fun onBindResult(ok: Boolean) = handle(flow.onBindResult(ok))

    fun onConfigureResult(ok: Boolean) = handle(flow.onConfigureResult(ok))

    private fun handle(step: BindStep) {
        when (step) {
            is BindStep.NeedBindPermission -> launching { launchBind(step.intent) }
            is BindStep.NeedConfigure -> launching { launchConfigure(step.id) }
            is BindStep.Done -> {
                val id = step.item.appWidgetId
                addWidget(step.item, pendingSpan.first, pendingSpan.second) { committed ->
                    if (committed) flow.placed(id) else flow.cancel()
                    busy = flow.inFlightId != null
                }
            }
            // A denied dialog or a cancelled configure is the user's answer: nothing to say. A result with no flow behind it
            // (the process died in between) has an id of null, and the orphan cleanup already took care of the host id.
            is BindStep.Failed -> Unit
        }
        busy = flow.inFlightId != null
    }

    private inline fun launching(launch: () -> Unit) {
        try {
            launch()
        } catch (e: RuntimeException) {
            flow.cancel()
            onFailed("Couldn't add that widget. Its app didn't open.")
        }
    }
}
