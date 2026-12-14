package com.nebula.reader.night

import android.graphics.Bitmap
import android.os.Build
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

internal object NebulaNightProcessor {

    private const val LIGHT_TEXT_LUM = 236

    /**
     * Transforms ONLY verified speech bubbles, narration boxes, and their dark outlines,
     * leaving characters, skin, white clothing, hair, rooms, landscapes, and illustrations untouched.
     * Never mutates the source Bitmap or cached file on disk.
     */
    suspend fun processBitmap(
        source: Bitmap,
        settings: NebulaNightSettings,
        lowRamDevice: Boolean
    ): Bitmap {
        coroutineContext.ensureActive()

        val safeSrc: Bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            source.config == Bitmap.Config.HARDWARE
        ) {
            source.copy(Bitmap.Config.ARGB_8888, false)
                ?: throw IllegalStateException("No se pudo copiar el bitmap hardware")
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

        val mask = NebulaNightAnalyzer.detectSpeechBubblesAndBoxes(
            pixels = pixels,
            width = w,
            height = h,
            preserveColorIllustrations = settings.preserveColorIllustrations
        )

        // If no verified speech bubbles or narration boxes were found, keep the original illustration intact.
        if (mask.detectedCount == 0) {
            val unchanged = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            unchanged.setPixels(pixels, 0, w, 0, 0, w, h)
            return unchanged
        }

        coroutineContext.ensureActive()

        val bgLum = settings.targetBgLum()
        val interiorLut = buildBubbleAndTextLut(bgLum = bgLum, lightTextLum = LIGHT_TEXT_LUM)
        val borderStrokeLut = buildBorderStrokeLut(bgLum = bgLum)
        val outPixels = IntArray(w * h)

        for (y in 0 until h) {
            if ((y and 63) == 0) {
                coroutineContext.ensureActive()
            }
            val rowOffset = y * w
            for (x in 0 until w) {
                val argb = pixels[rowOffset + x]
                val alphaWeight = mask.sampleAlphaBilinear(x, y)
                if (alphaWeight <= 0) {
                    outPixels[rowOffset + x] = argb
                    continue
                }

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

                // Preserve saturated colored elements (e.g., colored SFX/accent badges) when option is enabled
                if (settings.preserveColorIllustrations && chroma >= 30) {
                    outPixels[rowOffset + x] = argb
                    continue
                }

                val isBorder = mask.isBorderNodeAt(x, y)
                val targetLum = if (isBorder && lum <= 155) {
                    borderStrokeLut[lum]
                } else {
                    interiorLut[lum]
                }

                val transformedArgb = warmNeutralArgb(a, targetLum, r, g, b, chroma)

                outPixels[rowOffset + x] = if (alphaWeight >= 250) {
                    transformedArgb
                } else {
                    lerpArgb(argb, transformedArgb, alphaWeight / 255f)
                }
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
     * Converts white speech-bubble/box background cleanly to dark night tone while converting
     * black dialogue text to crisp warm white and adapting gray anti-aliased strokes smoothly.
     */
    private fun buildBubbleAndTextLut(bgLum: Int, lightTextLum: Int): IntArray {
        val span = (lightTextLum - bgLum).coerceAtLeast(1)
        return IntArray(256) { lum ->
            when {
                lum >= 210 -> bgLum
                lum <= 88 -> lightTextLum
                else -> {
                    val t = (210f - lum) / (210f - 88f)
                    val smooth = t * t * (3f - 2f * t)
                    (bgLum + smooth * span).toInt().coerceIn(bgLum, lightTextLum)
                }
            }
        }
    }

    /**
     * Converts dark speech-bubble/box outer contour lines into subtle light-gray borders
     * so bubbles remain cleanly delineated without harsh white or leftover black halos.
     */
    private fun buildBorderStrokeLut(bgLum: Int): IntArray {
        val softBorderLight = (bgLum + 105).coerceIn(120, 165)
        val midBorderLight = (bgLum + 55).coerceIn(72, 112)
        return IntArray(256) { lum ->
            when {
                lum <= 80 -> softBorderLight
                lum >= 160 -> bgLum + 10
                else -> {
                    val t = (lum - 80f) / 80f
                    (softBorderLight + t * (midBorderLight - softBorderLight)).toInt()
                        .coerceIn(bgLum, softBorderLight)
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
        val baseR = (targetLum + 2).coerceIn(0, 255)
        val baseG = targetLum.coerceIn(0, 255)
        val baseB = (targetLum - 3).coerceIn(0, 255)

        if (chroma <= 10) {
            return (alpha shl 24) or (baseR shl 16) or (baseG shl 8) or baseB
        }

        val origLum = (77 * origR + 150 * origG + 29 * origB) ushr 8
        val tintWeight = ((chroma - 10) / 28f).coerceIn(0f, 0.30f)
        val r = (baseR + ((origR - origLum) * tintWeight)).toInt().coerceIn(0, 255)
        val g = (baseG + ((origG - origLum) * tintWeight)).toInt().coerceIn(0, 255)
        val b = (baseB + ((origB - origLum) * tintWeight)).toInt().coerceIn(0, 255)
        return (alpha shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun lerpArgb(orig: Int, target: Int, t: Float): Int {
        val ct = t.coerceIn(0f, 1f)
        val a = (orig ushr 24) and 0xFF
        val r0 = (orig ushr 16) and 0xFF
        val g0 = (orig ushr 8) and 0xFF
        val b0 = orig and 0xFF

        val r1 = (target ushr 16) and 0xFF
        val g1 = (target ushr 8) and 0xFF
        val b1 = target and 0xFF

        val r = (r0 + (r1 - r0) * ct).toInt().coerceIn(0, 255)
        val g = (g0 + (g1 - g0) * ct).toInt().coerceIn(0, 255)
        val b = (b0 + (b1 - b0) * ct).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}
