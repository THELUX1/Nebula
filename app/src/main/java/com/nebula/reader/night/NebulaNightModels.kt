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
        return "v2_${bucket}_${if (preserveColorIllustrations) 1 else 0}"
    }

    fun targetBgLum(): Int {
        // Maps 0.45f -> 38 (warm dark gray) up to 1.0f -> 12 (deep OLED warm black)
        val t = ((clampedIntensity - 0.45f) / 0.55f).coerceIn(0f, 1f)
        return (38f - t * 26f).toInt().coerceIn(11, 42)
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

internal enum class ElementKind {
    SPEECH_BUBBLE,
    NARRATION_BOX
}

internal class SelectiveElementMask(
    val maskW: Int,
    val maskH: Int,
    val step: Int,
    /**
     * 0..255 smooth alpha weight per node in mask space (0 = keep exact original illustration,
     * 255 = inside verified speech bubble or narration box).
     */
    val alpha: ByteArray,
    /**
     * True for perimeter stroke pixels belonging to the dark outline of a verified bubble/box,
     * allowing dark outlines to lighten cleanly without touching outside artwork.
     */
    val isBorderStroke: BooleanArray,
    val detectedCount: Int
) {
    fun sampleAlphaBilinear(px: Int, py: Int): Int {
        if (detectedCount == 0) return 0
        val fx = (px.toFloat() / step) - 0.5f
        val fy = (py.toFloat() / step) - 0.5f
        val x0 = fx.toInt().coerceIn(0, maskW - 1)
        val y0 = fy.toInt().coerceIn(0, maskH - 1)
        val x1 = (x0 + 1).coerceAtMost(maskW - 1)
        val y1 = (y0 + 1).coerceAtMost(maskH - 1)
        val tx = fx - x0
        val ty = fy - y0

        val a00 = alpha[y0 * maskW + x0].toInt() and 0xFF
        val a10 = alpha[y0 * maskW + x1].toInt() and 0xFF
        val a01 = alpha[y1 * maskW + x0].toInt() and 0xFF
        val a11 = alpha[y1 * maskW + x1].toInt() and 0xFF

        if ((a00 or a10 or a01 or a11) == 0) return 0
        if ((a00 and a10 and a01 and a11) == 255) return 255

        val cTx = tx.coerceIn(0f, 1f)
        val cTy = ty.coerceIn(0f, 1f)
        val top = a00 + (a10 - a00) * cTx
        val bot = a01 + (a11 - a01) * cTx
        return (top + (bot - top) * cTy).toInt().coerceIn(0, 255)
    }

    fun isBorderNodeAt(px: Int, py: Int): Boolean {
        val mx = (px / step).coerceIn(0, maskW - 1)
        val my = (py / step).coerceIn(0, maskH - 1)
        return isBorderStroke[my * maskW + mx]
    }
}
