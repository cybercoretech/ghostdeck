package net.cybercoretech.ghostdeck.void

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.Purpose
import net.cybercoretech.ghostdeck.model.StackItem
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.TileKind
import net.cybercoretech.ghostdeck.model.WidgetVisibility
import net.cybercoretech.ghostdeck.widgets.Relevance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeSignals : SignalInputs {
    override val nextEventInMin = MutableStateFlow<Int?>(null)
    override val nextAlarmInMin = MutableStateFlow<Int?>(null)
    override val headphones = MutableStateFlow(false)
    override val batteryPct = MutableStateFlow(80)
    override val charging = MutableStateFlow(false)
}

class LocalRelevanceTest {
    private val s = FakeSignals()
    private val rel = LocalRelevance(s, { p -> if (p == "media/.Widget") Purpose.LOOK else Purpose.TOOLS }, { 0L })

    private fun tile(kind: TileKind, vis: WidgetVisibility = WidgetVisibility.VOID) = TileItem("t", kind, visibility = vis)
    private fun aw(provider: String) = AppWidgetItem("w", 1, provider, 0L, visibility = WidgetVisibility.VOID)
    private fun now(item: Item): Relevance = runBlocking { rel.relevance(item).first() }
    private val no = Relevance(false, null)

    @Test fun nextEventWithin15Min() {
        s.nextEventInMin.value = 15
        assertEquals(Relevance(true, "surfaced because a meeting is under 15 min away"), now(tile(TileKind.NEXT_EVENT)))
        s.nextEventInMin.value = 16
        assertEquals(no, now(tile(TileKind.NEXT_EVENT)))
        s.nextEventInMin.value = null
        assertEquals(no, now(tile(TileKind.NEXT_EVENT)))
    }

    @Test fun nextAlarmWithinTheHour() {
        s.nextAlarmInMin.value = 60
        assertEquals(Relevance(true, "surfaced because an alarm is within the hour"), now(tile(TileKind.NEXT_ALARM)))
        s.nextAlarmInMin.value = 61
        assertEquals(no, now(tile(TileKind.NEXT_ALARM)))
        s.nextAlarmInMin.value = null
        assertEquals(no, now(tile(TileKind.NEXT_ALARM)))
    }

    @Test fun batteryLowOrCharging() {
        for (kind in listOf(TileKind.BATTERY, TileKind.SYSTEM)) {
            s.batteryPct.value = 15; s.charging.value = false
            assertEquals(Relevance(true, "surfaced because the battery is low"), now(tile(kind)))
            s.batteryPct.value = 16
            assertEquals(no, now(tile(kind)))
            s.charging.value = true
            assertEquals(Relevance(true, "surfaced because it's charging"), now(tile(kind)))
            s.batteryPct.value = 5
            assertEquals(Relevance(true, "surfaced because it's charging"), now(tile(kind)))
        }
    }

    @Test fun mediaWidgetWhenHeadphones() {
        s.headphones.value = true
        assertEquals(Relevance(true, "surfaced because headphones are connected"), now(aw("media/.Widget")))
        assertEquals(no, now(aw("other/.Widget")))
        s.headphones.value = false
        assertEquals(no, now(aw("media/.Widget")))
    }

    @Test fun stackWithMediaWidgetWhenHeadphones() {
        val stack = StackItem("s", listOf(tile(TileKind.CLOCK), aw("media/.Widget")))
        s.headphones.value = true
        assertEquals(Relevance(true, "surfaced because headphones are connected"), now(stack))
        s.headphones.value = false
        assertEquals(no, now(stack))
    }

    @Test fun otherVoidItemsNeverRelevant() {
        s.batteryPct.value = 1; s.charging.value = true; s.headphones.value = true
        s.nextAlarmInMin.value = 1; s.nextEventInMin.value = 1
        assertEquals(no, now(tile(TileKind.CLOCK)))
        assertEquals(no, now(tile(TileKind.QUICK_NOTE)))
    }

    @Test fun alwaysVisibilityIgnoresSignals() {
        s.nextEventInMin.value = null
        assertEquals(Relevance(true, null), now(tile(TileKind.NEXT_EVENT, WidgetVisibility.ALWAYS)))
    }

    @Test fun updatesWhenSignalChanges() = runBlocking {
        s.headphones.value = false
        val flow: Flow<Relevance> = rel.relevance(aw("media/.Widget"))
        assertEquals(no, flow.first())
        s.headphones.value = true
        assertEquals(true, flow.first().relevant)
    }

    @Test fun purposeLookupNotCalledOnMainThread() {
        val threads = mutableListOf<Thread>()
        val r = LocalRelevance(s, { threads += Thread.currentThread(); Purpose.LOOK }, { 0L })
        val flow = r.relevance(aw("media/.Widget"))
        assertEquals("building the flow (during composition) looks nothing up", 0, threads.size)
        s.headphones.value = true
        assertEquals(Relevance(true, "surfaced because headphones are connected"), runBlocking { flow.first() })
        assertTrue("looked up on a background thread", threads.single() != Thread.currentThread())
    }
}
