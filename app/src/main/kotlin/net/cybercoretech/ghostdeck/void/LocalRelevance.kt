package net.cybercoretech.ghostdeck.void

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.Purpose
import net.cybercoretech.ghostdeck.model.StackItem
import net.cybercoretech.ghostdeck.model.TileItem
import net.cybercoretech.ghostdeck.model.TileKind
import net.cybercoretech.ghostdeck.model.WidgetVisibility
import net.cybercoretech.ghostdeck.widgets.Relevance
import net.cybercoretech.ghostdeck.widgets.RelevanceSource

private const val EVENT_SOON_MIN = 15
private const val ALARM_SOON_MIN = 60
private const val BATTERY_LOW_PCT = 15

private val ALWAYS = Relevance(true, null)
private val NOT_NOW = Relevance(false, null)

/**
 * The M2 relevance table, all local. Only `VOID` widgets are ever hidden; `ALWAYS` widgets are always relevant and
 * carry no reason. Only the signals an item needs are collected. [purposeOf] maps an AppWidget provider to the
 * Purpose of its app; media apps are `LOOK`. [clock] is reserved for time-based rules; the signals already
 * carry minutes-until values.
 */
class LocalRelevance(
    private val inputs: SignalInputs,
    private val purposeOf: (provider: String) -> Purpose,
    @Suppress("unused") private val clock: () -> Long,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : RelevanceSource {

    override fun relevance(item: Item): Flow<Relevance> = when (item) {
        is TileItem -> if (item.visibility == WidgetVisibility.ALWAYS) flowOf(ALWAYS) else tile(item.kind)
        is AppWidgetItem -> if (item.visibility == WidgetVisibility.ALWAYS) flowOf(ALWAYS) else media(item)
        is StackItem -> stack(item)
        else -> flowOf(ALWAYS)
    }.distinctUntilChanged()

    private fun tile(kind: TileKind): Flow<Relevance> = when (kind) {
        TileKind.NEXT_EVENT -> inputs.nextEventInMin.map {
            if (it != null && it <= EVENT_SOON_MIN) Relevance(true, "surfaced because a meeting is under 15 min away") else NOT_NOW
        }
        TileKind.NEXT_ALARM -> inputs.nextAlarmInMin.map {
            if (it != null && it <= ALARM_SOON_MIN) Relevance(true, "surfaced because an alarm is within the hour") else NOT_NOW
        }
        TileKind.BATTERY, TileKind.SYSTEM -> combine(inputs.batteryPct, inputs.charging) { pct, charging ->
            when {
                charging -> Relevance(true, "surfaced because it's charging")
                pct <= BATTERY_LOW_PCT -> Relevance(true, "surfaced because the battery is low")
                else -> NOT_NOW
            }
        }
        else -> flowOf(NOT_NOW)
    }

    /** The purpose lookup can hit the package manager, so it runs on [io] when collected, never while building the flow. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun media(item: AppWidgetItem): Flow<Relevance> =
        flow { emit(purposeOf(item.provider)) }.flowOn(io).flatMapLatest { purpose ->
            if (purpose != Purpose.LOOK) flowOf(NOT_NOW)
            else inputs.headphones.map { if (it) Relevance(true, "surfaced because headphones are connected") else NOT_NOW }
        }

    /** A stack is surfaced when any member is; the first relevant member's reason is shown. */
    private fun stack(item: StackItem): Flow<Relevance> {
        if (item.members.isEmpty()) return flowOf(NOT_NOW)
        return combine(item.members.map { relevance(it) }) { all -> all.firstOrNull { it.relevant } ?: NOT_NOW }
    }
}
