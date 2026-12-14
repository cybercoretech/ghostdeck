package net.cybercoretech.ghostdeck.home

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Rect
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.function.Consumer
import net.cybercoretech.ghostdeck.model.AppItem
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.FolderItem
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.ShortcutItem
import net.cybercoretech.ghostdeck.platform.AppLauncher
import net.cybercoretech.ghostdeck.theme.Contrast
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckFonts
import net.cybercoretech.ghostdeck.ui.theme.GlassSurface
import net.cybercoretech.ghostdeck.ui.theme.LocalTokens
import net.cybercoretech.ghostdeck.ui.theme.applySheetBlur

private const val COLUMNS = 4
private const val SHEET_BLUR_PX = 48
private val CHILD_ICON = 48.dp

internal fun Context.findWindow(): Window? = when (this) {
    is ComponentActivity -> window
    is ContextWrapper -> baseContext.findWindow()
    else -> null
}

/** Launching a child closes the sheet. */
private class DismissingLauncher(private val inner: AppLauncher, private val dismiss: () -> Unit) : AppLauncher by inner {
    override fun launch(key: AppKey, bounds: Rect?) { inner.launch(key, bounds); dismiss() }
    override fun launchShortcut(item: ShortcutItem, bounds: Rect?) { inner.launchShortcut(item, bounds); dismiss() }
}

/**
 * Blurs the wallpaper behind a sheet for as long as it is composed (where the system allows it) and
 * returns the glass opacity the sheet must use: lower with blur, opaque enough to read without it.
 */
@Composable
internal fun rememberSheetAlpha(): Float {
    val tokens = LocalTokens.current
    val context = LocalContext.current
    val window = context.findWindow()
    DisposableEffect(window) {
        if (window == null) return@DisposableEffect onDispose {}
        applySheetBlur(window, SHEET_BLUR_PX)
        // Battery saver can switch cross-window blur off (and on) while the sheet is open: follow it.
        val listener = Consumer<Boolean> { enabled ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) window.setBackgroundBlurRadius(if (enabled) SHEET_BLUR_PX else 0)
        }
        val wm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(WindowManager::class.java) else null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) wm?.addCrossWindowBlurEnabledListener(context.mainExecutor, listener)
        onDispose {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                wm?.removeCrossWindowBlurEnabledListener(listener)
                window.setBackgroundBlurRadius(0)
            }
        }
    }
    return Contrast.overlaySheetAlpha(tokens.glassAlpha)
}

/** Full-screen scrim with a glass panel of the folder's children. Blurs the wallpaper where the system allows it. */
@Composable
fun FolderSheet(folder: FolderItem, env: TileEnv, onMoveOut: (String) -> Unit, onDismiss: () -> Unit) {
    val tokens = LocalTokens.current
    val alpha = rememberSheetAlpha()
    // The child whose long-press menu is open; the sheet stays up while it is, and after a move.
    var childMenu by remember(folder.id) { mutableStateOf<Item?>(null) }
    val sheetEnv = remember(env, onDismiss) {
        env.copy(launcher = DismissingLauncher(env.launcher, onDismiss), layer = env.layer + 1)
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            Modifier.padding(24.dp).fillMaxWidth().testTag("folder-sheet")
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
            alpha = alpha,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    folder.name, color = tokens.text, fontFamily = GhostdeckFonts.display,
                    fontWeight = FontWeight.SemiBold, fontSize = 20.sp,
                )
                env.visibleChildren(folder).chunked(COLUMNS).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEachIndexed { i, child ->
                            ItemTile(
                                child, sheetEnv, CHILD_ICON, showLabel = true, index = i,
                                modifier = Modifier.weight(1f).height(84.dp),
                                onLongClick = { childMenu = child },
                            )
                        }
                        repeat(COLUMNS - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
        childMenu?.let { child ->
            GlassSurface(
                Modifier.padding(24.dp).fillMaxWidth().testTag("folder-child-menu")
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                alpha = alpha,
            ) {
                Column(Modifier.padding(vertical = 12.dp)) {
                    SheetMenuRow("Move to home", "folder-move-out-${child.id}") {
                        onMoveOut(child.id)
                        childMenu = null
                    }
                    if (child is AppItem) SheetMenuRow("App info", "folder-app-info") {
                        env.launcher.appInfo(child.app)
                        childMenu = null
                    }
                    SheetMenuRow("Cancel", "folder-menu-cancel") { childMenu = null }
                }
            }
        }
    }
}

/** A folder-sheet menu row: full width, at least 48 dp. */
@Composable
private fun SheetMenuRow(label: String, tag: String, onClick: () -> Unit) {
    val tokens = LocalTokens.current
    Text(
        label,
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp).testTag(tag),
        color = tokens.text, fontFamily = GhostdeckFonts.ui, fontSize = 15.sp,
    )
}
