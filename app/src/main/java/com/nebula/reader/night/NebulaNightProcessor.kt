package com.nebula.reader.night

import android.graphics.Bitmap
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

internal object NebulaNightProcessor {

    private const val LIGHT_INK_LUM = 234

    /**
     * Builds a warm night-adapted Bitmap without mutating the source Bitmap or cached file on disk.
     */
    suspend fun processBitmap(
        source: Bitmap,
        settings: NebulaNightSettings,
        lowRamDevice: Boolean
    ): Bitmap {
        coroutineContext.ensureActive()

        val safeSrc = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            source.config == Bitmap.Config.HARDWARE
        ) {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            source
        }

        val maxWidth = if (lowRamDevice) 960 else 1320
        val maxHeight = if (lowRamDevice) 1680 else 2200
        val working = downsampleIfNeeded(safeSrc, maxWidth, maxHeight)

        val w = working.width
        val h = working.height
        val pixels = IntArray(w * h)
        working.getPixels(pixels, 0, w, 0, 0, w, h)

        if (working !== safeSrc && working !== source) {
            working.recycle()
        }
        if (safeSrc !== source) {
            safeSrc.recycle()
        }

        coroutineContext.ensureActive()

        val analysis = NebulaNightAnalyzer.analyze(
            pixels = pixels,
            width = w,
            height = h,
            preserveColorIllustrations = settings.preserveColorIllustrations
        )

        coroutineContext.ensureActive()

        val bgLum = settings.targetBgLum()
        val toneCurve = buildMonochromeToneLut(bgLum = bgLum, lightInkLum = LIGHT_INK_LUM)
        val bgOrBubbleLut = buildBackgroundAndBubbleTextLut(bgLum = bgLum, lightInkLum = LIGHT_INK_LUM)
        val detailHighlightFloor = (bgLum + 16).coerceAtMost(64)

        val outPixels = IntArray(w * h)

        for (y in 0 until h) {
            if ((y and 63) == 0) {
                coroutineContext.ensureActive()
            }
            val rowOffset = y * w
            for (x in 0 until w) {
                val argb = pixels[rowOffset + x]
                val a = (argb ushr 24) and 0xFF
                if (a < 8) {
                    outPixels[rowOffset + x] = argb
                    continue
                }

                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF

                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val chroma = maxC - minC
                val lum = (77 * r + 150 * g + 29 * b) ushr 8

                val kind = analysis.kindAtPixel(x, y)

                val mappedPixel = when (kind) {
                    NightCellKind.COLOR_ART -> {
                        if (settings.preserveColorIllustrations) {
                            val colorWeight = analysis.colorWeightAtPixel(x, y)
                            // Preserve true illustration pixels; only smoothly bridge bright neutral edge pixels
                            if (chroma >= 18 || colorWeight >= 0.42f || lum < 228) {
                                argb
                            } else {
                                val adaptedLum = bgOrBubbleLut[lum]
                                val blend = ((0.42f - colorWeight) / 0.42f).coerceIn(0f, 1f) * 0.65f
                                blendNeutralTone(argb, r, g, b, lum, adaptedLum, blend)
                            }
                        } else {
                            adaptColorLuminanceOnly(a, r, g, b, lum, toneCurve[lum])
                        }
                    }

                    NightCellKind.WHITE_BG_OR_BUBBLE,
                    NightCellKind.BUBBLE_INK -> {
                        if (settings.preserveColorIllustrations && chroma >= 28) {
                            // Keep saturated speech-bubble badges/SFX colors intact
                            argb
                        } else {
                            val targetLum = bgOrBubbleLut[lum]
                            warmNeutralArgb(a, targetLum, r, g, b, chroma)
                        }
                    }

                    NightCellKind.MONOCHROME_ART -> {
                        if (settings.preserveColorIllustrations && chroma >= 28) {
                            argb
                        } else {
                            // Differentiate tiny isolated white highlights inside monochrome panels from full white paper
                            val rawMapped = toneCurve[lum]
                            val targetLum = if (lum >= 224 && rawMapped < detailHighlightFloor) {
                                detailHighlightFloor
                            } else {
                                rawMapped
                            }
                            warmNeutralArgb(a, targetLum, r, g, b, chroma)
                        }
                    }
                }

                outPixels[rowOffset + x] = mappedPixel
            }
        }

        val outBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(outPixels, 0, w, 0, 0, w, h)
        return outBitmap
    }

    private fun downsampleIfNeeded(src: Bitmap, maxW: Int, maxH: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= maxW && h <= maxH) return src
        val scale = min(maxW.toFloat() / w.toFloat(), maxH.toFloat() / h.toFloat())
        val targetW = (w * scale).toInt().coerceAtLeast(1)
        val targetH = (h * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, targetW, targetH, true)
    }

    /**
     * Smooth tone-mapping curve for B&W manga drawings, screentones, and gradients.
     * Avoids harsh linear inversion so midtones retain shading detail and paper reaches dark night levels.
     */
    private fun buildMonochromeToneLut(bgLum: Int, lightInkLum: Int): IntArray {
        val span = (lightInkLum - bgLum).coerceAtLeast(1)
        return IntArray(256) { lum ->
            // Compress extreme blacks/whites gently before mapping, then apply subtle perceptual gamma
            val norm = when {
                lum <= 28 -> 0f
                lum >= 242 -> 1f
                else -> (lum - 28f) / (242f - 28f)
            }
            val inverted = 1f - norm
            val shaped = inverted.pow(0.92f)
            (bgLum + shaped * span).toInt().coerceIn(bgLum, lightInkLum)
        }
    }

    /**
     * High-readability curve specifically for white backgrounds & speech bubbles containing dark dialogue text.
     * Snaps bright paper cleanly to bgLum and dark lettering crisply to warm light ink while smoothing anti-aliased edges.
     */
    private fun buildBackgroundAndBubbleTextLut(bgLum: Int, lightInkLum: Int): IntArray {
        val span = (lightInkLum - bgLum).coerceAtLeast(1)
        return IntArray(256) { lum ->
            when {
                lum >= 205 -> bgLum
                lum <= 85 -> lightInkLum
                else -> {
                    val t = (205f - lum) / (205f - 85f)
                    // Smoothstep for crisp anti-aliased dialogue typography
                    val smooth = t * t * (3f - 2f * t)
                    (bgLum + smooth * span).toInt().coerceIn(bgLum, lightInkLum)
                }
            }
        }
    }

    private fun warmNeutralArgb(
        alpha: Int,
        targetLum: Int,
        origR: Int,
        origG: Int,
        origB: Int,
        chroma: Int
    ): Int {
        // Subtle Nebula warm paper tint (+2 R, 0 G, -3 B) to soften blue-light strain
        val baseR = (targetLum + 2).coerceIn(0, 255)
        val baseG = targetLum.coerceIn(0, 255)
        val baseB = (targetLum - 3).coerceIn(0, 255)

        if (chroma <= 10) {
            return (alpha shl 24) or (baseR shl 16) or (baseG shl 8) or baseB
        }

        // Preserve faint tinted grays/sepia lightly so transitions near soft colored strokes stay natural
        val origLum = (77 * origR + 150 * origG + 29 * origB) ushr 8
        val tintWeight = ((chroma - 10) / 28f).coerceIn(0f, 0.35f)
        val r = (baseR + ((origR - origLum) * tintWeight)).toInt().coerceIn(0, 255)
        val g = (baseG + ((origG - origLum) * tintWeight)).toInt().coerceIn(0, 255)
        val b = (baseB + ((origB - origLum) * tintWeight)).toInt().coerceIn(0, 255)
        return (alpha shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun blendNeutralTone(
        origArgb: Int,
        r: Int,
        g: Int,
        b: Int,
        origLum: Int,
        targetLum: Int,
        blend: Float
    ): Int {
        if (blend <= 0.02f) return origArgb
        val a = (origArgb ushr 24) and 0xFF
        val outLum = (origLum + (targetLum - origLum) * blend).toInt().coerceIn(0, 255)
        val delta = outLum - origLum
        val nr = (r + delta).coerceIn(0, 255)
        val ng = (g + delta).coerceIn(0, 255)
        val nb = (b + delta).coerceIn(0, 255)
        return (a shl 24) or (nr shl 16) or (ng shl 8) or nb
    }

    /**
     * Used only when "Preservar ilustraciones a color" is turned OFF:
     * adapts luminance without inverting color hues.
     */
    private fun adaptColorLuminanceOnly(
        alpha: Int,
        r: Int,
        g: Int,
        b: Int,
        origLum: Int,
        targetLum: Int
    ): Int {
        val dr = ((r - origLum) * 0.85f).toInt()
        val dg = ((g - origLum) * 0.85f).toInt()
        val db = ((b - origLum) * 0.85f).toInt()
        val nr = (targetLum + dr).coerceIn(0, 255)
        val ng = (targetLum + dg).coerceIn(0, 255)
        val nb = (targetLum + db).coerceIn(0, 255)
        return (alpha shl 24) or (nr shl 16) or (ng shl 8) or nb
    }
}
