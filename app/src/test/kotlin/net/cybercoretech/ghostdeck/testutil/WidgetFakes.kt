package net.cybercoretech.ghostdeck.testutil

import android.appwidget.AppWidgetHostView
import android.content.Context
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import net.cybercoretech.ghostdeck.tiles.BatteryInfo
import net.cybercoretech.ghostdeck.tiles.EventInfo
import net.cybercoretech.ghostdeck.tiles.NetworkKind
import net.cybercoretech.ghostdeck.tiles.SystemInfo
import net.cybercoretech.ghostdeck.tiles.TileSources
import net.cybercoretech.ghostdeck.void.SignalInputs
import net.cybercoretech.ghostdeck.widgets.host.WidgetHostOps
import net.cybercoretech.ghostdeck.widgets.host.WidgetViewSource

/** Fixed tile values; every flow stays open like the real ones. */
class FakeTileSources : TileSources {
    private fun <T> held(v: T): Flow<T> = flow { emit(v); awaitCancellation() }
    override val battery = held(BatteryInfo(83, charging = false, timeToFullMs = null))
    override val nextAlarm = held<Long?>(null)
    override val nextEvent = held<EventInfo?>(null)
    override val system = held(SystemInfo(83, false, 1L, 1L, 1L, 2L, 1L, NetworkKind.WIFI))
    override fun clock(): Flow<Long> = held(1_700_000_000_000L)
    override fun calendarGranted() = false
}

class TestSignals : SignalInputs {
    override val nextEventInMin = MutableStateFlow<Int?>(null)
    override val nextAlarmInMin = MutableStateFlow<Int?>(null)
    override val headphones = MutableStateFlow(false)
    override val batteryPct = MutableStateFlow(80)
    override val charging = MutableStateFlow(false)
}

/** An AppWidget source whose providers are all present (or all gone). */
class FakeWidgetSource(var present: Boolean = true) : WidgetViewSource {
    val created = mutableListOf<Int>()
    override fun hasProvider(id: Int) = present
    override fun createView(context: Context, id: Int): AppWidgetHostView = AppWidgetHostView(context).also { created += id }
}

/** Records every delete; [allocated] is what the host reports as its ids. */
class FakeHostOps(var allocated: MutableSet<Int> = mutableSetOf()) : WidgetHostOps {
    val deleted = mutableListOf<Int>()
    private var next = 100
    override fun allocate(): Int = next++.also { allocated += it }
    override fun delete(id: Int) { deleted += id; allocated -= id }
    override fun allocatedIds(): Set<Int> = allocated.toSet()
}
