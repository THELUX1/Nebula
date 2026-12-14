package com.nebula.reader.night

import kotlin.math.max
import kotlin.math.min

internal object NebulaNightAnalyzer {

    private const val CELL_SIZE = 10

    /**
     * Analyzes pixel buffers on a coarse spatial grid to separate:
     * 1) Color illustrations (to preserve artwork colors),
     * 2) Large white backgrounds & speech bubbles (to convert cleanly to dark surfaces),
     * 3) Dark text & outlines enclosed inside speech bubbles/margins,
     * 4) Monochrome artwork, screentones, and small white details.
     */
    fun analyze(
        pixels: IntArray,
        width: Int,
        height: Int,
        preserveColorIllustrations: Boolean
    ): NightGridAnalysis {
        val cellSize = if (width >= 900) 10 else 8
        val gridW = ((width + cellSize - 1) / cellSize).coerceAtLeast(1)
        val gridH = ((height + cellSize - 1) / cellSize).coerceAtLeast(1)
        val totalCells = gridW * gridH

        val avgLum = IntArray(totalCells)
        val avgChroma = IntArray(totalCells)
        val whiteRatio = FloatArray(totalCells)
        val darkRatio = FloatArray(totalCells)
        val colorRatio = FloatArray(totalCells)

        for (cy in 0 until gridH) {
            val yStart = cy * cellSize
            val yEnd = min(yStart + cellSize, height)
            for (cx in 0 until gridW) {
                val xStart = cx * cellSize
                val xEnd = min(xStart + cellSize, width)
                var count = 0
                var sumLum = 0
                var sumChroma = 0
                var whiteHits = 0
                var darkHits = 0
                var colorHits = 0

                for (y in yStart until yEnd) {
                    val rowOffset = y * width
                    for (x in xStart until xEnd) {
                        val c = pixels[rowOffset + x]
                        val r = (c ushr 16) and 0xFF
                        val g = (c ushr 8) and 0xFF
                        val b = c and 0xFF

                        val maxC = max(r, max(g, b))
                        val minC = min(r, min(g, b))
                        val chroma = maxC - minC
                        val lum = (77 * r + 150 * g + 29 * b) ushr 8

                        count++
                        sumLum += lum
                        sumChroma += chroma

                        if (lum >= 218 && chroma <= 28) whiteHits++
                        if (lum <= 105 && chroma <= 32) darkHits++
                        if (chroma >= 26) colorHits++
                    }
                }

                val idx = cy * gridW + cx
                if (count > 0) {
                    val inv = 1f / count
                    avgLum[idx] = sumLum / count
                    avgChroma[idx] = sumChroma / count
                    whiteRatio[idx] = whiteHits * inv
                    darkRatio[idx] = darkHits * inv
                    colorRatio[idx] = colorHits * inv
                }
            }
        }

        // 1. Label connected bright-neutral regions (large backgrounds, gutters, speech bubbles)
        val brightCandidate = BooleanArray(totalCells) { idx ->
            whiteRatio[idx] >= 0.52f && avgLum[idx] >= 200 && avgChroma[idx] <= 30
        }
        val whiteBgMask = BooleanArray(totalCells)
        val visitedWhite = BooleanArray(totalCells)
        val queue = IntArray(totalCells)
        val componentCells = IntArray(totalCells)

        // Minimum cells to qualify as background or speech bubble (~500-700 px^2; ignores tiny eye glints)
        val minLargeWhiteCells = if (totalCells > 400) 5 else 3

        for (startIdx in 0 until totalCells) {
            if (!brightCandidate[startIdx] || visitedWhite[startIdx]) continue
            var head = 0
            var tail = 0
            var compCount = 0
            var touchesBorder = false

            visitedWhite[startIdx] = true
            queue[tail++] = startIdx

            while (head < tail) {
                val curr = queue[head++]
                componentCells[compCount++] = curr
                val cx = curr % gridW
                val cy = curr / gridW
                if (cx == 0 || cy == 0 || cx == gridW - 1 || cy == gridH - 1) {
                    touchesBorder = true
                }

                if (cx > 0) {
                    val n = curr - 1
                    if (brightCandidate[n] && !visitedWhite[n]) {
                        visitedWhite[n] = true
                        queue[tail++] = n
                    }
                }
                if (cx + 1 < gridW) {
                    val n = curr + 1
                    if (brightCandidate[n] && !visitedWhite[n]) {
                        visitedWhite[n] = true
                        queue[tail++] = n
                    }
                }
                if (cy > 0) {
                    val n = curr - gridW
                    if (brightCandidate[n] && !visitedWhite[n]) {
                        visitedWhite[n] = true
                        queue[tail++] = n
                    }
                }
                if (cy + 1 < gridH) {
                    val n = curr + gridW
                    if (brightCandidate[n] && !visitedWhite[n]) {
                        visitedWhite[n] = true
                        queue[tail++] = n
                    }
                }
            }

            if (compCount >= minLargeWhiteCells || (touchesBorder && compCount >= 2)) {
                for (i in 0 until compCount) {
                    whiteBgMask[componentCells[i]] = true
                }
            }
        }

        // 2. Identify color illustration regions and propagate within contiguous non-white art
        val colorMask = BooleanArray(totalCells)
        var colorSeedCount = 0
        if (preserveColorIllustrations) {
            val strongColor = BooleanArray(totalCells) { idx ->
                !whiteBgMask[idx] && (colorRatio[idx] >= 0.14f || avgChroma[idx] >= 26)
            }
            val colorQueue = IntArray(totalCells)
            var cHead = 0
            var cTail = 0

            for (idx in 0 until totalCells) {
                if (strongColor[idx]) {
                    colorMask[idx] = true
                    colorQueue[cTail++] = idx
                    colorSeedCount++
                }
            }

            // Expand color mask into adjacent shaded/outlined pixels inside the same illustration,
            // stopping sharply at large white backgrounds / speech bubbles.
            val visitedColorExpand = BooleanArray(totalCells) { colorMask[it] }
            while (cHead < cTail) {
                val curr = colorQueue[cHead++]
                val cx = curr % gridW
                val cy = curr / gridW
                for (dy in -1..1) {
                    val ny = cy + dy
                    if (ny !in 0 until gridH) continue
                    for (dx in -1..1) {
                        val nx = cx + dx
                        if (nx !in 0 until gridW) continue
                        val nIdx = ny * gridW + nx
                        if (visitedColorExpand[nIdx] || whiteBgMask[nIdx]) continue

                        // Only absorb dark outlines/shadows/highlights that have nearby color support
                        var nearbyColor = 0
                        for (sy in -2..2) {
                            val wy = ny + sy
                            if (wy !in 0 until gridH) continue
                            for (sx in -2..2) {
                                val wx = nx + sx
                                if (wx !in 0 until gridW) continue
                                if (strongColor[wy * gridW + wx]) nearbyColor++
                            }
                        }

                        val isNotPureEmptyPaper = whiteRatio[nIdx] < 0.78f
                        if (isNotPureEmptyPaper && nearbyColor >= 3) {
                            colorMask[nIdx] = true
                            visitedColorExpand[nIdx] = true
                            // Only continue chaining from pixels that still have some color or shaded content
                            if (avgChroma[nIdx] >= 14 || nearbyColor >= 6) {
                                colorQueue[cTail++] = nIdx
                            }
                        } else {
                            visitedColorExpand[nIdx] = true
                        }
                    }
                }
            }
        }

        val nonBgCells = (totalCells - whiteBgMask.count { it }).coerceAtLeast(1)
        val colorCoverage = colorSeedCount.toFloat() / nonBgCells.toFloat()
        val isPredominantlyColor = preserveColorIllustrations && colorCoverage >= 0.22f

        // 3. Classify each coarse cell (including dark speech-bubble text inside white bubbles!)
        val cellKinds = Array(totalCells) { NightCellKind.MONOCHROME_ART }
        for (cy in 0 until gridH) {
            for (cx in 0 until gridW) {
                val idx = cy * gridW + cx
                if (whiteBgMask[idx]) {
                    cellKinds[idx] = NightCellKind.WHITE_BG_OR_BUBBLE
                    continue
                }
                if (colorMask[idx]) {
                    cellKinds[idx] = NightCellKind.COLOR_ART
                    continue
                }

                // Check if neutral dark text/lineart sits enclosed inside a white speech bubble or gutter
                if (darkRatio[idx] >= 0.05f && avgChroma[idx] <= 30) {
                    var whiteNeighbors = 0
                    var totalNeighbors = 0
                    var colorNeighbors = 0
                    for (dy in -2..2) {
                        val ny = cy + dy
                        if (ny !in 0 until gridH) continue
                        for (dx in -2..2) {
                            val nx = cx + dx
                            if (nx !in 0 until gridW) continue
                            val nIdx = ny * gridW + nx
                            totalNeighbors++
                            if (whiteBgMask[nIdx]) whiteNeighbors++
                            if (colorMask[nIdx]) colorNeighbors++
                        }
                    }
                    val surroundingWhiteRatio = if (totalNeighbors > 0) {
                        whiteNeighbors.toFloat() / totalNeighbors.toFloat()
                    } else 0f

                    if (surroundingWhiteRatio >= 0.32f && colorNeighbors <= 3) {
                        cellKinds[idx] = NightCellKind.BUBBLE_INK
                        continue
                    }
                }

                cellKinds[idx] = if (isPredominantlyColor && avgChroma[idx] >= 12) {
                    NightCellKind.COLOR_ART
                } else {
                    NightCellKind.MONOCHROME_ART
                }
            }
        }

        // Remove false-positive color islands inside predominantly B&W manga pages (e.g. tiny scan noise)
        if (preserveColorIllustrations && !isPredominantlyColor) {
            for (cy in 0 until gridH) {
                for (cx in 0 until gridW) {
                    val idx = cy * gridW + cx
                    if (cellKinds[idx] == NightCellKind.COLOR_ART && avgChroma[idx] < 24) {
                        var strongNeighbors = 0
                        for (dy in -1..1) {
                            val ny = cy + dy
                            if (ny !in 0 until gridH) continue
                            for (dx in -1..1) {
                                val nx = cx + dx
                                if (nx !in 0 until gridW) continue
                                if (avgChroma[ny * gridW + nx] >= 26) strongNeighbors++
                            }
                        }
                        if (strongNeighbors == 0) {
                            colorMask[idx] = false
                            cellKinds[idx] = NightCellKind.MONOCHROME_ART
                        }
                    }
                }
            }
        }

        return NightGridAnalysis(
            gridW = gridW,
            gridH = gridH,
            cellSize = cellSize,
            cellKinds = cellKinds,
            colorMask = colorMask,
            whiteBgMask = whiteBgMask,
            isPredominantlyColor = isPredominantlyColor
        )
    }
}
