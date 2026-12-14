package net.cybercoretech.ghostdeck.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class WidgetVisibility { ALWAYS, VOID }

/** The only styling an AppWidget accepts: its contents can't be restyled. */
@Serializable
data class WidgetFrame(val plate: Boolean = true, val opacity: Float = 1f, val cornerDp: Int = 20)

@Serializable
enum class TileKind { CLOCK, NEXT_ALARM, BATTERY, QUICK_NOTE, NEXT_EVENT, SYSTEM }

/** [provider] is a flattened ComponentName. */
@Serializable
@SerialName("appWidget")
data class AppWidgetItem(
    override val id: String,
    val appWidgetId: Int,
    val provider: String,
    val userSerial: Long,
    val frame: WidgetFrame = WidgetFrame(),
    val visibility: WidgetVisibility = WidgetVisibility.ALWAYS,
) : Item

@Serializable
@SerialName("tile")
data class TileItem(
    override val id: String,
    val kind: TileKind,
    val style: String = "default",
    val note: String = "",
    val frame: WidgetFrame = WidgetFrame(),
    val visibility: WidgetVisibility = WidgetVisibility.ALWAYS,
) : Item

/** [members] are [AppWidgetItem] or [TileItem] only; a stack never lives in the dock or a folder. */
@Serializable
@SerialName("stack")
data class StackItem(
    override val id: String,
    val members: List<Item>,
    val shownIndex: Int = 0,
    val pinned: Boolean = false,
) : Item

val Item.isWidget: Boolean
    get() = this is AppWidgetItem || this is TileItem || this is StackItem
