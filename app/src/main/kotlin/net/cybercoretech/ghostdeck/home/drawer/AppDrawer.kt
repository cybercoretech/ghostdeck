package net.cybercoretech.ghostdeck.home.drawer

import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.Normalizer
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.cybercoretech.ghostdeck.badges.BadgeCounts
import net.cybercoretech.ghostdeck.catalog.AppEntry
import net.cybercoretech.ghostdeck.catalog.ProfileKind
import net.cybercoretech.ghostdeck.home.AppImage
import net.cybercoretech.ghostdeck.home.NotificationBadge
import net.cybercoretech.ghostdeck.home.TileEnv
import net.cybercoretech.ghostdeck.home.badgeTalkBack
import net.cybercoretech.ghostdeck.commandbar.AppsView
import net.cybercoretech.ghostdeck.home.edit.MIN_TOUCH
import net.cybercoretech.ghostdeck.home.onAccent
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.BadgeStyle
import net.cybercoretech.ghostdeck.model.GridSize
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens

/**
 * The full-screen app drawer: a search field over [AppsView]. Tiles launch through [onLaunch] and long-press
 * through [onLongPress]; a tap on empty space, a pull down or Back calls [onClose]. [backEnabled] is false
 * while a layer above the drawer (the item menu) owns Back. Replaced by the Command Bar (M3a Task 12).
 */
@Composable
fun AppDrawer(
    apps: List<AppEntry>,
    hidden: Set<AppKey>,
    env: TileEnv,
    onLaunch: (AppEntry, Rect?) -> Unit,
    onLongPress: (AppEntry) -> Unit,
    onClose: () -> Unit,
    backEnabled: Boolean = true,
    grid: GridSize = GridSize(),
) {
    val tokens = LocalTokens.current
    var query by rememberSaveable { mutableStateOf("") }
    BackHandler(enabled = backEnabled) { onClose() }
    Box(
        Modifier.fillMaxSize().testTag("app-drawer")
            .background(tokens.glass.copy(alpha = tokens.glassAlpha))
            // A tap on empty space (the scrim) closes. Taps on the field, tiles or letters are consumed first.
            .pointerInput(Unit) { detectTapGestures { onClose() } },
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(12.dp)) {
            DrawerSearch(query, onChange = { query = it })
            AppsView(apps, hidden, env, grid, onLaunch, onLongPress, onPullDown = onClose, modifier = Modifier.weight(1f), query = query)
        }
    }
}

@Composable
private fun DrawerSearch(query: String, onChange: (String) -> Unit) {
    val tokens = LocalTokens.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = MIN_TOUCH)
            .background(tokens.border.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = tokens.text, fontFamily = GhostdeckFonts.ui, fontSize = 16.sp),
            cursorBrush = SolidColor(tokens.accent),
            modifier = Modifier.weight(1f).heightIn(min = MIN_TOUCH).testTag("drawer-search")
                .semantics { contentDescription = "Search apps" },
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth()) {
                    // The field's own description names it; the placeholder is only visual.
                    if (query.isEmpty()) Text(
                        "Search apps", Modifier.clearAndSetSemantics {},
                        color = tokens.muted, fontFamily = GhostdeckFonts.ui, fontSize = 16.sp,
                    )
                    field()
                }
            },
        )
        if (query.isNotEmpty()) {
            Box(
                Modifier.size(MIN_TOUCH).testTag("drawer-search-clear")
                    .clickable { onChange("") }
                    .semantics { contentDescription = "Clear search" },
                contentAlignment = Alignment.Center,
            ) {
                Text("×", Modifier.clearAndSetSemantics {}, color = tokens.muted, fontFamily = GhostdeckFonts.ui, fontSize = 22.sp)
            }
        }
    }
}

