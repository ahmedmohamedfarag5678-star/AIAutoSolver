package com.aiautosolver.camera

import com.aiautosolver.domain.model.DetectionPhase
import com.aiautosolver.domain.model.FrameAnalysisResult

/**
 * Stateful automatic document detection, stability check, duplicate suppression,
 * and new-sheet change detection pipeline.
 *
 * Pure Kotlin (no Android framework dependencies) so it is fully unit-testable.
 */
class DocumentStabilityDetector(
    private val stabilityDurationMs: Long = 900L,
    private val motionThreshold: Float = 0.045f,
    private val duplicateMaxDistance: Int = 8,
    private val newSheetMinDistance: Int = 14,
    private val maxHashHistory: Int = 12
) {
    private var previousGrid: FloatArray? = null
    private var stableSinceMs: Long? = null
    private var lastSubmittedHash: Long? = null
    private var waitingForNewSheet: Boolean = false
    private val solvedHashes = ArrayDeque<Long>()

    fun reset() {
        previousGrid = null
        stableSinceMs = null
        lastSubmittedHash = null
        waitingForNewSheet = false
        solvedHashes.clear()
    }

    /**
     * Allows re-scanning the currently visible document (e.g., if user taps Rescan).
     */
    fun allowRescanCurrent() {
        waitingForNewSheet = false
        stableSinceMs = null
        lastSubmittedHash = null
    }

    /**
     * Called when an API request succeeds for the given frame hash.
     */
    fun markSolved(hash: Long) {
        if (!solvedHashes.contains(hash)) {
            solvedHashes.addLast(hash)
            while (solvedHashes.size > maxHashHistory) {
                solvedHashes.removeFirst()
            }
        }
        lastSubmittedHash = hash
        waitingForNewSheet = true
        stableSinceMs = null
    }

    /**
     * Called when an API request fails so the user can automatically retry
     * without having to swap the sheet away and back.
     */
    fun markFailed(hash: Long) {
        if (lastSubmittedHash == hash) {
            lastSubmittedHash = null
        }
        waitingForNewSheet = false
        stableSinceMs = null
    }

    /**
     * Analyzes one luminance frame and returns whether the app should automatically
     * capture and send this frame to Gemini.
     */
    fun analyzeFrame(
        luma: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int = width,
        pixelStride: Int = 1,
        timestampMs: Long,
        canCaptureNow: Boolean = true
    ): FrameAnalysisResult {
        val currentGrid = ImageMath.downsampleGrid(
            luma = luma,
            width = width,
            height = height,
            rowStride = rowStride,
            pixelStride = pixelStride,
            gridSize = 32
        )
        val prev = previousGrid
        val motionDelta = if (prev != null) {
            ImageMath.meanAbsoluteDifference(prev, currentGrid)
        } else {
            1f
        }
        previousGrid = currentGrid

        val metrics = ImageMath.computeDocumentMetrics(
            luma = luma,
            width = width,
            height = height,
            rowStride = rowStride,
            pixelStride = pixelStride
        )
        val dHash = ImageMath.computeDHash(
            luma = luma,
            width = width,
            height = height,
            rowStride = rowStride,
            pixelStride = pixelStride
        )

        // Check if we're waiting for the user to swap papers
        if (waitingForNewSheet && lastSubmittedHash != null) {
            val changeDist = ImageMath.hammingDistance(dHash, lastSubmittedHash!!)
            if (changeDist >= newSheetMinDistance) {
                waitingForNewSheet = false
                stableSinceMs = null
            } else {
                return FrameAnalysisResult(
                    phase = DetectionPhase.WAITING_FOR_NEW_SHEET,
                    documentScore = metrics.documentScore,
                    sharpnessScore = metrics.sharpnessScore,
                    motionDelta = motionDelta,
                    stabilityProgress = 1f,
                    dHash = dHash,
                    shouldCapture = false,
                    statusHint = "Solved! Point at a new sheet to scan automatically"
                )
            }
        }

        // No readable document visible yet
        if (!metrics.isReadableDocument) {
            stableSinceMs = null
            val hint = when {
                metrics.documentScore < 0.25f -> "Point camera at a question sheet"
                metrics.sharpnessScore < 120f -> "Hold steady to sharpen image"
                else -> "Move closer so questions fill the frame"
            }
            return FrameAnalysisResult(
                phase = DetectionPhase.SEARCHING,
                documentScore = metrics.documentScore,
                sharpnessScore = metrics.sharpnessScore,
                motionDelta = motionDelta,
                stabilityProgress = 0f,
                dHash = dHash,
                shouldCapture = false,
                statusHint = hint
            )
        }

        // Document visible, check motion stability
        if (motionDelta > motionThreshold) {
            stableSinceMs = null
            return FrameAnalysisResult(
                phase = DetectionPhase.DOCUMENT_DETECTED,
                documentScore = metrics.documentScore,
                sharpnessScore = metrics.sharpnessScore,
                motionDelta = motionDelta,
                stabilityProgress = 0.1f,
                dHash = dHash,
                shouldCapture = false,
                statusHint = "Sheet detected — holding steady..."
            )
        }

        val stableStart = stableSinceMs ?: timestampMs.also { stableSinceMs = it }
        val elapsed = (timestampMs - stableStart).coerceAtLeast(0L)
        val progress = (elapsed.toFloat() / stabilityDurationMs.toFloat()).coerceIn(0f, 1f)

        if (elapsed < stabilityDurationMs) {
            return FrameAnalysisResult(
                phase = DetectionPhase.STABILIZING,
                documentScore = metrics.documentScore,
                sharpnessScore = metrics.sharpnessScore,
                motionDelta = motionDelta,
                stabilityProgress = progress,
                dHash = dHash,
                shouldCapture = false,
                statusHint = "Stabilizing frame..."
            )
        }

        // Stable & readable! Check duplicate hash against recently solved sheets.
        val isDuplicate = solvedHashes.any { prevHash ->
            ImageMath.hammingDistance(dHash, prevHash) <= duplicateMaxDistance
        }
        if (isDuplicate) {
            return FrameAnalysisResult(
                phase = DetectionPhase.DUPLICATE_SKIPPED,
                documentScore = metrics.documentScore,
                sharpnessScore = metrics.sharpnessScore,
                motionDelta = motionDelta,
                stabilityProgress = 1f,
                dHash = dHash,
                shouldCapture = false,
                statusHint = "Already solved — change paper for new questions"
            )
        }

        if (!canCaptureNow) {
            return FrameAnalysisResult(
                phase = DetectionPhase.STABILIZING,
                documentScore = metrics.documentScore,
                sharpnessScore = metrics.sharpnessScore,
                motionDelta = motionDelta,
                stabilityProgress = 1f,
                dHash = dHash,
                shouldCapture = false,
                statusHint = "Waiting for previous analysis / cooldown..."
            )
        }

        // Trigger automatic capture
        lastSubmittedHash = dHash
        waitingForNewSheet = true
        stableSinceMs = null

        return FrameAnalysisResult(
            phase = DetectionPhase.CAPTURING,
            documentScore = metrics.documentScore,
            sharpnessScore = metrics.sharpnessScore,
            motionDelta = motionDelta,
            stabilityProgress = 1f,
            dHash = dHash,
            shouldCapture = true,
            statusHint = "Capturing & solving automatically..."
        )
    }
}
