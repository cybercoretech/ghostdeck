package net.cybercoretech.ghostdeck.home.edit

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.home.rememberSheetAlpha
import net.cybercoretech.ghostdeck.model.TileKind
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.GlassSurface
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens
import net.cybercoretech.ghostdeck.widgets.host.ProviderEntry

/** The copy that says what Ghostdeck can and can't do to an Android widget (spec 9.0). */
internal const val APP_WIDGET_LIMIT_NOTE = "Android widgets keep their own look; Ghostdeck can only frame them."

internal data class TileOffer(val kind: TileKind, val title: String, val description: String)

/** The six built-in tiles, one line each. */
internal val TILE_OFFERS = listOf(
    TileOffer(TileKind.CLOCK, "Clock", "The time and date, in a style you pick."),
    TileOffer(TileKind.NEXT_ALARM, "Next alarm", "When your next alarm rings."),
    TileOffer(TileKind.BATTERY, "Battery", "Charge level, and how long until full."),
    TileOffer(TileKind.QUICK_NOTE, "Quick note", "A note you can type on the home screen."),
    TileOffer(TileKind.NEXT_EVENT, "Next event", "Your next calendar event. Asks for calendar access when added."),
    TileOffer(TileKind.SYSTEM, "System", "Battery, storage, memory, uptime and network at a glance."),
)

private const val GHOSTDECK_SOURCE = "Ghostdeck"
private val PREVIEW_SIZE = 48.dp

internal fun providerKey(e: ProviderEntry) = "${e.provider.flattenToString()}-${e.userSerial}"

private fun matches(query: String, vararg fields: String) = query.isEmpty() || fields.any { it.contains(query, ignoreCase = true) }

/**
 * One picker for every widget (spec 9.0): Ghostdeck's built-in tiles first, then the Android widgets of each
 * profile with their own previews. Search filters both lists. While a bind is in flight ([busy]) the Android
 * widget rows are disabled, so a second bind can't start.
 */
@Composable
fun WidgetPickerSheet(
    providers: List<ProviderEntry>,
    profiles: Map<Long, ProfileKind>,
    busy: Boolean,
    onPickTile: (TileKind) -> Unit,
    onPickProvider: (ProviderEntry) -> Unit,
    onDismiss: () -> Unit,
    loadPreview: (ProviderEntry) -> Bitmap? = { null },
) {
    val tokens = LocalTokens.current
    val alpha = rememberSheetAlpha()
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    val tiles = remember(q) { TILE_OFFERS.filter { matches(q, it.title, it.description) } }
    val found = remember(providers, q) { providers.filter { matches(q, it.label, it.appLabel) } }
    Box(
        // A tap on the scrim dismisses; Back does too. No clickable here: it would merge the whole sheet into one TalkBack node.
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) },
        contentAlignment = Alignment.BottomCenter,
    ) {
        GlassSurface(
            Modifier.statusBarsPadding().navigationBarsPadding().padding(12.dp).fillMaxWidth().fillMaxHeight(0.85f).testTag("widget-picker")
                // Swallows taps on the panel without making it one clickable node for TalkBack.
                .pointerInput(Unit) { detectTapGestures { } },
            alpha = alpha,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Add widgets", color = tokens.text, fontFamily = GhostdeckFonts.display, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = tokens.text, fontFamily = GhostdeckFonts.ui, fontSize = 16.sp),
                    cursorBrush = SolidColor(tokens.accent),
                    modifier = Modifier.fillMaxWidth().testTag("widget-search"),
                    decorationBox = { field ->
                        Box(Modifier.fillMaxWidth().heightIn(min = MIN_TOUCH).background(tokens.border.copy(alpha = 0.35f), RoundedCornerShape(12.dp)).padding(12.dp)) {
                            if (query.isEmpty()) Text("Search widgets", color = tokens.muted, fontFamily = GhostdeckFonts.ui, fontSize = 16.sp)
                            field()
                        }
                    },
                )
                LazyColumn(Modifier.weight(1f).testTag("widget-list")) {
                    if (tiles.isNotEmpty()) {
                        item("h-tiles") { Header("Ghostdeck widgets") }
                        items(tiles, key = { "tile-${it.kind}" }) { offer -> TileRow(offer) { onPickTile(offer.kind) } }
                    }
                    if (found.isNotEmpty()) {
                        item("h-providers") { Header("Android widgets") }
                        item("limit") { LimitNote() }
                        items(found, key = { "provider-${providerKey(it)}" }) { entry ->
                            ProviderRow(entry, profiles[entry.userSerial], busy, loadPreview) { onPickProvider(entry) }
                        }
                    }
                    if (tiles.isEmpty() && found.isEmpty()) {
                        item("none") {
                            Text(
                                "No widget matches \"$q\".", Modifier.padding(vertical = 12.dp).testTag("widget-none"),
                                color = tokens.muted, fontFamily = GhostdeckFonts.ui, fontSize = 14.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text.uppercase(), Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() },
        color = LocalTokens.current.accentAlt, fontFamily = GhostdeckFonts.mono, fontSize = 12.sp,
    )
}

@Composable
private fun LimitNote() {
    Text(
        APP_WIDGET_LIMIT_NOTE, Modifier.padding(bottom = 6.dp).testTag("widget-limit"),
        color = LocalTokens.current.muted, fontFamily = GhostdeckFonts.ui, fontSize = 13.sp, lineHeight = 18.sp,
    )
}

@Composable
private fun TileRow(offer: TileOffer, onClick: () -> Unit) {
    val tokens = LocalTokens.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = MIN_TOUCH).clickable(onClick = onClick).padding(vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = "${offer.title}, Ghostdeck widget. ${offer.description}" }
            .testTag("widget-tile-${offer.kind.name}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(PREVIEW_SIZE).background(tokens.accent.copy(alpha = 0.18f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Text(offer.title.first().toString(), color = tokens.accent, fontFamily = GhostdeckFonts.display, fontSize = 20.sp)
        }
        Column(Modifier.weight(1f)) {
            Text(offer.title, color = tokens.text, fontFamily = GhostdeckFonts.ui, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(offer.description, color = tokens.muted, fontFamily = GhostdeckFonts.ui, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Badge(GHOSTDECK_SOURCE, "widget-badge-tile-${offer.kind.name}")
    }
}

@Composable
private fun ProviderRow(entry: ProviderEntry, profile: ProfileKind?, busy: Boolean, loadPreview: (ProviderEntry) -> Bitmap?, onClick: () -> Unit) {
    val tokens = LocalTokens.current
    val preview by produceState<Bitmap?>(null, entry) { value = withContext(Dispatchers.IO) { loadPreview(entry) } }
    val key = providerKey(entry)
    val source = entry.appLabel.ifBlank { entry.provider.packageName }
    Row(
        Modifier.fillMaxWidth().heightIn(min = MIN_TOUCH).clickable(enabled = !busy, onClick = onClick).padding(vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = "${entry.label}, ${source} widget" + (profile?.badge()?.let { ", $it" } ?: "") }
            .testTag("widget-provider-$key"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(PREVIEW_SIZE).background(tokens.border.copy(alpha = 0.35f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            val bmp = preview
            if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.size(PREVIEW_SIZE).clearAndSetSemantics { }, contentScale = ContentScale.Fit)
            else Text(entry.label.take(1), color = tokens.muted, fontFamily = GhostdeckFonts.display, fontSize = 20.sp)
        }
        Column(Modifier.weight(1f)) {
            Text(
                entry.label, color = if (busy) tokens.muted else tokens.text, fontFamily = GhostdeckFonts.ui, fontSize = 16.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text("${entry.minSpanCells.first} × ${entry.minSpanCells.second}", color = tokens.muted, fontFamily = GhostdeckFonts.mono, fontSize = 11.sp)
        }
        profile?.badge()?.let { Badge(it, "widget-profile-$key") }
        Badge(source, "widget-badge-provider-$key")
    }
}

@Composable
private fun Badge(text: String, tag: String) {
    Text(
        text, Modifier.testTag(tag),
        color = LocalTokens.current.accentAlt, fontFamily = GhostdeckFonts.mono, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}
