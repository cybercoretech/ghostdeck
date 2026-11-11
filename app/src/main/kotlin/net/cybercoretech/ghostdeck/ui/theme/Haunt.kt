package net.cybercoretech.ghostdeck.ui.theme

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Haunt (spec 2b.4): a Void widget drifts in 40 dp from the nearest edge with blur, and leaves the same way. */
const val HAUNT_MS = 420
const val HAUNT_DRIFT_DP = 40
private const val HAUNT_BLUR_DP = 12f

enum class HauntEdge { LEFT, RIGHT, TOP, BOTTOM }

/** 0 (gone) to 1 (settled). With [reduceMotion] it is at its target on the first frame: a plain, instant fade. */
@Composable
fun hauntProgress(visible: Boolean, reduceMotion: Boolean): State<Float> {
    val target = if (visible) 1f else 0f
    val anim = remember { Animatable(if (reduceMotion) target else 0f) }
    LaunchedEffect(visible, reduceMotion) {
        if (reduceMotion) anim.snapTo(target)
        else anim.animateTo(target, tween(HAUNT_MS, easing = FastOutSlowInEasing))
    }
    return anim.asState()
}

/**
 * Drifts the content in from [fromEdge] (and back out) with blur on API 31+. When [reduceMotion] only alpha
 * changes, and instantly. The content keeps its layout space either way.
 */
fun Modifier.haunt(visible: Boolean, fromEdge: HauntEdge, reduceMotion: Boolean): Modifier = composed {
    val progress = hauntProgress(visible, reduceMotion)
    val density = LocalDensity.current
    val driftPx = with(density) { HAUNT_DRIFT_DP.dp.toPx() }
    val blurPx = with(density) { HAUNT_BLUR_DP.dp.toPx() }
    Modifier.graphicsLayer {
        val p = progress.value
        alpha = p
        if (!reduceMotion) {
            val off = driftPx * (1f - p)
            when (fromEdge) {
                HauntEdge.LEFT -> translationX = -off
                HauntEdge.RIGHT -> translationX = off
                HauntEdge.TOP -> translationY = -off
                HauntEdge.BOTTOM -> translationY = off
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && p < 1f) {
                val r = blurPx * (1f - p)
                renderEffect = if (r > 0.5f) BlurEffect(r, r, TileMode.Decal) else null
            } else {
                renderEffect = null
            }
        }
    }
}
