package net.cybercoretech.ghostdeck.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.cybercoretech.ghostdeck.model.BadgeStyle
import net.cybercoretech.ghostdeck.model.isOn
import net.cybercoretech.ghostdeck.theme.Contrast
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

private val BADGE_DOT_SIZE = 8.dp
private val BADGE_MIN_SIZE = 16.dp
private val BADGE_H_PAD = 4.dp
private val BADGE_V_PAD = 1.dp

/** Counts above this read "99+": a pill has to stay pill-sized. */
const val MAX_BADGE = 99

/** The pill's text: the count, capped so the pill stays pill-sized. */
internal fun badgeText(count: Int): String = if (count > MAX_BADGE) "99+" else "$count"

/**
 * The count's tag, beside the badge's. A "badge-" tag keeps the order it had before the badge was
 * shared ("badge-ia" -> "badge-count-ia"); any other tag appends the suffix ("drawer-ia" ->
 * "drawer-ia-count").
 */
internal fun countTag(tag: String): String =
    if (tag.startsWith("badge-")) "badge-count-" + tag.removePrefix("badge-") else "$tag-count"

/**
 * What a screen reader says for [label] with a badge of [style] and [count], or null when no badge
 * is drawn. A dot says only that notifications are waiting; the count is never spoken for it.
 */
internal fun badgeTalkBack(label: String, style: BadgeStyle, count: Int): String? = when {
    !style.isOn || count <= 0 -> null
    style == BadgeStyle.NUMERIC -> "$label, $count notification${if (count == 1) "" else "s"}"
    else -> "$label, has notifications"
}

/**
 * The badge drawn at a tile's top end: a dot for [BadgeStyle.DOT], a capped count pill for
 * [BadgeStyle.NUMERIC]. Draws nothing when the style is off or there is no count. [tag] names the
 * badge; its count text is tagged "badge-count-…" for a "badge-…" tag, otherwise "$tag-count".
 */
@Composable
fun NotificationBadge(style: BadgeStyle, count: Int, iconSize: Dp, tag: String, modifier: Modifier = Modifier) {
    if (!style.isOn || count <= 0) return
    val tokens = LocalTokens.current
    when (style) {
        BadgeStyle.OFF -> Unit
        BadgeStyle.DOT -> Box(
            modifier.testTag(tag).size(BADGE_DOT_SIZE).background(tokens.accent, CircleShape),
        )
        BadgeStyle.NUMERIC -> Box(
            modifier.testTag(tag).defaultMinSize(BADGE_MIN_SIZE, BADGE_MIN_SIZE)
                .background(tokens.accent, RoundedCornerShape(50)).padding(horizontal = BADGE_H_PAD, vertical = BADGE_V_PAD),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                badgeText(count),
                Modifier.testTag(countTag(tag)),
                color = onAccent(tokens.accent),
                fontFamily = GhostdeckFonts.ui,
                fontWeight = FontWeight.SemiBold,
                fontSize = badgeFontSize(count, iconSize, LocalDensity.current.fontScale),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * The pill's text size: smaller as digits are added, capped by the icon it sits on, and divided by the
 * font scale so a large system font cannot grow the badge past the icon (it is a mark, not prose).
 */
internal fun badgeFontSize(count: Int, iconSize: Dp, fontScale: Float = 1f): TextUnit {
    val digits = if (count > MAX_BADGE) 3 else "$count".length
    val base = when (digits) { 1 -> 10f; 2 -> 9f; else -> 8f }
    return (minOf(base, iconSize.value * 0.22f) / fontScale.coerceAtLeast(1f)).sp
}

/** Black or white, whichever reads better on [background] (WCAG contrast). */
internal fun onAccent(background: Color): Color {
    val rgb = background.toArgb() and 0xFFFFFF
    return if (Contrast.ratio(rgb, 0x000000) >= Contrast.ratio(rgb, 0xFFFFFF)) Color.Black else Color.White
}
