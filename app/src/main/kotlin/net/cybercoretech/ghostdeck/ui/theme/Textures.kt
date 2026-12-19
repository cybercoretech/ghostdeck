package net.cybercoretech.ghostdeck.ui.theme

import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

/** How the Terminal texture is drawn: an AGSL shader (33+), static lines, or nothing. */
enum class TextureMode { SHADER, STATIC, NONE }

/**
 * "off" draws nothing. Reduced motion or battery saver keep only static lines, and only when the user chose "on".
 * Otherwise 33+ gets the shader and older systems the static lines.
 */
fun textureMode(sdk: Int, pref: String, reduceMotion: Boolean, powerSave: Boolean): TextureMode = when {
    pref == "off" -> TextureMode.NONE
    reduceMotion || powerSave -> if (pref == "on") TextureMode.STATIC else TextureMode.NONE
    sdk >= 33 -> TextureMode.SHADER
    else -> TextureMode.STATIC
}

/** Gap between streamed Why this? lines: 80 ms each, but never more than 600 ms in all. */
fun streamDelayMs(lines: Int): Long = if (lines <= 1) 0L else min(80L, 600L / lines)

/** What [terminalTexture] actually drew, for tests: SHADER can fall back to STATIC. */
internal val TextureModeKey = SemanticsPropertyKey<TextureMode>("TextureMode")
private var SemanticsPropertyReceiver.textureMode by TextureModeKey

private const val GLOW_MS = 600
private val fallbackLogged = AtomicBoolean(false)

private const val SCANLINES = """
uniform float2 size;
layout(color) uniform half4 accent;
uniform float lineAlpha;
uniform float glow;
half4 main(float2 p) {
    float line = step(2.0, mod(p.y, 3.0));
    float2 c = p / size - 0.5;
    float g = glow * 0.18 * (1.0 - smoothstep(0.0, 0.7, length(c)));
    float a = line * lineAlpha + g;
    return half4(accent.rgb * a, a);
}
"""

/** The scanline + glow shader; only called on 33+. */
fun defaultScanlineShader(): Any? = if (Build.VERSION.SDK_INT >= 33) Scanlines.create() else null

@RequiresApi(33)
private object Scanlines {
    fun create(): Any = RuntimeShader(SCANLINES)

    fun update(shader: Any, size: Size, accent: Int, lineAlpha: Float, glow: Float) {
        val s = shader as RuntimeShader
        s.setFloatUniform("size", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        s.setColorUniform("accent", accent)
        s.setFloatUniform("lineAlpha", lineAlpha)
        s.setFloatUniform("glow", glow)
    }
}

/**
 * Terminal Ghost's scanlines over a panel (design §6). SHADER: 1 px lines every 3 px plus a soft accent glow that
 * plays once (≤ 600 ms) when this first composes, then static. STATIC: the same lines drawn once, 4% ("subtle") or
 * 7% ("on"). Any failure building the shader falls back to STATIC, logged once without any text.
 */
@Composable
fun Modifier.terminalTexture(mode: TextureMode, subtle: Boolean, shaderFactory: () -> Any? = ::defaultScanlineShader): Modifier {
    val accent = LocalTokens.current.accent
    val lineAlpha = if (subtle) 0.04f else 0.07f
    val shader = remember(mode, shaderFactory) {
        if (mode != TextureMode.SHADER || Build.VERSION.SDK_INT < 33) null
        else runCatching { shaderFactory() as? Shader }.onFailure { logFallback(it) }.getOrNull()
    }
    val drawn = when {
        mode == TextureMode.SHADER && shader == null -> TextureMode.STATIC
        mode == TextureMode.SHADER && Build.VERSION.SDK_INT < 33 -> TextureMode.STATIC
        else -> mode
    }
    val glow = remember { Animatable(1f) }
    if (drawn == TextureMode.SHADER) LaunchedEffect(Unit) { glow.animateTo(0f, tween(GLOW_MS)) }
    val probe = semantics { textureMode = drawn }
    return when (drawn) {
        TextureMode.NONE -> this.then(probe)
        TextureMode.STATIC -> this.then(probe).drawWithCache {
            val color = accent.copy(alpha = lineAlpha)
            val ys = lineYs(size.height)
            onDrawBehind { ys.forEach { y -> drawRect(color, Offset(0f, y), Size(size.width, 1f)) } }
        }
        TextureMode.SHADER -> {
            val s = shader!!
            // A shader that fails while drawing drops to the static lines for good.
            val failed = remember(s) { AtomicBoolean(false) }
            this.then(probe).drawWithCache {
                val brush = ShaderBrush(s)
                val argb = accent.toArgb()
                val color = accent.copy(alpha = lineAlpha)
                val ys = lineYs(size.height)
                onDrawBehind {
                    if (!failed.get()) runCatching {
                        if (Build.VERSION.SDK_INT >= 33) Scanlines.update(s, size, argb, lineAlpha, glow.value)
                        drawRect(brush)
                    }.onFailure { failed.set(true); logFallback(it) }
                    if (failed.get()) ys.forEach { y -> drawRect(color, Offset(0f, y), Size(size.width, 1f)) }
                }
            }
        }
    }
}

/** 1 px lines every 3 px, starting 2 px down. */
private fun lineYs(height: Float): List<Float> = generateSequence(2f) { it + 3f }.takeWhile { it < height }.toList()

private fun logFallback(e: Throwable) {
    if (fallbackLogged.compareAndSet(false, true)) Log.w("Ghostdeck", "texture shader unavailable (${e.javaClass.simpleName}); using static lines")
}
