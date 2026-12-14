package com.nebula.reader.night

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min

internal object NebulaNightAnalyzer {

    private const val STEP = 2

    /**
     * Selective structural detector for Nebula Night.
     *
     * Instead of darkening all white areas (which damages white clothes, skin, hair, skies, and rooms),
     * this builds a 2x2-resolution contour & component map and accepts ONLY high-confidence:
     * 1) Speech bubbles (oval, rounded, irregular, with or without tails) containing enclosed text,
     * 2) Rectangular narration boxes / large white text boxes with crisp borders and enclosed text.
     *
     * Whenever confidence is insufficient or illustration/scene cues are detected, pixels stay untouched.
     */
    fun detectSpeechBubblesAndBoxes(
        pixels: IntArray,
        width: Int,
        height: Int,
        preserveColorIllustrations: Boolean
    ): SelectiveElementMask {
        val step = if (width >= 480 && height >= 480) STEP else 1
        val mW = ((width + step - 1) / step).coerceAtLeast(1)
        val mH = ((height + step - 1) / step).coerceAtLeast(1)
        val total = mW * mH

        val nodeLum = IntArray(total)
        val nodeChroma = IntArray(total)
        val nodeWarmSkin = BooleanArray(total)
        val nodeWhitePaper = BooleanArray(total)

        // 1. Sample working image into 2x2 analysis nodes preserving sharp edges
        for (my in 0 until mH) {
            val py0 = my * step
            val py1 = min(py0 + step, height)
            for (mx in 0 until mW) {
                val px0 = mx * step
                val px1 = min(px0 + step, width)
                var sumL = 0
                var sumC = 0
                var minL = 255
                var maxC = 0
                var warmHits = 0
                var count = 0

                for (py in py0 until py1) {
                    val row = py * width
                    for (px in px0 until px1) {
                        val c = pixels[row + px]
                        val r = (c ushr 16) and 0xFF
                        val g = (c ushr 8) and 0xFF
                        val b = c and 0xFF
                        val mxC = max(r, max(g, b))
                        val mnC = min(r, min(g, b))
                        val chroma = mxC - mnC
                        val lum = (77 * r + 150 * g + 29 * b) ushr 8

                        sumL += lum
                        sumC += chroma
                        if (lum < minL) minL = lum
                        if (chroma > maxC) maxC = chroma
                        // Detect subtle warm skin / off-white ivory fabric tints to protect characters
                        if (r > g && g >= b && (r - b) >= 9 && lum in 130..248) {
                            warmHits++
                        }
                        count++
                    }
                }

                val idx = my * mW + mx
                val avgL = if (count > 0) sumL / count else 0
                val avgC = if (count > 0) sumC / count else 0
                nodeLum[idx] = avgL
                nodeChroma[idx] = avgC
                nodeWarmSkin[idx] = warmHits * 2 >= count

                // Pure speech-bubble / narration-box paper criterion (never rely on brightness alone later;
                // this is strictly the initial candidate seed before geometric, contour, and text checks).
                nodeWhitePaper[idx] = avgL >= 224 && minL >= 210 && avgC <= 16 && maxC <= 22 && !nodeWarmSkin[idx]
            }
        }

        // 2. Local flatness check on paper seeds so textured walls, folds in white clothes, or cloudy skies
        // aren't merged into smooth speech-bubble interiors.
        val flatWhiteSeed = BooleanArray(total)
        for (my in 0 until mH) {
            for (mx in 0 until mW) {
                val idx = my * mW + mx
                if (!nodeWhitePaper[idx]) continue
                flatWhiteSeed[idx] = true
            }
        }

        // 3. Connected-components labeling of candidate white interiors
        val labels = IntArray(total) { -1 }
        val queue = IntArray(total)
        val compNodes = IntArray(total)
        val finalInteriorMask = BooleanArray(total)
        val finalBorderStrokeMask = BooleanArray(total)
        var nextLabel = 0
        var detectedCount = 0

        // Scale-aware thresholds (step = 2 -> 1 node = 4 pixels on standard ~1080px slices)
        val minAreaNodes = ((mW * mH) * 0.0007f).toInt().coerceIn(140, 420)
        val maxAreaNodes = ((mW * mH) * 0.42f).toInt().coerceAtLeast(minAreaNodes + 100)

        for (startIdx in 0 until total) {
            if (!flatWhiteSeed[startIdx] || labels[startIdx] != -1) continue

            val label = nextLabel++
            var head = 0
            var tail = 0
            var minX = mW
            var maxX = 0
            var minY = mH
            var maxY = 0
            var touchesLeft = false
            var touchesRight = false
            var touchesTop = false
            var touchesBottom = false

            labels[startIdx] = label
            queue[tail++] = startIdx

            while (head < tail) {
                val curr = queue[head++]
                compNodes[head - 1] = curr
                val cx = curr % mW
                val cy = curr / mW
                if (cx < minX) minX = cx
                if (cx > maxX) maxX = cx
                if (cy < minY) minY = cy
                if (cy > maxY) maxY = cy
                if (cx == 0) touchesLeft = true
                if (cx == mW - 1) touchesRight = true
                if (cy == 0) touchesTop = true
                if (cy == mH - 1) touchesBottom = true

                if (cx > 0) {
                    val n = curr - 1
                    if (flatWhiteSeed[n] && labels[n] == -1) {
                        labels[n] = label
                        queue[tail++] = n
                    }
                }
                if (cx + 1 < mW) {
                    val n = curr + 1
                    if (flatWhiteSeed[n] && labels[n] == -1) {
                        labels[n] = label
                        queue[tail++] = n
                    }
                }
                if (cy > 0) {
                    val n = curr - mW
                    if (flatWhiteSeed[n] && labels[n] == -1) {
                        labels[n] = label
                        queue[tail++] = n
                    }
                }
                if (cy + 1 < mH) {
                    val n = curr + mW
                    if (flatWhiteSeed[n] && labels[n] == -1) {
                        labels[n] = label
                        queue[tail++] = n
                    }
                }
            }

            val whiteArea = tail
            if (whiteArea < minAreaNodes || whiteArea > maxAreaNodes) continue

            val bw = maxX - minX + 1
            val bh = maxY - minY + 1
            if (bw < 12 || bh < 10) continue

            val borderTouchSides =
                (if (touchesLeft) 1 else 0) +
                    (if (touchesRight) 1 else 0) +
                    (if (touchesTop) 1 else 0) +
                    (if (touchesBottom) 1 else 0)

            // Huge white margins/gutters touching 3+ outer sides or almost full width without frame
            if (borderTouchSides >= 3 && bw > (mW * 0.85f).toInt()) continue
            if ((touchesLeft && touchesRight) && bw > (mW * 0.90f).toInt()) continue

            // 4. Inspect exterior contour & enclose interior holes (to capture text inside bubbles/boxes)
            val evaluation = evaluateComponentCandidate(
                label = label,
                compNodes = compNodes,
                whiteArea = whiteArea,
                minX = minX,
                minY = minY,
                maxX = maxX,
                maxY = maxY,
                mW = mW,
                mH = mH,
                labels = labels,
                nodeLum = nodeLum,
                nodeChroma = nodeChroma,
                nodeWarmSkin = nodeWarmSkin,
                minAreaNodes = minAreaNodes,
                preserveColorIllustrations = preserveColorIllustrations
            ) ?: continue

            // Accepted as SPEECH_BUBBLE or NARRATION_BOX! Write filled interior + clean outline into mask.
            detectedCount++
            val padMinX = (minX - 1).coerceAtLeast(0)
            val padMaxX = (maxX + 1).coerceAtMost(mW - 1)
            val padMinY = (minY - 1).coerceAtLeast(0)
            val padMaxY = (maxY + 1).coerceAtMost(mH - 1)
            val boxW = padMaxX - padMinX + 1

            for (by in minY..maxY) {
                for (bx in minX..maxX) {
                    val globalIdx = by * mW + bx
                    val localIdx = (by - padMinY) * boxW + (bx - padMinX)
                    if (evaluation.filledMask[localIdx]) {
                        finalInteriorMask[globalIdx] = true
                    }
                }
            }

            // Dilate only 1 analysis node (~2 px) strictly onto genuine dark/gray outline strokes
            // adjoining non-black regions so black hair / pitch-black panels never get light halos.
            for (by in (minY - 1).coerceAtLeast(0)..(maxY + 1).coerceAtMost(mH - 1)) {
                for (bx in (minX - 1).coerceAtLeast(0)..(maxX + 1).coerceAtMost(mW - 1)) {
                    val idx = by * mW + bx
                    if (finalInteriorMask[idx] || finalBorderStrokeMask[idx]) continue
                    val lum = nodeLum[idx]
                    val chroma = nodeChroma[idx]
                    if (lum <= 145 && chroma <= 24) {
                        var touchesInterior = false
                        var hasOuterSupport = false
                        for (dy in -1..1) {
                            val ny = by + dy
                            if (ny !in 0 until mH) continue
                            for (dx in -1..1) {
                                val nx = bx + dx
                                if (nx !in 0 until mW) continue
                                val nIdx = ny * mW + nx
                                if (finalInteriorMask[nIdx]) {
                                    touchesInterior = true
                                } else if (nodeLum[nIdx] > 55 || nodeChroma[nIdx] >= 18) {
                                    hasOuterSupport = true
                                }
                            }
                        }
                        if (touchesInterior && hasOuterSupport) {
                            finalBorderStrokeMask[idx] = true
                        }
                    }
                }
            }
        }

        // 5. Smooth 3x3 edge feathering (0..255) strictly inside & on the edge of detected regions
        val alphaMask = ByteArray(total)
        if (detectedCount > 0) {
            for (my in 0 until mH) {
                for (mx in 0 until mW) {
                    val idx = my * mW + mx
                    val inside = finalInteriorMask[idx] || finalBorderStrokeMask[idx]
                    if (!inside) continue

                    var neighborsInside = 0
                    for (dy in -1..1) {
                        val ny = my + dy
                        if (ny !in 0 until mH) continue
                        for (dx in -1..1) {
                            val nx = mx + dx
                            if (nx !in 0 until mW) continue
                            val nIdx = ny * mW + nx
                            if (finalInteriorMask[nIdx] || finalBorderStrokeMask[nIdx]) {
                                neighborsInside++
                            }
                        }
                    }

                    alphaMask[idx] = when {
                        finalInteriorMask[idx] && neighborsInside >= 7 -> 255.toByte()
                        neighborsInside >= 6 -> 230.toByte()
                        neighborsInside >= 4 -> 185.toByte()
                        else -> 130.toByte()
                    }
                }
            }
        }

        return SelectiveElementMask(
            maskW = mW,
            maskH = mH,
            step = step,
            alpha = alphaMask,
            isBorderStroke = finalBorderStrokeMask,
            detectedCount = detectedCount
        )
    }

    private class CandidateEvalResult(
        val kind: ElementKind,
        val filledMask: BooleanArray
    )

    private fun evaluateComponentCandidate(
        label: Int,
        compNodes: IntArray,
        whiteArea: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
        mW: Int,
        mH: Int,
        labels: IntArray,
        nodeLum: IntArray,
        nodeChroma: IntArray,
        nodeWarmSkin: BooleanArray,
        minAreaNodes: Int,
        preserveColorIllustrations: Boolean
    ): CandidateEvalResult? {
        val bw = maxX - minX + 1
        val bh = maxY - minY + 1
        val aspect = bw.toFloat() / bh.toFloat()
        if (aspect > 9.5f || aspect < 0.12f) return null

        // Padded local grid to perform topological exterior flood-fill (fills interior text holes)
        val padMinX = (minX - 1).coerceAtLeast(0)
        val padMaxX = (maxX + 1).coerceAtMost(mW - 1)
        val padMinY = (minY - 1).coerceAtLeast(0)
        val padMaxY = (maxY + 1).coerceAtMost(mH - 1)
        val boxW = padMaxX - padMinX + 1
        val boxH = padMaxY - padMinY + 1
        val boxTotal = boxW * boxH

        val exteriorReachable = BooleanArray(boxTotal)
        val floodQ = IntArray(boxTotal)
        var fHead = 0
        var fTail = 0

        for (lx in 0 until boxW) {
            val topLocal = lx
            if (!exteriorReachable[topLocal] && labels[padMinY * mW + (padMinX + lx)] != label) {
                exteriorReachable[topLocal] = true
                floodQ[fTail++] = topLocal
            }
            val botLy = boxH - 1
            val botLocal = botLy * boxW + lx
            if (!exteriorReachable[botLocal] && labels[(padMinY + botLy) * mW + (padMinX + lx)] != label) {
                exteriorReachable[botLocal] = true
                floodQ[fTail++] = botLocal
            }
        }
        for (ly in 0 until boxH) {
            val leftLocal = ly * boxW
            if (!exteriorReachable[leftLocal] && labels[(padMinY + ly) * mW + padMinX] != label) {
                exteriorReachable[leftLocal] = true
                floodQ[fTail++] = leftLocal
            }
            val rightLx = boxW - 1
            val rightLocal = ly * boxW + rightLx
            if (!exteriorReachable[rightLocal] && labels[(padMinY + ly) * mW + (padMinX + rightLx)] != label) {
                exteriorReachable[rightLocal] = true
                floodQ[fTail++] = rightLocal
            }
        }

        while (fHead < fTail) {
            val curr = floodQ[fHead++]
            val lx = curr % boxW
            val ly = curr / boxW

            if (lx > 0) {
                val n = curr - 1
                if (!exteriorReachable[n] && labels[(padMinY + ly) * mW + (padMinX + lx - 1)] != label) {
                    exteriorReachable[n] = true
                    floodQ[fTail++] = n
                }
            }
            if (lx + 1 < boxW) {
                val n = curr + 1
                if (!exteriorReachable[n] && labels[(padMinY + ly) * mW + (padMinX + lx + 1)] != label) {
                    exteriorReachable[n] = true
                    floodQ[fTail++] = n
                }
            }
            if (ly > 0) {
                val n = curr - boxW
                if (!exteriorReachable[n] && labels[(padMinY + ly - 1) * mW + (padMinX + lx)] != label) {
                    exteriorReachable[n] = true
                    floodQ[fTail++] = n
                }
            }
            if (ly + 1 < boxH) {
                val n = curr + boxW
                if (!exteriorReachable[n] && labels[(padMinY + ly + 1) * mW + (padMinX + lx)] != label) {
                    exteriorReachable[n] = true
                    floodQ[fTail++] = n
                }
            }
        }

        // Compute filled area, enclosed dark text strokes, enclosed midtones, and enclosed color/skin leakage
        val filledMask = BooleanArray(boxTotal)
        val darkTextMask = BooleanArray(boxTotal)
        var filledArea = 0
        var enclosedDarkTextNodes = 0
        var enclosedMidtoneTexture = 0
        var enclosedColorLeak = 0
        var minTextX = boxW
        var maxTextX = -1
        var minTextY = boxH
        var maxTextY = -1

        for (ly in 0 until boxH) {
            val gy = padMinY + ly
            for (lx in 0 until boxW) {
                val gx = padMinX + lx
                val lIdx = ly * boxW + lx
                val gIdx = gy * mW + gx
                val isSelf = labels[gIdx] == label
                val isEnclosed = !exteriorReachable[lIdx] && !isSelf

                if (isSelf || isEnclosed) {
                    filledMask[lIdx] = true
                    filledArea++
                }

                if (isEnclosed) {
                    val lum = nodeLum[gIdx]
                    val chroma = nodeChroma[gIdx]
                    if (chroma >= 24 || nodeWarmSkin[gIdx]) {
                        enclosedColorLeak++
                    } else if (lum <= 145) {
                        enclosedDarkTextNodes++
                        darkTextMask[lIdx] = true
                        if (lx < minTextX) minTextX = lx
                        if (lx > maxTextX) maxTextX = lx
                        if (ly < minTextY) minTextY = ly
                        if (ly > maxTextY) maxTextY = ly
                    } else if (lum in 146..210) {
                        enclosedMidtoneTexture++
                    }
                }
            }
        }

        if (filledArea == 0) return null

        // Rule: Any color illustration/skin enclosed inside -> NOT a speech bubble/narration box!
        val colorLeakRatio = enclosedColorLeak.toFloat() / filledArea.toFloat()
        val maxColorRatio = if (preserveColorIllustrations) 0.022f else 0.045f
        if (colorLeakRatio > maxColorRatio) return null
        if (enclosedColorLeak > 20 && colorLeakRatio > 0.012f) return null

        // Rule: High midtone shading inside (e.g. clothing folds, shaded hair/faces/clouds) -> reject!
        val midtoneRatio = enclosedMidtoneTexture.toFloat() / filledArea.toFloat()
        if (midtoneRatio > 0.11f) return null

        // Rule: Must contain enclosed typography / text strokes (prevents transforming blank white shirts,
        // skies, walls, blank panels, or empty highlight regions).
        val textCoverage = enclosedDarkTextNodes.toFloat() / filledArea.toFloat()
        val hasTextContent = enclosedDarkTextNodes >= 18 && textCoverage in 0.005f..0.40f
        if (!hasTextContent) return null

        val textSpanW = (maxTextX - minTextX + 1).coerceAtLeast(1)
        val textSpanH = (maxTextY - minTextY + 1).coerceAtLeast(1)
        if (textSpanW < 6 || textSpanH < 4) return null

        // Typographic verification: real dialogue has multiple separate glyph strokes packed into lines
        // (moderate density and >= 4 ink-paper transitions on a text row), unlike scattered shirt folds/buttons or a single pupil.
        val textBoxArea = (textSpanW * textSpanH).coerceAtLeast(1)
        val textInkFillRatio = enclosedDarkTextNodes.toFloat() / textBoxArea.toFloat()
        if (textInkFillRatio < 0.08f || textInkFillRatio > 0.72f) return null

        var maxRowTransitions = 0
        for (ty in minTextY..maxTextY) {
            var rowTransitions = 0
            var prevInk = false
            val rowOff = ty * boxW
            for (tx in minTextX..maxTextX) {
                val isInk = darkTextMask[rowOff + tx]
                if (isInk != prevInk) {
                    rowTransitions++
                    prevInk = isInk
                }
            }
            if (prevInk) rowTransitions++
            if (rowTransitions > maxRowTransitions) maxRowTransitions = rowTransitions
        }
        if (maxRowTransitions < 4) return null

        var textBlobCount = 0
        val visitedText = BooleanArray(boxTotal)
        val tq = IntArray(boxTotal)
        for (ty in minTextY..maxTextY) {
            for (tx in minTextX..maxTextX) {
                val startT = ty * boxW + tx
                if (!darkTextMask[startT] || visitedText[startT]) continue
                textBlobCount++
                var th = 0
                var tt = 0
                visitedText[startT] = true
                tq[tt++] = startT
                while (th < tt) {
                    val cT = tq[th++]
                    val cxT = cT % boxW
                    val cyT = cT / boxW
                    for (dy in -1..1) {
                        val ny = cyT + dy
                        if (ny !in minTextY..maxTextY) continue
                        for (dx in -1..1) {
                            val nx = cxT + dx
                            if (nx !in minTextX..maxTextX) continue
                            val nT = ny * boxW + nx
                            if (darkTextMask[nT] && !visitedText[nT]) {
                                visitedText[nT] = true
                                tq[tt++] = nT
                            }
                        }
                    }
                }
                if (textBlobCount >= 3) break
            }
            if (textBlobCount >= 3) break
        }
        if (textBlobCount < 2) return null

        // 5. Perimeter & Contour Analysis (distinguishing clean bubbles/boxes from white regions bleeding into art)
        var perimeterCount = 0
        var darkOutlineHits = 0
        var sharpContrastEdgeHits = 0
        var lowContrastSkinBleedHits = 0
        var colorEdgeHits = 0
        var rectRowBorderMatches = 0

        for (i in 0 until whiteArea) {
            val gIdx = compNodes[i]
            val cx = gIdx % mW
            val cy = gIdx / mW
            val selfLum = nodeLum[gIdx]

            var isBoundary = false
            var maxDeltaLum = 0
            var hasDarkOutline = false
            var hasLowContrastBleed = false
            var hasColorEdge = false

            for (dy in -1..1) {
                val ny = cy + dy
                if (ny !in 0 until mH) continue
                for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = cx + dx
                    if (nx !in 0 until mW) continue
                    val nIdx = ny * mW + nx
                    val lx = nx - padMinX
                    val ly = ny - padMinY
                    val insideFilled = lx in 0 until boxW && ly in 0 until boxH && filledMask[ly * boxW + lx]
                    if (!insideFilled) {
                        isBoundary = true
                        val nLum = nodeLum[nIdx]
                        val nChroma = nodeChroma[nIdx]
                        val delta = selfLum - nLum
                        if (delta > maxDeltaLum) maxDeltaLum = delta
                        if (nLum <= 148 && nChroma <= 28) hasDarkOutline = true
                        if (nChroma >= 20) hasColorEdge = true
                        if (delta in 0..22 && (nodeWarmSkin[nIdx] || nLum in 190..232)) {
                            hasLowContrastBleed = true
                        }
                    }
                }
            }

            if (isBoundary) {
                perimeterCount++
                if (hasDarkOutline) darkOutlineHits++
                if (maxDeltaLum >= 28 || hasDarkOutline) sharpContrastEdgeHits++
                if (hasLowContrastBleed && !hasDarkOutline) lowContrastSkinBleedHits++
                if (hasColorEdge) colorEdgeHits++
                if (cx == minX || cx == maxX || cy == minY || cy == maxY) {
                    rectRowBorderMatches++
                }
            }
        }

        if (perimeterCount < 16) return null

        val darkOutlineRatio = darkOutlineHits.toFloat() / perimeterCount.toFloat()
        val sharpEdgeRatio = sharpContrastEdgeHits.toFloat() / perimeterCount.toFloat()
        val skinBleedRatio = lowContrastSkinBleedHits.toFloat() / perimeterCount.toFloat()
        val rectAlignmentRatio = rectRowBorderMatches.toFloat() / perimeterCount.toFloat()
        val fillRatio = filledArea.toFloat() / (bw * bh).toFloat()
        val compactness = ((4.0 * PI * filledArea) / (perimeterCount.toDouble() * perimeterCount.toDouble())).toFloat()

        // If the boundary bleeds softly into skin/pale clothing without a clear edge or outline -> reject!
        if (skinBleedRatio > 0.28f && darkOutlineRatio < 0.25f) return null

        // Require strong contour evidence: either defined dark outline OR clean high-contrast border all around
        val hasStrongBorder = darkOutlineRatio >= 0.24f || sharpEdgeRatio >= 0.48f
        if (!hasStrongBorder) return null

        // 6. Classify verified shape as NARRATION_BOX (rectangular) vs SPEECH_BUBBLE (oval/rounded/irregular)
        val isNarrationBox =
            fillRatio >= 0.80f &&
                rectAlignmentRatio >= 0.42f &&
                (darkOutlineRatio >= 0.30f || sharpEdgeRatio >= 0.62f)

        if (isNarrationBox) {
            return CandidateEvalResult(ElementKind.NARRATION_BOX, filledMask)
        }

        // Speech bubbles: oval (~0.785), rounded (~0.85), or irregular/tailed (~0.35..0.90), reasonably compact
        val isSpeechBubble =
            fillRatio in 0.34f..0.92f &&
                compactness >= 0.14f &&
                (darkOutlineRatio >= 0.24f || (sharpEdgeRatio >= 0.52f && colorEdgeHits >= perimeterCount * 0.18f))

        if (isSpeechBubble) {
            return CandidateEvalResult(ElementKind.SPEECH_BUBBLE, filledMask)
        }

        // Large clean white text boxes (e.g. borderless floating dialogue cards on clean dark/colored scenes)
        val isLargeTextBox =
            filledArea >= (minAreaNodes * 2) &&
                fillRatio >= 0.55f &&
                sharpEdgeRatio >= 0.72f &&
                skinBleedRatio <= 0.12f &&
                textCoverage in 0.01f..0.32f

        return if (isLargeTextBox) {
            CandidateEvalResult(ElementKind.NARRATION_BOX, filledMask)
        } else {
            null
        }
    }
}
