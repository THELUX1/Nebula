package com.nebula.reader.night

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class NebulaNightSettings(
    val enabled: Boolean = false,
    val intensity: Float = 0.86f,
    val preserveColorIllustrations: Boolean = true,
    val betaAccepted: Boolean = false
) {
    val clampedIntensity: Float
        get() = intensity.coerceIn(0.45f, 1.0f)

    fun cacheKey(): String {
        val bucket = (clampedIntensity * 100).toInt()
        return "${bucket}_${if (preserveColorIllustrations) 1 else 0}"
    }

    fun targetBgLum(): Int {
        // Maps 0.45f -> 38 (warm charcoal) up to 1.0f -> 11 (deep OLED warm black)
        val t = ((clampedIntensity - 0.45f) / 0.55f).coerceIn(0f, 1f)
        return (38f - t * 27f).toInt().coerceIn(10, 42)
    }

    fun targetBgComposeColor(): Color {
        val l = targetBgLum()
        return Color((l + 1).coerceAtMost(255), l, (l - 1).coerceAtLeast(0))
    }
}

@Immutable
data class NebulaNightRenderState(
    val isProcessing: Boolean = false,
    val pendingCount: Int = 0,
    val readyCount: Int = 0
)

enum class NightCellKind {
    WHITE_BG_OR_BUBBLE,
    BUBBLE_INK,
    MONOCHROME_ART,
    COLOR_ART
}

internal class NightGridAnalysis(
    val gridW: Int,
    val gridH: Int,
    val cellSize: Int,
    val cellKinds: Array<NightCellKind>,
    val colorMask: BooleanArray,
    val whiteBgMask: BooleanArray,
    val isPredominantlyColor: Boolean
) {
    fun kindAtPixel(x: Int, y: Int): NightCellKind {
        val cx = (x / cellSize).coerceIn(0, gridW - 1)
        val cy = (y / cellSize).coerceIn(0, gridH - 1)
        return cellKinds[cy * gridW + cx]
    }

    fun colorWeightAtPixel(x: Int, y: Int): Float {
        val fx = (x.toFloat() / cellSize) - 0.5f
        val fy = (y.toFloat() / cellSize) - 0.5f
        val x0 = fx.toInt().coerceIn(0, gridW - 1)
        val y0 = fy.toInt().coerceIn(0, gridH - 1)
        val x1 = (x0 + 1).coerceAtMost(gridW - 1)
        val y1 = (y0 + 1).coerceAtMost(gridH - 1)
        val tx = (fx - x0).coerceIn(0f, 1f)
        val ty = (fy - y0).coerceIn(0f, 1f)

        val c00 = if (colorMask[y0 * gridW + x0]) 1f else 0f
        val c10 = if (colorMask[y0 * gridW + x1]) 1f else 0f
        val c01 = if (colorMask[y1 * gridW + x0]) 1f else 0f
        val c11 = if (colorMask[y1 * gridW + x1]) 1f else 0f

        val top = c00 + (c10 - c00) * tx
        val bottom = c01 + (c11 - c01) * tx
        return top + (bottom - top) * ty
    }
}
