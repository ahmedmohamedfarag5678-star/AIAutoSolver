package com.aiautosolver.camera

import com.aiautosolver.domain.model.DocumentMetrics
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Pure Kotlin luminance-plane computer vision utilities.
 * Designed to work identically for Arabic, English, math formulas,
 * and printed/handwritten question sheets without network calls.
 */
object ImageMath {

    /**
     * Reads luminance byte [0..255] safely from a Y-plane buffer with arbitrary row/pixel strides.
     */
    private fun lumaAt(
        luma: ByteArray,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int
    ): Int {
        val cx = x.coerceIn(0, width - 1)
        val cy = y.coerceIn(0, height - 1)
        val idx = cy * rowStride + cx * pixelStride
        if (idx < 0 || idx >= luma.size) return 0
        return luma[idx].toInt() and 0xFF
    }

    /**
     * Computes a 64-bit perceptual difference hash (dHash) over a central 80% crop
     * to reduce edge jitter from background desks or hands.
     */
    fun computeDHash(
        luma: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int = width,
        pixelStride: Int = 1
    ): Long {
        if (width < 10 || height < 10) return 0L
        val cols = 9
        val rows = 8
        val startX = (width * 0.1f).toInt()
        val startY = (height * 0.1f).toInt()
        val cropW = (width * 0.8f).toInt().coerceAtLeast(cols)
        val cropH = (height * 0.8f).toInt().coerceAtLeast(rows)

        val grid = IntArray(cols * rows)
        for (r in 0 until rows) {
            val y = startY + (r * cropH) / rows
            for (c in 0 until cols) {
                val x = startX + (c * cropW) / cols
                grid[r * cols + c] = lumaAt(luma, x, y, width, height, rowStride, pixelStride)
            }
        }

        var hash = 0L
        var bit = 0
        for (r in 0 until rows) {
            val rowOffset = r * cols
            for (c in 0 until 8) {
                if (grid[rowOffset + c] > grid[rowOffset + c + 1]) {
                    hash = hash or (1L shl bit)
                }
                bit++
            }
        }
        return hash
    }

    fun hammingDistance(a: Long, b: Long): Int {
        return java.lang.Long.bitCount(a xor b)
    }

    /**
     * Downsamples the frame into a normalized [0f..1f] grid for fast motion/stability checks.
     */
    fun downsampleGrid(
        luma: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int = width,
        pixelStride: Int = 1,
        gridSize: Int = 32
    ): FloatArray {
        val result = FloatArray(gridSize * gridSize)
        if (width <= 0 || height <= 0) return result
        for (gy in 0 until gridSize) {
            val y = (gy * height) / gridSize
            for (gx in 0 until gridSize) {
                val x = (gx * width) / gridSize
                result[gy * gridSize + gx] =
                    lumaAt(luma, x, y, width, height, rowStride, pixelStride) / 255f
            }
        }
        return result
    }

    fun meanAbsoluteDifference(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || a.size != b.size) return 1f
        var sum = 0f
        for (i in a.indices) {
            sum += abs(a[i] - b[i])
        }
        return sum / a.size
    }

    /**
     * Computes document-likeness and sharpness metrics using sampled Y-plane pixels.
     * Detects bright/uniform paper regions, ink-stroke edges, horizontal text line
     * alternation, overall contrast, and discrete Laplacian sharpness.
     */
    fun computeDocumentMetrics(
        luma: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int = width,
        pixelStride: Int = 1
    ): DocumentMetrics {
        if (width < 16 || height < 16) {
            return DocumentMetrics(0f, 0f, 0f, 0f, 0f, 0f, false)
        }

        val sampleW = 64
        val sampleH = 48
        val startX = (width * 0.08f).toInt()
        val startY = (height * 0.08f).toInt()
        val cropW = (width * 0.84f).toInt().coerceAtLeast(sampleW)
        val cropH = (height * 0.84f).toInt().coerceAtLeast(sampleH)

        val grid = IntArray(sampleW * sampleH)
        var sum = 0.0
        var sumSq = 0.0
        var brightCount = 0

        for (r in 0 until sampleH) {
            val y = startY + (r * cropH) / sampleH
            for (c in 0 until sampleW) {
                val x = startX + (c * cropW) / sampleW
                val v = lumaAt(luma, x, y, width, height, rowStride, pixelStride)
                grid[r * sampleW + c] = v
                sum += v
                sumSq += v * v
                if (v >= 135) brightCount++
            }
        }

        val total = (sampleW * sampleH).toFloat()
        val mean = sum / total
        val variance = (sumSq / total) - (mean * mean)
        val stdDev = sqrt(variance.coerceAtLeast(0.0)).toFloat()
        val brightRatio = brightCount / total

        // Edge density + Laplacian variance for sharpness
        var strongEdges = 0
        var lapSum = 0.0
        var lapSqSum = 0.0
        var innerCount = 0
        val rowEdgeCounts = FloatArray(sampleH)

        for (r in 1 until sampleH - 1) {
            for (c in 1 until sampleW - 1) {
                val idx = r * sampleW + c
                val center = grid[idx]
                val left = grid[idx - 1]
                val right = grid[idx + 1]
                val up = grid[idx - sampleW]
                val down = grid[idx + sampleW]

                val gx = abs(right - left)
                val gy = abs(down - up)
                val grad = gx + gy
                if (grad > 45) {
                    strongEdges++
                    rowEdgeCounts[r] += 1f
                }

                val lap = abs(left + right + up + down - 4 * center).toDouble()
                lapSum += lap
                lapSqSum += lap * lap
                innerCount++
            }
        }

        val edgeDensity = if (innerCount > 0) strongEdges.toFloat() / innerCount else 0f
        val lapMean = if (innerCount > 0) lapSum / innerCount else 0.0
        val lapVar = if (innerCount > 0) (lapSqSum / innerCount) - (lapMean * lapMean) else 0.0
        val sharpnessScore = lapVar.toFloat().coerceAtLeast(0f)

        // Text line score: fraction of rows that contain meaningful stroke edges
        var activeRows = 0
        for (r in 1 until sampleH - 1) {
            if (rowEdgeCounts[r] >= 3f) activeRows++
        }
        val textLineScore = activeRows.toFloat() / (sampleH - 2).coerceAtLeast(1)

        // Weighted score tailored to question sheets (white/light paper OR high-contrast screen/dark text)
        val contrastComponent = (stdDev / 55f).coerceIn(0f, 1f)
        val edgeComponent = (edgeDensity / 0.22f).coerceIn(0f, 1f)
        val brightComponent = ((brightRatio - 0.15f) / 0.55f).coerceIn(0f, 1f)
        val lineComponent = (textLineScore / 0.45f).coerceIn(0f, 1f)

        val documentScore = (
            contrastComponent * 0.28f +
                edgeComponent * 0.28f +
                lineComponent * 0.26f +
                brightComponent * 0.18f
            ).coerceIn(0f, 1f)

        val isReadableDocument = documentScore >= 0.42f &&
            edgeDensity >= 0.03f &&
            stdDev >= 22f &&
            sharpnessScore >= 120f

        return DocumentMetrics(
            brightRatio = brightRatio,
            edgeDensity = edgeDensity,
            contrastStdDev = stdDev,
            sharpnessScore = sharpnessScore,
            textLineScore = textLineScore,
            documentScore = documentScore,
            isReadableDocument = isReadableDocument
        )
    }
}
